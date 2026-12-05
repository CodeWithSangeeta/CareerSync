package com.careersync.backend

import com.careersync.backend.identity.AccountIdentity
import com.careersync.backend.identity.AccountIdentityRepository
import com.github.dockerjava.api.model.ExposedPort
import com.github.dockerjava.api.model.PortBinding
import com.github.dockerjava.api.model.Ports
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.BeforeClass
import org.junit.Test
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.postgresql.PostgreSQLContainer

class BackendIntegrationTest {
    companion object {
        private val postgres = PostgreSQLContainer("postgres:17.12")
            .withDatabaseName("careersync_test")
            .withUsername("careersync_test")
            .withPassword(UUID.randomUUID().toString())
            .withInitScript("db/test-schema.sql")
            .withCreateContainerCmdModifier { command ->
                checkNotNull(command.hostConfig).withPortBindings(
                    PortBinding(Ports.Binding.bindIp("127.0.0.1"), ExposedPort.tcp(5432)),
                )
            }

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

    private fun startBackend(webType: WebApplicationType) =
        SpringApplicationBuilder(CareerSyncApplication::class.java)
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
