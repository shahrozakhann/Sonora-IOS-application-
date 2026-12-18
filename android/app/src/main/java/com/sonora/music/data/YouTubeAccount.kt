package com.sonora.music.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The signed-in YouTube account. The session cookies from the Google sign-in page are the only
 * credential kept. They're encrypted with an AES-256-GCM key that lives in the Android Keystore
 * (it never leaves the device's secure hardware), and are only ever sent to youtube.com.
 */
object YouTubeAccount {
    data class Profile(val name: String, val handle: String?, val avatarUrl: String?)

    sealed interface State {
        data object SignedOut : State
        data class SignedIn(val profile: Profile?) : State
    }

    private const val KEY_ALIAS = "sonora_youtube_session"
    private lateinit var prefs: SharedPreferences
    @Volatile private var cookieHeader: String? = null

    private val _state = MutableStateFlow<State>(State.SignedOut)
    val state: StateFlow<State> = _state

    val isSignedIn: Boolean get() = cookieHeader != null

    fun init(context: Context) {
        prefs = context.getSharedPreferences("youtube_account", Context.MODE_PRIVATE)
        cookieHeader = prefs.getString("session", null)?.let { runCatching { decrypt(it) }.getOrNull() }
            ?.takeIf(::hasSessionCookie)
        _state.value = if (cookieHeader == null) State.SignedOut else State.SignedIn(loadProfile())
    }

    /** The Cookie header for youtube.com requests, or null when signed out. */
    fun cookies(): String? = cookieHeader

    fun hasSessionCookie(header: String): Boolean =
        header.contains("SAPISID=") || header.contains("__Secure-3PAPISID=")

    fun saveSession(header: String) {
        require(hasSessionCookie(header)) { "Not a signed-in YouTube session" }
        cookieHeader = header
        prefs.edit().putString("session", encrypt(header)).remove("profile").apply()
        _state.value = State.SignedIn(null)
    }

    fun saveProfile(profile: Profile) {
        if (cookieHeader == null) return
        prefs.edit().putString(
            "profile",
            JSONObject().put("name", profile.name).put("handle", profile.handle ?: "").put("avatar", profile.avatarUrl ?: "").toString(),
        ).apply()
        _state.value = State.SignedIn(profile)
    }

    fun signOut() {
        cookieHeader = null
        prefs.edit().clear().apply()
        // Also clear anything the sign-in WebView kept.
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        _state.value = State.SignedOut
    }

    private fun loadProfile(): Profile? = prefs.getString("profile", null)?.let {
        runCatching {
            val o = JSONObject(it)
            Profile(o.getString("name"), o.optString("handle").ifBlank { null }, o.optString("avatar").ifBlank { null })
        }.getOrNull()
    }

    // ---- Keystore encryption ----

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val ct = cipher.doFinal(plain.toByteArray())
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val (iv, ct) = stored.split(":", limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        return String(cipher.doFinal(ct))
    }
}
