package app.saypurse.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The Owner's settings. API keys are encrypted with a key held in the Android Keystore,
 * so they never sit on disk in plain text.
 */
class Settings(context: Context) {
    // "kori" and "kori-secrets" keep their old names so existing installs keep their settings and key.
    private val prefs = context.getSharedPreferences("kori", Context.MODE_PRIVATE).also {
        // The DeepSeek model and address were editable once; drop any value an older version saved.
        if (it.contains("base_url") || it.contains("model")) it.edit().remove("base_url").remove("model").apply()
    }

    var ownerName: String
        get() = prefs.getString("owner_name", "").orEmpty()
        set(v) = prefs.edit().putString("owner_name", v.trim()).apply()

    var deepseekKey: String
        get() = secret("deepseek_key")
        set(v) = putSecret("deepseek_key", v)

    var geminiKey: String
        get() = secret("gemini_key")
        set(v) = putSecret("gemini_key", v)

    var groqKey: String
        get() = secret("groq_key")
        set(v) = putSecret("groq_key", v)

    /** Ask for fingerprint/PIN when opening Saypurse. Quick Capture never needs it (it can only add). */
    var appLock: Boolean
        get() = prefs.getBoolean("app_lock", true)
        set(v) = prefs.edit().putBoolean("app_lock", v).apply()

    /**
     * Show this month's spending and latest Entries on the big home-screen widget. Never shown while
     * Saypurse is locked, whatever this says, since the widget sits outside the lock (home and lock screen).
     */
    var widgetTotals: Boolean
        get() = prefs.getBoolean("widget_totals", !appLock)
        set(v) = prefs.edit().putBoolean("widget_totals", v).apply()

    /** The Trip new spending goes to; 0 when the Owner is just keeping their own. */
    var activeTripId: Long
        get() = prefs.getLong("active_trip_id", 0)
        set(v) = prefs.edit().putLong("active_trip_id", v).apply()

    /** The gentle daily reminder. Off until the Owner turns it on. */
    var reminderOn: Boolean
        get() = prefs.getBoolean("reminder_on", false)
        set(v) = prefs.edit().putBoolean("reminder_on", v).apply()

    /** When the reminder comes, in minutes after midnight. 9 PM by default: after the day's spending is done. */
    var reminderMinute: Int
        get() = prefs.getInt("reminder_minute", 21 * 60)
        set(v) = prefs.edit().putInt("reminder_minute", v.coerceIn(0, 24 * 60 - 1)).apply()

    /** When the last Backup was written (epoch ms), 0 if never. */
    var lastBackupAt: Long
        get() = prefs.getLong("last_backup_at", 0)
        set(v) = prefs.edit().putLong("last_backup_at", v).apply()

    /** No DeepSeek key: Gemini's free tier both hears and understands, within its daily limit. */
    val freeMode: Boolean
        get() = deepseekKey.isBlank()

    val isSetUp: Boolean
        get() = ownerName.isNotBlank() && if (freeMode) geminiKey.isNotBlank() else geminiKey.isNotBlank() || groqKey.isNotBlank()

    private fun secret(name: String): String {
        val stored = prefs.getString(name, null) ?: return ""
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, bytes, 0, 12))
            String(cipher.doFinal(bytes, 12, bytes.size - 12))
        }.getOrDefault("")
    }

    private fun putSecret(name: String, value: String) {
        val v = value.trim()
        if (v.isEmpty()) {
            prefs.edit().remove(name).apply(); return
        }
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val out = cipher.iv + cipher.doFinal(v.toByteArray())
        prefs.edit().putString(name, Base64.encodeToString(out, Base64.NO_WRAP)).apply()
    }

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()
    }

    private companion object {
        const val ALIAS = "kori-secrets"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
