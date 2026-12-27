package com.careersync.backend

import org.junit.Assert.assertThrows
import org.junit.Test
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.StandardEnvironment

class ProductionSettingsTest {
    private val jdbc = "jdbc:postgresql://db.example.test:5432/demo?sslmode=verify-full&sslrootcert=/app/supabase-root.crt"

    private fun settings(origin: String = "https://demo.example.test", url: String = jdbc) =
        StandardEnvironment().apply {
        val values = mutableMapOf<String, Any>(
            "CAREERSYNC_PUBLIC_BASE_URL" to origin,
            "CAREERSYNC_DATABASE_URL" to url,
            "GOOGLE_APPLICATION_CREDENTIALS" to "settings.gradle.kts",
        )
        for (name in listOf("DB_USER", "DB_PASSWORD", "FIREBASE_PROJECT_ID", "STORAGE_ENDPOINT",
            "STORAGE_REGION", "STORAGE_BUCKET", "STORAGE_ACCESS_KEY", "STORAGE_SECRET_KEY")) {
            values["CAREERSYNC_$name"] = "synthetic"
        }
        propertySources.addFirst(MapPropertySource("synthetic", values))
    }

    @Test
    fun acceptsVerifiedTlsAndPublicOrigin() {
        ProductionSettings(settings())
    }

    @Test
    fun blocksLocalOriginsAndUnverifiedDatabaseConnections() {
        for (origin in listOf("http://demo.example.test", "https://localhost", "https://127.0.0.1")) {
            assertThrows(IllegalArgumentException::class.java) {
                ProductionSettings(settings(origin))
            }
        }
        for (invalid in listOf(
            jdbc.replace("verify-full", "require"),
            jdbc.substringBefore("&"),
            jdbc + "&sslfactory=org.postgresql.ssl.NonValidatingFactory",
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                ProductionSettings(settings(url = invalid))
            }
        }
    }
}
