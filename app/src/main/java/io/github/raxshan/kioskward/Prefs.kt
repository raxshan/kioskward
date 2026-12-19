package io.github.raxshan.kioskward

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom

/** Everything the app remembers: the page, the PIN (salted hash only) and a few switches. */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("kiosk", Context.MODE_PRIVATE)

    var url: String
        get() = sp.getString(KEY_URL, "") ?: ""
        set(value) = sp.edit().putString(KEY_URL, value.trim()).apply()

    var keepScreenOn: Boolean
        get() = sp.getBoolean(KEY_SCREEN_ON, true)
        set(value) = sp.edit().putBoolean(KEY_SCREEN_ON, value).apply()

    var allowRotation: Boolean
        get() = sp.getBoolean(KEY_ROTATION, true)
        set(value) = sp.edit().putBoolean(KEY_ROTATION, value).apply()

    /** Set by "Exit kiosk until restart"; cleared on boot so the device locks itself again. */
    var pausedUntilReboot: Boolean
        get() = sp.getBoolean(KEY_PAUSED, false)
        set(value) = sp.edit().putBoolean(KEY_PAUSED, value).apply()

    val hasPin: Boolean get() = sp.contains(KEY_PIN_HASH)

    /** Ready to run once there's both a page and a PIN to get back out. */
    val isConfigured: Boolean get() = url.isNotBlank() && hasPin

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        sp.edit()
            .putString(KEY_PIN_SALT, salt.toHex())
            .putString(KEY_PIN_HASH, hash(pin, salt))
            .putInt(KEY_FAILS, 0)
            .apply()
    }

    /** Forgets the PIN; the kiosk then asks for a new one, as on first run. */
    fun clearPin() {
        sp.edit().remove(KEY_PIN_HASH).remove(KEY_PIN_SALT).putInt(KEY_FAILS, 0).putLong(KEY_LOCKED_UNTIL, 0).apply()
    }

    /**
     * Checks a PIN. After [MAX_FAILS] wrong tries in a row it refuses every try for
     * [LOCKOUT_MS]; the result says how long is left.
     */
    fun checkPin(pin: String, now: Long = System.currentTimeMillis()): PinResult {
        val lockedUntil = sp.getLong(KEY_LOCKED_UNTIL, 0)
        if (now < lockedUntil) return PinResult.Locked(((lockedUntil - now) / 1000 + 1).toInt())

        val salt = sp.getString(KEY_PIN_SALT, null)?.fromHex() ?: return PinResult.Wrong
        val expected = sp.getString(KEY_PIN_HASH, null) ?: return PinResult.Wrong
        if (MessageDigest.isEqual(hash(pin, salt).toByteArray(), expected.toByteArray())) {
            sp.edit().putInt(KEY_FAILS, 0).putLong(KEY_LOCKED_UNTIL, 0).apply()
            return PinResult.Ok
        }

        val fails = sp.getInt(KEY_FAILS, 0) + 1
        return if (fails >= MAX_FAILS) {
            sp.edit().putInt(KEY_FAILS, 0).putLong(KEY_LOCKED_UNTIL, now + LOCKOUT_MS).apply()
            PinResult.Locked((LOCKOUT_MS / 1000).toInt())
        } else {
            sp.edit().putInt(KEY_FAILS, fails).apply()
            PinResult.Wrong
        }
    }

    sealed interface PinResult {
        data object Ok : PinResult
        data object Wrong : PinResult
        data class Locked(val seconds: Int) : PinResult
    }

    private fun hash(pin: String, salt: ByteArray): String {
        // Many rounds so a copied prefs file can't be brute-forced in an instant.
        var digest = salt + pin.toByteArray()
        val md = MessageDigest.getInstance("SHA-256")
        repeat(HASH_ROUNDS) { digest = md.digest(digest + salt) }
        return digest.toHex()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    companion object {
        private const val KEY_URL = "url"
        private const val KEY_SCREEN_ON = "keep_screen_on"
        private const val KEY_ROTATION = "allow_rotation"
        private const val KEY_PAUSED = "paused_until_reboot"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_FAILS = "pin_fails"
        private const val KEY_LOCKED_UNTIL = "pin_locked_until"

        const val MAX_FAILS = 5
        const val LOCKOUT_MS = 60_000L
        private const val HASH_ROUNDS = 20_000

        val PIN_PATTERN = Regex("^\\d{4,12}$")
    }
}
