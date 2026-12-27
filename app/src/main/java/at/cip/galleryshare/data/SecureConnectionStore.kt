package at.cip.galleryshare.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class NextcloudSettings(
    val server: String,
    val username: String,
    val appPassword: String,
    val sourceDirectory: String,
    val shareDirectory: String = "",
    /** Resolved from the server at runtime, never stored. */
    val userId: String = username
)

/**
 * Android Keystore backed AES-GCM configuration. No plaintext credential preferences.
 * Each save uses a fresh nonce. Encrypted blobs are private to this app.
 */
class SecureConnectionStore(context: Context) {
    private val prefs = context.getSharedPreferences("connection_v1", Context.MODE_PRIVATE)
    private val alias = "gallery_share_nextcloud_key_v1"

    fun load(): NextcloudSettings? {
        return try {
        val nonce = prefs.getString("iv", null) ?: return null
        val ciphertext = prefs.getString("data", null) ?: return null
        val decoded = decrypt(nonce, ciphertext)
        val json = org.json.JSONObject(decoded)
        NextcloudSettings(
            json.getString("server"), json.getString("username"),
            json.getString("password"),
            // Earlier previews could be configured with a test photo folder only.
            json.getString("sourceDirectory").ifBlank { json.optString("testSource") },
            json.optString("testDestination")
        )
    } catch (_: Exception) {
        // Keystore keys may be unavailable after restore or device changes.
        null
    }

    }

    fun save(settings: NextcloudSettings) {
        require(settings.server.startsWith("https://"))
        require(settings.username.isNotBlank() && settings.appPassword.isNotBlank())
        if (settings.shareDirectory.isNotEmpty()) ShareFolders(settings)
        else require(sourceDirectories(settings.sourceDirectory).isNotEmpty())
        val json = org.json.JSONObject().apply {
            put("server", settings.server.trim().trimEnd('/'))
            put("username", settings.username.trim())
            put("password", settings.appPassword)
            put("sourceDirectory", settings.sourceDirectory.trim())
            put("testDestination", settings.shareDirectory)
        }.toString()
        val (iv, data) = encrypt(json)
        check(prefs.edit().putString("iv", iv).putString("data", data).commit())
    }

    private fun decrypt(nonce: String, data: String, binding: String? = null): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(nonce, Base64.NO_WRAP)))
        binding?.let { cipher.updateAAD(it.toByteArray()) }
        return String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)), StandardCharsets.UTF_8)
    }

    private fun encrypt(json: String, binding: String? = null): Pair<String, String> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        binding?.let { cipher.updateAAD(it.toByteArray()) }
        val encrypted = cipher.doFinal(json.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) to Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    fun journal() = object : LinkJournal {
        override fun read(id: String): String? {
            val parts = prefs.getString("job:$id", null)?.split(':') ?: return null
            return decrypt(parts[0], parts[1], "job:$id")
        }

        override fun write(id: String, value: String) {
            val (iv, data) = encrypt(value, "job:$id")
            check(prefs.edit().putString("job:$id", "$iv:$data").commit())
        }

        override fun ids() = prefs.all.keys.filter { it.startsWith("job:") }.map { it.removePrefix("job:") }

        override fun remove(id: String) = check(prefs.edit().remove("job:$id").commit())
    }

    /** Decrypted settings and link records for a transfer to another app on this device. Never store or log this. */
    fun export(): String? {
        val nonce = prefs.getString("iv", null) ?: return null
        val settings = decrypt(nonce, prefs.getString("data", null) ?: return null)
        val journal = journal()
        val jobs = org.json.JSONObject()
        for (id in journal.ids()) jobs.put(id, journal.read(id))
        return org.json.JSONObject().put("format", 1).put("settings", settings).put("jobs", jobs).toString()
    }

    /** Takes over an [export] in one step. Existing settings or records are never overwritten. */
    fun import(value: String): Boolean {
        if (prefs.all.isNotEmpty()) return false
        val json = org.json.JSONObject(value)
        require(json.getInt("format") == 1)
        val (iv, data) = encrypt(json.getString("settings"))
        val edit = prefs.edit().putString("iv", iv).putString("data", data)
        val jobs = json.getJSONObject("jobs")
        for (id in jobs.keys()) {
            val (jobIv, job) = encrypt(jobs.getString(id), "job:$id")
            edit.putString("job:$id", "$jobIv:$job")
        }
        return edit.commit() && load() != null
    }

    fun clear() {
        check(prefs.edit().clear().commit())
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return generator.generateKey()
    }

    companion object {
        fun sourceDirectories(input: String): List<String> {
            val paths = input.lines().map(String::trim).filter(String::isNotEmpty)
            return if (paths.isNotEmpty() && paths.size <= 20 && paths.all(::isValidSourceDirectory)) paths.distinct() else emptyList()
        }

        fun isValidSourceDirectory(path: String): Boolean =
            path.startsWith("/") && path != "/" && !path.contains("//") &&
                !path.contains('%') && !path.contains('\\') &&
                path.split('/').drop(1).none { it.isEmpty() || it == "." || it == ".." }
    }
}
