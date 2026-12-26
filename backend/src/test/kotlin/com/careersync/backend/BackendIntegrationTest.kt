package com.careersync.backend

import com.careersync.backend.identity.AccountIdentity
import com.careersync.backend.identity.AccountIdentityRepository
import com.careersync.backend.auth.FirebaseIdentityVerifier
import com.careersync.backend.auth.FirebaseVerificationUnavailable
import com.careersync.backend.auth.InvalidFirebaseIdentity
import com.careersync.backend.publishing.ResumeStorage
import com.github.dockerjava.api.model.ExposedPort
import com.github.dockerjava.api.model.PortBinding
import com.github.dockerjava.api.model.Ports
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.sql.DriverManager
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.flywaydb.core.Flyway
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.context.annotation.Profile
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.postgresql.PostgreSQLContainer

class BackendIntegrationTest {
    companion object {
        private fun testDatabase() = PostgreSQLContainer("postgres:17.12")
            .withDatabaseName("careersync_test")
            .withUsername("careersync_test")
            .withPassword(UUID.randomUUID().toString())
            .withInitScript("db/test-schema.sql")
            .withCreateContainerCmdModifier { command ->
                checkNotNull(command.hostConfig).withPortBindings(
                    PortBinding(Ports.Binding.bindIp("127.0.0.1"), ExposedPort.tcp(5432)),
                )
            }
        private val postgres = testDatabase()

        @BeforeClass
        @JvmStatic
        fun startPostgres() {
            postgres.start()
        }

        @AfterClass
        @JvmStatic
        fun stopPostgres() {
            postgres.stop()
        }
    }

    @Configuration(proxyBeanMethods = false)
    @Profile("isolated-auth-test")
    class FakeFirebase {
        @Bean
        @Primary
        internal fun testStorage() = InMemoryResumeStorage()

        @Bean
        @Primary
        fun firebaseIdentityVerifier() = FirebaseIdentityVerifier { token ->
            when (token) {
                "first", "second", "concurrent", "publisher", "stranger" -> "synthetic-$token"
                "outage" -> throw FirebaseVerificationUnavailable()
                else -> throw InvalidFirebaseIdentity()
            }
        }
    }

    internal class InMemoryResumeStorage : ResumeStorage {
        val objects = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
        @Volatile var failUpload = false
        override fun upload(key: String, pdf: ByteArray) {
            objects[key] = pdf.copyOf()
            if (failUpload) throw java.io.IOException("Synthetic storage failure")
        }
        override fun open(key: String) = objects.getValue(key).inputStream()
        override fun delete(key: String) { objects.remove(key) }
    }

    @Test
    fun publishingPreservesBytesAndProtectsBothPermanentLinkTypes() {
        startBackend(WebApplicationType.SERVLET).use { context ->
            val port = checkNotNull((context as ServletWebServerApplicationContext).webServer).port
            val http = HttpClient.newHttpClient()
            val store = context.getBean(InMemoryResumeStorage::class.java)
            val resume = UUID.randomUUID()
            val version = UUID.randomUUID()
            val app = UUID.randomUUID()
            val route = "/api/publications/general/$resume"
            val appRoute = "/api/publications/application/$app"
            val query = "?resumeId=$resume&versionId=$version"
            val original = syntheticPdf()
            fun call(method: String, path: String, user: String? = null, pdf: ByteArray? = null,
                headers: Map<String, String> = emptyMap()): HttpResponse<ByteArray> {
                val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).timeout(Duration.ofSeconds(20))
                if (user != null) request.header("Authorization", "Bearer $user")
                if (pdf != null) request.header("Content-Type", "application/pdf")
                headers.forEach { (name, value) -> request.header(name, value) }
                request.method(method, if (pdf == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofByteArray(pdf))
                return http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray())
            }
            fun path(response: HttpResponse<ByteArray>): String {
                assertEquals(200, response.statusCode())
                return Regex("/p/[A-Za-z0-9_-]{43}").find(response.body().decodeToString())!!.value
            }
            assertEquals(401, call("POST", route + query, pdf = original).statusCode())
            assertEquals(401, call("POST", route + query, "invalid", original).statusCode())
            assertEquals(404, call("GET", "/p/" + "a".repeat(43)).statusCode())
            assertEquals(201, call("POST", "/api/me", "publisher").statusCode())
            assertEquals(201, call("POST", "/api/me", "stranger").statusCode())
            assertEquals(400, call("POST", route + query, "publisher", "%PDF-broken".encodeToByteArray()).statusCode())
            assertEquals(413, call("POST", route + query, "publisher", ByteArray(4097)).statusCode())
            store.failUpload = true
            assertEquals(503, call("POST", route + query, "publisher", original).statusCode())
            assertEquals(404, call("GET", route, "publisher").statusCode())
            assertTrue(store.objects.isEmpty())
            store.failUpload = false
            val general = path(call("POST", route + query, "publisher", original))
            assertEquals(general, path(call("POST", route + query, "publisher", original)))
            val changed = org.apache.pdfbox.Loader.loadPDF(original).use { document ->
                org.apache.pdfbox.pdmodel.PDPageContentStream(document, document.getPage(0)).use { canvas ->
                    canvas.addRect(0f, 0f, 300f, 400f)
                    canvas.fill()
                }
                java.io.ByteArrayOutputStream().also { document.save(it) }.toByteArray()
            }
            assertEquals(409, call("POST", route + query, "publisher", changed).statusCode())
            val submitted = path(call("POST", appRoute + query, "publisher", original))
            val thumbnail = call("GET", "$submitted/thumbnail")
            assertEquals(200, thumbnail.statusCode())
            assertEquals("image/jpeg", thumbnail.headers().firstValue("Content-Type").orElseThrow())
            assertTrue(thumbnail.headers().firstValue("Cache-Control").orElseThrow().contains("no-store"))
            assertEquals(404, call("GET", "/p/" + "a".repeat(43) + "/thumbnail").statusCode())
            val firstImage = javax.imageio.ImageIO.read(thumbnail.body().inputStream())
            assertEquals(1000, maxOf(firstImage.width, firstImage.height))
            assertFalse(general == submitted)
            assertEquals(1, store.objects.size)
            assertEquals(404, call("GET", route, "stranger").statusCode())
            assertEquals(404, call("DELETE", route, "stranger").statusCode())
            for (public in listOf(general, submitted, "$submitted/download")) {
                val response = call("GET", public)
                assertEquals(200, response.statusCode())
                org.junit.Assert.assertArrayEquals(original, response.body())
                assertTrue(response.headers().firstValue("Cache-Control").orElse("").contains("no-store"))
            }
            val newer = UUID.randomUUID()
            val update = "/api/publications/resume/$resume/change?versionId=$newer"
            val generalTarget = "general:$resume:$version"
            val appTarget = "application:$app:$version"
            assertEquals(404, call("POST", "$update&target=$generalTarget", "stranger", changed).statusCode())
            store.failUpload = true
            assertEquals(503, call("POST", "$update&target=$generalTarget", "publisher", changed).statusCode())
            org.junit.Assert.assertArrayEquals(original, call("GET", general).body())
            store.failUpload = false
            assertEquals(204, call("POST", "$update&target=$generalTarget", "publisher", changed).statusCode())
            org.junit.Assert.assertArrayEquals(changed, call("GET", general).body())
            org.junit.Assert.assertArrayEquals(original, call("GET", submitted).body())
            val both = "$update&target=$generalTarget&target=$appTarget"
            assertEquals(204, call("POST", both, "publisher", headers = mapOf("X-Publication-Note" to "%3Cscript%3E")).statusCode())
            assertEquals(204, call("POST", both, "publisher").statusCode())
            assertEquals(2, store.objects.size)
            org.junit.Assert.assertArrayEquals(changed, call("GET", submitted).body())
            val updatedThumb = call("GET", "$submitted/thumbnail").body()
            assertFalse(thumbnail.body().contentEquals(updatedThumb))
            org.junit.Assert.assertArrayEquals(updatedThumb, call("GET", "$general/thumbnail").body())
            org.junit.Assert.assertArrayEquals(original, call("GET", "$submitted/original").body())
            val html = call("GET", submitted, headers = mapOf("Accept" to "text/html"))
            assertEquals(200, html.statusCode())
            assertEquals("DENY", html.headers().firstValue("X-Frame-Options").orElseThrow())
            assertTrue(html.headers().firstValue("Content-Security-Policy").orElseThrow().contains("img-src 'self'"))
            assertTrue(html.body().decodeToString().contains("/thumbnail"))
            assertFalse(html.body().decodeToString().contains("<iframe"))
            assertTrue(html.body().decodeToString().contains("View originally submitted resume"))
            assertTrue(html.body().decodeToString().contains(" UTC</time>"))
            val preview = call("GET", "$submitted/pdf")
            assertEquals("SAMEORIGIN", preview.headers().firstValue("X-Frame-Options").orElseThrow())
            assertEquals("application/pdf", preview.headers().firstValue("Content-Type").orElseThrow())
            assertTrue(preview.headers().firstValue("Content-Disposition").orElseThrow().startsWith("inline"))
            org.junit.Assert.assertArrayEquals(changed, preview.body())
            val download = call("GET", "$submitted/download")
            assertEquals("DENY", download.headers().firstValue("X-Frame-Options").orElseThrow())
            assertTrue(download.headers().firstValue("Content-Disposition").orElseThrow().startsWith("attachment"))
            org.junit.Assert.assertArrayEquals(changed, download.body())
            assertFalse(call("GET", general, headers = mapOf("Accept" to "text/html")).body()
                .decodeToString().contains("View originally submitted resume"))
            assertTrue(html.body().decodeToString().contains("&lt;script&gt;"))
            assertFalse(html.body().decodeToString().contains("<script>"))
            val rollback = "/api/publications/resume/$resume/change?versionId=$version&rollback=true&target=application:$app:$newer"
            assertEquals(404, call("POST", rollback, "stranger").statusCode())
            assertEquals(204, call("POST", rollback, "publisher").statusCode())
            org.junit.Assert.assertArrayEquals(thumbnail.body(), call("GET", "$submitted/thumbnail").body())
            org.junit.Assert.assertArrayEquals(updatedThumb, call("GET", "$general/thumbnail").body())
            org.junit.Assert.assertArrayEquals(original, call("GET", submitted).body())
            org.junit.Assert.assertArrayEquals(changed, call("GET", general).body())
            assertTrue(call("GET", "$appRoute/history", "publisher").body().decodeToString().contains("rollback"))
            assertEquals(204, call("DELETE", route, "publisher").statusCode())
            assertEquals(404, call("GET", general).statusCode())
            assertEquals(200, call("GET", submitted).statusCode())
            assertEquals(204, call("DELETE", appRoute, "publisher").statusCode())
            assertEquals(404, call("GET", "$submitted/original").statusCode())
            assertEquals(404, call("GET", "$submitted/pdf").statusCode())
            assertEquals(404, call("GET", "$submitted/thumbnail").statusCode())
            assertEquals(404, call("GET", submitted, headers = mapOf("Accept" to "text/html")).statusCode())
        }
    }

    @Test
    fun competingUpdatesAllowOnlyOneWinnerForTheSameExpectedVersion() {
        startBackend(WebApplicationType.SERVLET).use { context ->
            val port = checkNotNull((context as ServletWebServerApplicationContext).webServer).port
            val http = HttpClient.newHttpClient()
            val resume = UUID.randomUUID()
            val original = UUID.randomUUID()
            val pdf = syntheticPdf()
            fun post(path: String, body: ByteArray? = null): HttpResponse<String> {
                val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer publisher")
                if (body != null) request.header("Content-Type", "application/pdf")
                return http.send(
                    request.POST(body?.let { HttpRequest.BodyPublishers.ofByteArray(it) }
                        ?: HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.ofString(),
                )
            }
            post("/api/me")
            val route = "/api/publications/general/$resume"
            assertEquals(200, post("$route?resumeId=$resume&versionId=$original", pdf).statusCode())
            val barrier = java.util.concurrent.CyclicBarrier(2)
            val updates = List(2) {
                val version = UUID.randomUUID()
                CompletableFuture.supplyAsync {
                    barrier.await(10, TimeUnit.SECONDS)
                    val path = "/api/publications/resume/$resume/change?versionId=$version&target=general:$resume:$original"
                    version to post(path, pdf).statusCode()
                }
            }.map { it.get(30, TimeUnit.SECONDS) }
            assertEquals(listOf(204, 409), updates.map { it.second }.sorted())
            val winner = updates.single { it.second == 204 }.first
            val jdbc = context.getBean(JdbcTemplate::class.java)
            assertEquals(winner, jdbc.queryForObject(
                "SELECT current_version_id FROM careersync.resume_link WHERE scope_id=?", UUID::class.java, resume,
            ))
            assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM careersync.publication_event WHERE scope_id=? AND action='update'",
                Int::class.java, resume,
            ))
        }
    }

    @Test
    fun healthReturnsSuccessWithExpectedJson() {
        startBackend(WebApplicationType.SERVLET).use { context ->
            val server = checkNotNull((context as ServletWebServerApplicationContext).webServer)
            val port = server.port
            val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/health"))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build()
            val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())

            assertEquals(200, response.statusCode())
            assertEquals("application/json", response.headers().firstValue("Content-Type").orElse("").substringBefore(';'))
            assertEquals("""{"status":"UP"}""", response.body())
        }
    }

    @Test
    fun migrationCreatesIdentityTableAndRepositoryPersistsIdentity() {
        startBackend(WebApplicationType.NONE).use { context ->
            val jdbc = context.getBean(JdbcTemplate::class.java)
            assertEquals("careersync_test", jdbc.queryForObject("SELECT current_database()", String::class.java))
            assertEquals(
                1,
                jdbc.queryForObject(
                    "SELECT count(*) FROM careersync.flyway_schema_history WHERE version = '1' AND success",
                    Int::class.java,
                ),
            )
            assertEquals(
                1,
                jdbc.queryForObject(
                    "SELECT count(*) FROM careersync.flyway_schema_history WHERE version = '2' AND success",
                    Int::class.java,
                ),
            )
            assertEquals(
                "PRIMARY KEY (id)",
                jdbc.queryForObject(
                    """
                    SELECT pg_get_constraintdef(oid) FROM pg_constraint
                    WHERE conrelid = 'careersync.account_identity'::regclass AND contype = 'p'
                    """.trimIndent(),
                    String::class.java,
                ),
            )

            val repository = context.getBean(AccountIdentityRepository::class.java)
            val id = checkNotNull(repository.saveAndFlush(AccountIdentity()).id)
            try {
                assertEquals(id, repository.findById(id).orElseThrow().id)
            } finally {
                repository.deleteById(id)
            }
            assertFalse(repository.existsById(id))
        }
    }

    @Test
    fun protectedEndpointsRequireVerifiedIdentityAndProvisionAtomically() {
        startBackend(WebApplicationType.SERVLET).use { context ->
            val port = checkNotNull((context as ServletWebServerApplicationContext).webServer).port
            val client = HttpClient.newHttpClient()
            fun send(method: String, token: String?, path: String = "/api/me"): HttpResponse<String> {
                val builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port$path"))
                    .timeout(Duration.ofSeconds(20))
                    .method(method, HttpRequest.BodyPublishers.noBody())
                if (token != null) builder.header("Authorization", "Bearer $token")
                return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
            }
            assertEquals(401, send("GET", null).statusCode())
            assertEquals(401, send("POST", "malformed token").statusCode())
            assertEquals(401, send("GET", "invalid").statusCode())
            assertEquals(401, send("GET", "expired").statusCode())
            assertEquals(503, send("GET", "outage").statusCode())
            assertEquals(200, send("GET", "invalid", "/api/health").statusCode())
            assertEquals(404, send("GET", "first").statusCode())
            val created = send("POST", "first")
            assertEquals(201, created.statusCode())
            assertEquals("no-store", created.headers().firstValue("Cache-Control").orElseThrow())
            assertEquals(200, send("POST", "first").statusCode())
            assertEquals(created.body(), send("GET", "first").body())
            assertEquals(404, send("GET", "second").statusCode())
            assertFalse(created.body() == send("POST", "second").body())

            val calls = List(8) { CompletableFuture.supplyAsync { send("POST", "concurrent") } }
            val responses = calls.map { it.get(25, TimeUnit.SECONDS) }
            assertEquals(1, responses.count { it.statusCode() == 201 })
            assertEquals(7, responses.count { it.statusCode() == 200 })
            assertEquals(1, responses.map { it.body() }.distinct().size)
            val jdbc = context.getBean(JdbcTemplate::class.java)
            assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM careersync.account_identity WHERE firebase_uid = 'synthetic-concurrent'",
                Int::class.java,
            ))
        }
    }

    @Test
    fun upgradeFromV1PreservesExistingUuidWithoutInventingMapping() {
        testDatabase().use { database ->
            database.start()
            val config = Flyway.configure().dataSource(database.jdbcUrl, database.username, database.password)
                .defaultSchema("careersync").target("1")
            config.load().migrate()
            val id = UUID.randomUUID()
            DriverManager.getConnection(database.jdbcUrl, database.username, database.password).use { connection ->
                connection.prepareStatement("INSERT INTO careersync.account_identity (id) VALUES (?)").use {
                    it.setObject(1, id)
                    assertEquals(1, it.executeUpdate())
                }
                assertEquals(1, config.target("2").load().migrate().migrationsExecuted)
                assertEquals(1, config.target("3").load().migrate().migrationsExecuted)
                assertEquals(1, config.target("4").load().migrate().migrationsExecuted)
                connection.createStatement().executeQuery(
                    "SELECT id, firebase_uid FROM careersync.account_identity",
                ).use { rows ->
                    assertEquals(true, rows.next())
                    assertEquals(id, rows.getObject("id", UUID::class.java))
                    assertEquals(null, rows.getString("firebase_uid"))
                    assertFalse(rows.next())
                }
            }
        }
    }

    private fun startBackend(webType: WebApplicationType) =
        SpringApplicationBuilder(CareerSyncApplication::class.java)
            .profiles("isolated-auth-test")
            .web(webType)
            .run(
                "--server.port=0",
                "--CAREERSYNC_PUBLIC_BASE_URL=https://example.test",
                "--CAREERSYNC_STORAGE_MAX_BYTES=4096",
                "--spring.datasource.url=${postgres.jdbcUrl}",
                "--spring.datasource.username=${postgres.username}",
                "--spring.datasource.password=${postgres.password}",
                "--spring.datasource.hikari.jdbc-url=${postgres.jdbcUrl}",
                "--spring.datasource.hikari.username=${postgres.username}",
                "--spring.datasource.hikari.password=${postgres.password}",
                "--spring.flyway.url=${postgres.jdbcUrl}",
                "--spring.flyway.user=${postgres.username}",
                "--spring.flyway.password=${postgres.password}",
            )
}
