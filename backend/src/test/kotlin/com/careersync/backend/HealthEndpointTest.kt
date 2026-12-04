package com.careersync.backend

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.springframework.boot.runApplication
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext

class HealthEndpointTest {
    @Test
    fun healthReturnsSuccessWithExpectedJson() {
        runApplication<CareerSyncApplication>("--server.port=0").use { context ->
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
}
