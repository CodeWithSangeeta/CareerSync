package com.sangeeta.careersync.app.auth

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal fun permitsBackendUrl(uri: URI, debug: Boolean, apiLevel: Int): Boolean =
    uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null &&
        (uri.scheme == "https" || (debug && apiLevel >= 24 && uri.scheme == "http" && uri.host == "localhost"))

internal fun accountReadTimeout(endpoint: URI) = if (endpoint.scheme == "https") 90_000 else 8_000

internal class AccountApi(private val endpoint: URI) {
    suspend fun currentAccount(token: String): ApiResult = withContext(Dispatchers.IO) {
        when (val result = request("GET", token)) {
            ApiResult.Missing -> request("POST", token)
            else -> result
        }
    }

    private fun request(method: String, token: String): ApiResult {
        val connection = endpoint.toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = accountReadTimeout(endpoint)
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            return when (connection.responseCode) {
                200, 201 -> connection.inputStream.bufferedReader().use { reader ->
                    ApiResult.Account(UUID.fromString(JSONObject(reader.readText()).getString("accountId")))
                }
                401 -> ApiResult.Unauthorized
                404 -> ApiResult.Missing
                else -> throw IOException("Account service unavailable")
            }
        } finally {
            connection.disconnect()
        }
    }
}

internal sealed interface ApiResult {
    data class Account(val id: UUID) : ApiResult
    data object Missing : ApiResult
    data object Unauthorized : ApiResult
}

internal suspend fun verifyAccount(
    token: suspend (forceRefresh: Boolean) -> String,
    request: suspend (String) -> ApiResult,
): ApiResult {
    val result = request(token(false))
    return if (result == ApiResult.Unauthorized) request(token(true)) else result
}
