package io.ahara.airwave.widget

import android.content.Context
import android.net.Uri
import android.util.Base64
import io.ahara.airwave.BuildConfig
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

class CognitoAuthException(message: String) : IllegalStateException(message)

class CognitoOAuthClient(
    authDomain: String,
    private val clientId: String,
    private val redirectUri: String = REDIRECT_URI,
) {
    private val baseUrl =
        "https://${authDomain.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')}"

    fun createAuthorizationRequest(): Pair<Uri, PendingOAuthFlow> {
        val state = randomBase64Url(24)
        val codeVerifier = randomBase64Url(32)
        val challengeBytes =
            MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge = Base64.encodeToString(
            challengeBytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        val uri = Uri.parse("$baseUrl/oauth2/authorize").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("scope", OAUTH_SCOPE)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
        return uri to PendingOAuthFlow(state = state, codeVerifier = codeVerifier)
    }

    fun exchangeCode(code: String, codeVerifier: String): CognitoSession {
        val response = postForm(
            "$baseUrl/oauth2/token",
            linkedMapOf(
                "grant_type" to "authorization_code",
                "client_id" to clientId,
                "code" to code,
                "redirect_uri" to redirectUri,
                "code_verifier" to codeVerifier,
            ),
        )
        return parseTokenResponse(response)
    }

    fun refresh(session: CognitoSession): CognitoSession {
        if (session.refreshToken.isBlank()) {
            throw CognitoAuthException("Session expired. Open the app and sign in again.")
        }
        val response = postForm(
            "$baseUrl/oauth2/token",
            linkedMapOf(
                "grant_type" to "refresh_token",
                "client_id" to clientId,
                "refresh_token" to session.refreshToken,
            ),
        )
        return parseTokenResponse(
            response,
            fallbackUsername = session.username,
            fallbackRefreshToken = session.refreshToken,
        )
    }

    private fun parseTokenResponse(
        json: JSONObject,
        fallbackUsername: String = "",
        fallbackRefreshToken: String = "",
    ): CognitoSession {
        val accessToken = json.optString("access_token")
        if (accessToken.isBlank()) {
            throw CognitoAuthException("Cognito did not return an access token.")
        }
        val idToken = json.optString("id_token")
        val refreshToken = json.optString("refresh_token").ifBlank { fallbackRefreshToken }
        val expiresInSeconds = json.optLong("expires_in", 3600L)
        val username = extractDisplayName(idToken, accessToken)
            .ifBlank { fallbackUsername }
            .ifBlank { "Ahara user" }
        return CognitoSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtMillis = System.currentTimeMillis() + expiresInSeconds * 1000L,
            username = username,
        )
    }

    private fun extractDisplayName(idToken: String, accessToken: String): String {
        val idClaims = decodeJwtPayload(idToken)
        if (idClaims != null) {
            listOf("name", "preferred_username", "email", "cognito:username")
                .firstNotNullOfOrNull { key -> idClaims.optString(key).ifBlank { null } }
                ?.let { return it }
        }
        val accessClaims = decodeJwtPayload(accessToken)
        if (accessClaims != null) {
            listOf("username", "sub")
                .firstNotNullOfOrNull { key -> accessClaims.optString(key).ifBlank { null } }
                ?.let { return it }
        }
        return ""
    }

    private fun decodeJwtPayload(jwt: String): JSONObject? {
        if (jwt.isBlank()) return null
        val parts = jwt.split('.')
        if (parts.size < 2) return null
        return runCatching {
            val bytes = Base64.decode(
                parts[1],
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
            )
            JSONObject(String(bytes, Charsets.UTF_8))
        }.getOrNull()
    }

    private fun postForm(endpoint: String, params: Map<String, String>): JSONObject {
        val encodedBody = params.entries.joinToString("&") { (key, value) ->
            "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
        }
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 12_000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "application/json")
        }
        try {
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { it.write(encodedBody) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val error = runCatching { JSONObject(text) }.getOrNull()
                val message = error?.optString("error_description")
                    ?.ifBlank { error.optString("error") }
                    ?.ifBlank { error.optString("message") }
                    ?.ifBlank { null }
                    ?: "OAuth HTTP $status"
                throw CognitoAuthException(message)
            }
            return JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }

    private fun randomBase64Url(numBytes: Int): String {
        val bytes = ByteArray(numBytes)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
    }

    companion object {
        const val REDIRECT_SCHEME = "io.ahara.airwave"
        const val REDIRECT_PATH = "/oauth2redirect"
        const val LOGOUT_PATH = "/logout"
        const val REDIRECT_URI = "$REDIRECT_SCHEME:$REDIRECT_PATH"
        private const val OAUTH_SCOPE = "openid email profile"
    }
}

object AirwaveAuthManager {
    private const val REFRESH_SKEW_MILLIS = 60_000L
    private val client = CognitoOAuthClient(
        BuildConfig.COGNITO_AUTH_DOMAIN,
        BuildConfig.COGNITO_CLIENT_ID,
    )

    fun startSignIn(context: Context): Uri {
        val (uri, pending) = client.createAuthorizationRequest()
        SecureTokenStore.savePendingAuth(context, pending)
        return uri
    }

    fun completeSignIn(context: Context, callbackUri: Uri): CognitoSession {
        val oauthError = callbackUri.getQueryParameter("error")
        if (!oauthError.isNullOrBlank()) {
            SecureTokenStore.clearPendingAuth(context)
            val description = callbackUri.getQueryParameter("error_description")
            throw CognitoAuthException(description?.ifBlank { null } ?: oauthError)
        }
        val code = callbackUri.getQueryParameter("code").orEmpty()
        val state = callbackUri.getQueryParameter("state").orEmpty()
        val pending = SecureTokenStore.consumePendingAuth(context)
        if (pending == null || code.isBlank() || state != pending.state) {
            throw CognitoAuthException("Sign-in session expired or did not match. Please try again.")
        }
        val session = client.exchangeCode(code, pending.codeVerifier)
        SecureTokenStore.save(context, session)
        return session
    }

    @Synchronized
    fun accessToken(context: Context): String {
        val session = SecureTokenStore.load(context)
            ?: throw IllegalStateException("Open the app and sign in")
        if (session.expiresAtMillis > System.currentTimeMillis() + REFRESH_SKEW_MILLIS) {
            return session.accessToken
        }
        val refreshed = client.refresh(session)
        SecureTokenStore.save(context, refreshed)
        return refreshed.accessToken
    }

    fun signOut(context: Context) {
        SecureTokenStore.clearPendingAuth(context)
        SecureTokenStore.clear(context)
    }
}
