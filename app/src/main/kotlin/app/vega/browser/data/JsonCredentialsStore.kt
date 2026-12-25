package app.vega.browser.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface CredentialsRepository {
    fun findAll(): List<Credential>
    fun find(site: String): Credential?
    fun save(credential: Credential)
    fun remove(site: String)
    fun count(): Int
}

/**
 * Saved logins, sealed with an AES-256-GCM key that the Android Keystore generates and
 * never exports. The file holds one sealed blob (IV + ciphertext), so usernames are
 * encrypted too. A key that the system invalidated (a lock-screen change) makes the old
 * file unreadable: the store then starts empty rather than crashing.
 */
class JsonCredentialsStore(private val file: File) : CredentialsRepository {

    private var items: List<Credential> = read()

    override fun findAll(): List<Credential> = items

    override fun find(site: String): Credential? = Credentials.find(items, site)

    override fun count(): Int = items.size

    override fun save(credential: Credential) {
        items = Credentials.upsert(items, credential)
        persist()
    }

    override fun remove(site: String) {
        items = Credentials.remove(items, site)
        persist()
    }

    private fun read(): List<Credential> {
        if (!file.exists()) return emptyList()
        val sealed = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        val plain = SecretBox.open(sealed)
        if (plain == null) {
            Log.w(TAG, "saved logins could not be decrypted; starting empty")
            return emptyList()
        }
        return CredentialsJson.fromJson(plain)
    }

    private fun persist() {
        val sealed = runCatching { SecretBox.seal(CredentialsJson.toJson(items)) }.getOrNull() ?: return
        runCatching { file.writeText(sealed) }
            .onFailure { Log.w(TAG, "could not write saved logins", it) }
    }

    private companion object {
        const val TAG = "JsonCredentialsStore"
    }
}

/** AES-256-GCM with a Keystore key: [seal] returns base64(IV ‖ ciphertext). */
internal object SecretBox {

    private const val KEY_ALIAS = "vega.logins"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + body, Base64.NO_WRAP)
    }

    /** The plain text, or null when the key or the blob is unusable. */
    fun open(sealed: String): String? = try {
        val all = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            key(),
            GCMParameterSpec(TAG_BITS, all.copyOfRange(0, IV_BYTES))
        )
        String(cipher.doFinal(all.copyOfRange(IV_BYTES, all.size)), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}
