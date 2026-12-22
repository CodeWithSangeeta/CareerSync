package com.careersync.backend

import com.careersync.backend.publishing.S3ResumeStorage
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.springframework.core.env.StandardEnvironment

internal class SupabaseStorageSmokeTest {
    @Test
    fun syntheticPdfRoundTripsInPrivateBucketAndIsDeleted() {
        assumeTrue(System.getenv("CAREERSYNC_STORAGE_SMOKE") == "true")
        val env = StandardEnvironment()
        val storage = S3ResumeStorage(env)
        val key = "smoke/${UUID.randomUUID()}.pdf"
        try {
            try {
                val pdf = syntheticPdf()
                storage.upload(key, pdf)
                assertArrayEquals(pdf, storage.open(key).use { it.readAllBytes() })
                val endpoint = URI(env.getRequiredProperty("CAREERSYNC_STORAGE_ENDPOINT"))
                val bucket = env.getRequiredProperty("CAREERSYNC_STORAGE_BUCKET")
                val publicUrl = URI("https", endpoint.host, "/storage/v1/object/public/$bucket/$key", null)
                val response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build().send(
                    HttpRequest.newBuilder(publicUrl).timeout(Duration.ofSeconds(10)).GET().build(),
                    HttpResponse.BodyHandlers.discarding(),
                )
                assertTrue("Expected anonymous object access to be denied", response.statusCode() in setOf(400, 401, 403, 404))
            } catch (_: Exception) {
                throw AssertionError("Synthetic storage upload, read, or privacy probe failed")
            } finally {
                try { storage.delete(key) } catch (_: Exception) { throw AssertionError("Synthetic storage cleanup failed") }
            }
        } finally {
            storage.close()
        }
    }
}

internal fun syntheticPdf(): ByteArray = PDDocument().use { document ->
    document.addPage(PDPage())
    ByteArrayOutputStream().use { output ->
        document.save(output)
        output.toByteArray()
    }
}
