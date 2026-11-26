package com.scamurai.app.feature.profile.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.scamurai.app.core.network.BackendException
import com.scamurai.app.core.network.BackendHttp
import org.json.JSONObject

data class Account(val userId: String, val email: String, val displayName: String, val createdAt: String)

/**
 * Email + password accounts backed by the Scamurai JWT API. Tokens live in this app's private
 * storage; the password is never stored.
 */
class AuthRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("scamurai_auth", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    val account: Account?
        get() {
            val raw = prefs.getString(KEY_ACCOUNT, null) ?: return null
            return runCatching { parseAccount(JSONObject(raw)) }.getOrNull()
        }

    val isSignedIn: Boolean get() = prefs.getString(KEY_REFRESH, null) != null && account != null

    fun register(name: String, email: String, password: String, callback: (Result<Account>) -> Unit) = async(callback) {
        BackendHttp.postJson(
            "/auth/register",
            JSONObject().put("display_name", name).put("email", email).put("password", password).toString(),
        )
        signIn(email, password)
    }

    fun login(email: String, password: String, callback: (Result<Account>) -> Unit) = async(callback) {
        signIn(email, password)
    }

    /** Re-fetches the profile, refreshing the access token once if it expired. */
    fun refreshProfile(callback: (Result<Account>) -> Unit) = async(callback) {
        val access = prefs.getString(KEY_ACCESS, null) ?: throw BackendException("Not signed in.")
        try {
            fetchMe(access)
        } catch (e: BackendException) {
            if (e.code != 401) throw e
            fetchMe(refreshTokens())
        }
    }

    /** Revokes the refresh token on the server when possible, then forgets everything locally. */
    fun logout(callback: () -> Unit) {
        val refresh = prefs.getString(KEY_REFRESH, null)
        prefs.edit().clear().apply()
        Thread {
            if (refresh != null) runCatching {
                BackendHttp.postJson("/auth/logout", JSONObject().put("refresh_token", refresh).toString())
            }
            main.post(callback)
        }.apply { name = "scamurai-logout"; start() }
    }

    private fun signIn(email: String, password: String): Account {
        val tokens = JSONObject(
            BackendHttp.postJson("/auth/login", JSONObject().put("email", email).put("password", password).toString())
        )
        storeTokens(tokens)
        return fetchMe(tokens.getString("access_token"))
    }

    private fun refreshTokens(): String {
        val refresh = prefs.getString(KEY_REFRESH, null) ?: throw BackendException("Please sign in again.", code = 401)
        val tokens = try {
            JSONObject(BackendHttp.postJson("/auth/refresh", JSONObject().put("refresh_token", refresh).toString()))
        } catch (e: BackendException) {
            if (e.code == 401) prefs.edit().clear().apply()
            throw BackendException("Your session expired. Please sign in again.", e, e.code)
        }
        storeTokens(tokens)
        return tokens.getString("access_token")
    }

    private fun fetchMe(access: String): Account {
        val json = JSONObject(BackendHttp.getJson("/auth/me", token = access))
        prefs.edit().putString(KEY_ACCOUNT, json.toString()).apply()
        return parseAccount(json)
    }

    private fun storeTokens(tokens: JSONObject) {
        prefs.edit()
            .putString(KEY_ACCESS, tokens.getString("access_token"))
            .putString(KEY_REFRESH, tokens.getString("refresh_token"))
            .apply()
    }

    private fun parseAccount(json: JSONObject) = Account(
        userId = json.optString("user_id"),
        email = json.optString("email"),
        displayName = json.optString("display_name"),
        createdAt = json.optString("created_at"),
    )

    private fun <T> async(callback: (Result<T>) -> Unit, block: () -> T) {
        Thread {
            val result = runCatching(block).recoverCatching { error ->
                if (error is BackendException) throw error
                throw BackendException("Something went wrong. Please try again.", error)
            }
            main.post { callback(result) }
        }.apply { name = "scamurai-auth"; start() }
    }

    private companion object {
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_ACCOUNT = "account"
    }
}
