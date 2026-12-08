package com.careersync.backend

import com.careersync.backend.identity.AccountIdentity
import com.careersync.backend.identity.AccountIdentityRepository
import com.careersync.backend.auth.FirebaseIdentityVerifier
import com.careersync.backend.auth.FirebaseVerificationUnavailable
import com.careersync.backend.auth.InvalidFirebaseIdentity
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
        fun firebaseIdentityVerifier() = FirebaseIdentityVerifier { token ->
            when (token) {
                "first", "second", "concurrent" -> "synthetic-$token"
                "outage" -> throw FirebaseVerificationUnavailable()
                else -> throw InvalidFirebaseIdentity()
            }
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
