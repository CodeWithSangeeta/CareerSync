package com.careersync.backend.auth

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.AuthErrorCode
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

fun interface FirebaseIdentityVerifier {
    fun verify(token: String): String
}

class InvalidFirebaseIdentity : RuntimeException()
class FirebaseVerificationUnavailable : RuntimeException()

@Component
class AdminFirebaseIdentityVerifier(
    @param:Value("\${CAREERSYNC_FIREBASE_PROJECT_ID:}") private val projectId: String,
) : FirebaseIdentityVerifier {
    private val appDelegate = lazy {
        check(projectId.isNotBlank() && System.getenv("FIREBASE_AUTH_EMULATOR_HOST") == null)
        FirebaseApp.initializeApp(
            FirebaseOptions.builder()
                .setProjectId(projectId)
                .setCredentials(GoogleCredentials.getApplicationDefault())
                .setConnectTimeout(5_000)
                .setReadTimeout(5_000)
                .build(),
            "careersync-auth",
        )
    }
    private val app by appDelegate

    @jakarta.annotation.PreDestroy
    fun close() {
        if (appDelegate.isInitialized()) app.delete()
    }

    override fun verify(token: String): String {
        val auth = try {
            FirebaseAuth.getInstance(app)
        } catch (_: Exception) {
            throw FirebaseVerificationUnavailable()
        }
        val verified = try {
            auth.verifyIdToken(token, true)
        } catch (error: FirebaseAuthException) {
            when (error.authErrorCode) {
                AuthErrorCode.INVALID_ID_TOKEN, AuthErrorCode.EXPIRED_ID_TOKEN,
                AuthErrorCode.REVOKED_ID_TOKEN, AuthErrorCode.USER_DISABLED,
                AuthErrorCode.USER_NOT_FOUND -> throw InvalidFirebaseIdentity()
                else -> throw FirebaseVerificationUnavailable()
            }
        } catch (_: IllegalArgumentException) {
            throw InvalidFirebaseIdentity()
        }
        val provider = (verified.claims["firebase"] as? Map<*, *>)?.get("sign_in_provider")
        if (provider != "google.com" || verified.uid.isBlank() || verified.uid.length > 128) {
            throw InvalidFirebaseIdentity()
        }
        return verified.uid
    }
}
