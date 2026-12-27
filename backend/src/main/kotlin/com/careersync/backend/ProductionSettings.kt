package com.careersync.backend

import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import org.springframework.context.annotation.Profile
import org.springframework.core.env.Environment
import org.springframework.stereotype.Component

@Profile("production")
@Component
internal class ProductionSettings(env: Environment) {
    init {
        fun required(name: String) = env.getProperty(name)?.takeIf { it.isNotBlank() }
            ?: error("Missing setting $name")

        val origin = runCatching { URI(required("CAREERSYNC_PUBLIC_BASE_URL")) }.getOrNull()
        val host = origin?.host?.lowercase().orEmpty()
        require(origin?.scheme == "https" && host.contains('.') && host.any { it.isLetter() } &&
            !host.endsWith(".localhost") && origin.userInfo == null && origin.path.isEmpty() &&
            origin.query == null && origin.fragment == null && origin.port in listOf(-1, 443)) {
            "Use the public HTTPS origin without a trailing slash"
        }
        val jdbc = required("CAREERSYNC_DATABASE_URL")
        require(jdbc.matches(Regex("""jdbc:postgresql://[a-zA-Z0-9.-]+(:[0-9]+)?/[a-zA-Z0-9_-]+\?sslmode=verify-full&sslrootcert=/app/supabase-root\.crt"""))) {
            "Use a credential-free PostgreSQL URL with verify-full and the bundled Supabase CA"
        }
        required("CAREERSYNC_DB_USER")
        required("CAREERSYNC_DB_PASSWORD")
        required("CAREERSYNC_FIREBASE_PROJECT_ID")
        require(Files.isReadable(Path.of(required("GOOGLE_APPLICATION_CREDENTIALS")))) {
            "Firebase credential file is unreadable"
        }
        for (key in listOf("ENDPOINT", "REGION", "BUCKET", "ACCESS_KEY", "SECRET_KEY")) {
            required("CAREERSYNC_STORAGE_$key")
        }
    }
}
