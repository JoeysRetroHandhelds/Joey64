package com.joeysretro.joey64.launcher.settings

import com.joeysretro.joey64.JLog
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A RetroAchievements sign-in: the user name and the token the login returned (never the password). */
data class SignIn(val user: String, val token: String)

// A damaged file reads as signed out instead of throwing on every read and write (code audit 3, M10).
private val Context.signInStore: DataStore<Preferences> by preferencesDataStore(name = "signin",
    corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler { androidx.datastore.preferences.core.emptyPreferences() })

/**
 * Keeps the sign-in key encrypted with the Android Keystore (plan, Phase 0): an AES-256/GCM key
 * that never leaves the device's keystore encrypts the token, and only the ciphertext is stored.
 * Its own DataStore file, so it can be left out of backups on its own.
 *
 * A token restored onto another device (or after the app's keys were wiped) can't be decrypted;
 * [load] then answers null and the user signs in again.
 */
class SignInStore(context: Context) {
    private val store = context.applicationContext.signInStore

    suspend fun save(signIn: SignIn) {
        val sealed = KeystoreBox.seal(signIn.token.toByteArray(Charsets.UTF_8))
        store.edit {
            // The Web API key is one account's.
            if (it[USER] != signIn.user) it.remove(WEB_KEY)
            it[USER] = signIn.user
            it[TOKEN] = sealed
        }
    }

    suspend fun load(): SignIn? {
        val p = store.data.first()
        val user = p[USER] ?: return null
        val token = p[TOKEN]?.let(KeystoreBox::open) ?: return null
        return SignIn(user, String(token, Charsets.UTF_8))
    }

    /** Everything kept for the account, its Web API key included. */
    suspend fun clear() = store.edit { it.clear() }

    /**
     * The signed-in account's own Web API key, for the comments on its achievements' pages: sealed as the token is, in the
     * same file, so it's in no backup, settings copy or report either. Null takes it away. Only kept beside [user]'s sign-in.
     */
    suspend fun saveWebKey(user: String, key: String?) {
        val sealed = key?.let { KeystoreBox.seal(it.toByteArray(Charsets.UTF_8)) }
        store.edit { if (it[USER] == user) { if (sealed == null) it.remove(WEB_KEY) else it[WEB_KEY] = sealed } }
    }

    suspend fun loadWebKey(user: String): String? {
        val p = store.data.first()
        if (p[USER] != user) return null
        return p[WEB_KEY]?.let(KeystoreBox::open)?.let { String(it, Charsets.UTF_8) }
    }

    private companion object {
        val USER = stringPreferencesKey("user")
        val TOKEN = stringPreferencesKey("token_sealed")
        val WEB_KEY = stringPreferencesKey("web_key_sealed")
    }
}

/** AES/GCM with a key held by the Android Keystore. Sealed form: base64 of version byte, 12-byte IV, ciphertext + tag. */
internal object KeystoreBox {
    private const val ALIAS = "joey64_signin"
    private const val VERSION: Byte = 1
    private const val TAG = "joey64signin"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    fun seal(plain: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())   // the keystore picks a fresh IV
        val iv = cipher.iv
        val body = cipher.doFinal(plain)
        val out = ByteArray(1 + iv.size + body.size)
        out[0] = VERSION
        iv.copyInto(out, 1)
        body.copyInto(out, 1 + iv.size)
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun open(sealed: String): ByteArray? = try {
        val raw = Base64.decode(sealed, Base64.NO_WRAP)
        require(raw.size > 13 && raw[0] == VERSION)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 1, 12))
        cipher.doFinal(raw, 13, raw.size - 13)
    } catch (e: Exception) {
        JLog.w(TAG, "stored sign-in can't be read (restored from another device?): $e")
        null
    }
}
