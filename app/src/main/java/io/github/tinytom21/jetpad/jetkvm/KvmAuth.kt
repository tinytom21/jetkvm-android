package io.github.tinytom21.jetpad.jetkvm

import io.github.tinytom21.jetpad.AppLog
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Logging in to a JetKVM that has a password (POST /auth/login-local, as its web UI does). */
object KvmAuth {
    sealed interface Result {
        /** [cookie] ("authToken=…") goes on the signaling request. */
        data class Ok(val cookie: String) : Result
        data object WrongPassword : Result
        data class TooManyAttempts(val seconds: Int) : Result

        /** The JetKVM has no password after all. */
        data object NoPassword : Result
        data class Failed(val reason: String) : Result
    }

    /** Blocking: call off the main thread. The password is only sent, never logged. */
    fun login(client: OkHttpClient, address: String, password: String): Result {
        val base = try {
            SignalingProtocol.originFor(SignalingProtocol.signalingUrl(address))
        } catch (e: IllegalArgumentException) {
            return Result.Failed("Invalid address")
        }
        val body = JSONObject().put("password", password).toString()
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("$base/auth/login-local")
            .header("Origin", base)
            .post(body)
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                AppLog.i(TAG, "Login: HTTP ${response.code}")
                when (response.code) {
                    200 -> authCookie(response.headers("Set-Cookie"))?.let { Result.Ok(it) }
                        ?: Result.Failed("The JetKVM accepted the password but sent no login")
                    401 -> Result.WrongPassword
                    429 -> Result.TooManyAttempts(response.header("Retry-After")?.toIntOrNull() ?: 60)
                    400 -> if (response.body.string().contains("noPassword")) Result.NoPassword
                    else Result.Failed("The JetKVM refused the login (HTTP 400)")
                    else -> Result.Failed("The JetKVM refused the login (HTTP ${response.code})")
                }
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "Login failed: ${e.message}")
            Result.Failed("Can't reach the JetKVM: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * The login cookie ("authToken=…", or "__Secure-authToken=…" over HTTPS) from the
     * Set-Cookie headers, ready for a Cookie header; null if there's none.
     */
    fun authCookie(setCookies: List<String>): String? = setCookies
        .map { it.substringBefore(';').trim() }
        .firstOrNull { it.substringBefore('=').endsWith("authToken") && it.substringAfter('=', "").isNotEmpty() }

    private const val TAG = "KvmAuth"
}
