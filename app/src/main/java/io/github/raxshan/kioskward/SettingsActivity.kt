package io.github.raxshan.kioskward

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast

/**
 * First-run setup (page + PIN), and afterwards the admin screen behind the PIN: change the
 * page or PIN, open Wi-Fi settings, leave the kiosk, or give up device owner to uninstall.
 */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private var firstRun = false

    private lateinit var url: EditText
    private lateinit var pin: EditText
    private lateinit var pinConfirm: EditText
    private lateinit var keepScreenOn: CheckBox
    private lateinit var allowRotation: CheckBox
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        firstRun = !prefs.isConfigured
        setTitle(R.string.settings_title)
        setContentView(R.layout.activity_settings)

        url = findViewById(R.id.url)
        pin = findViewById(R.id.pin)
        pinConfirm = findViewById(R.id.pin_confirm)
        keepScreenOn = findViewById(R.id.keep_screen_on)
        allowRotation = findViewById(R.id.allow_rotation)
        status = findViewById(R.id.status)

        url.setText(prefs.url)
        keepScreenOn.isChecked = prefs.keepScreenOn
        allowRotation.isChecked = prefs.allowRotation

        findViewById<View>(R.id.intro).visibility = if (firstRun) View.VISIBLE else View.GONE
        findViewById<View>(R.id.admin_section).visibility = if (firstRun) View.GONE else View.VISIBLE
        if (prefs.hasPin) findViewById<TextView>(R.id.pin_label).setText(R.string.label_pin_unchanged)

        findViewById<Button>(R.id.save).setOnClickListener { save() }
        findViewById<Button>(R.id.wifi).setOnClickListener { openSystemSettings(Settings.ACTION_WIFI_SETTINGS) }
        findViewById<Button>(R.id.android_settings).setOnClickListener { openSystemSettings(Settings.ACTION_SETTINGS) }
        findViewById<Button>(R.id.exit_kiosk).setOnClickListener { exitKiosk() }
        findViewById<Button>(R.id.remove_owner).setOnClickListener { confirmRemoveOwner() }
    }

    override fun onResume() {
        super.onResume()
        // Back from Wi-Fi settings: Android's Settings app may not run in the kiosk any more.
        Kiosk.allowSettingsApp(this, false)
        status.setText(if (Kiosk.isDeviceOwner(this)) R.string.status_owner else R.string.status_not_owner)
    }

    @Deprecated("Setup can't be skipped on first run")
    override fun onBackPressed() {
        if (!firstRun) super.onBackPressed()
    }

    private fun save() {
        val newUrl = url.text.toString().trim()
        if (!KioskActivity.isWebUrl(newUrl)) {
            url.error = getString(R.string.error_url)
            return
        }

        val newPin = pin.text.toString()
        val pinRequired = !prefs.hasPin
        if (newPin.isNotEmpty() || pinRequired) {
            if (!Prefs.PIN_PATTERN.matches(newPin)) {
                pin.error = getString(R.string.error_pin_short)
                return
            }
            if (newPin != pinConfirm.text.toString()) {
                pinConfirm.error = getString(R.string.error_pin_mismatch)
                return
            }
            prefs.setPin(newPin)
        }

        prefs.url = newUrl
        prefs.keepScreenOn = keepScreenOn.isChecked
        prefs.allowRotation = allowRotation.isChecked
        prefs.pausedUntilReboot = false
        finish() // the kiosk screen underneath picks up the changes and locks
    }

    private fun openSystemSettings(action: String) {
        Kiosk.allowSettingsApp(this, true)
        try {
            startActivity(Intent(action))
        } catch (e: ActivityNotFoundException) {
            Kiosk.allowSettingsApp(this, false)
        }
    }

    private fun exitKiosk() {
        prefs.pausedUntilReboot = true
        Kiosk.releasePolicies(this)
        startActivity(Intent(this, KioskActivity::class.java).putExtra(KioskActivity.EXTRA_EXIT, true))
        finish()
    }

    private fun confirmRemoveOwner() {
        AlertDialog.Builder(this)
            .setTitle(R.string.remove_owner_confirm_title)
            .setMessage(R.string.remove_owner_confirm)
            .setPositiveButton(R.string.ok) { _, _ ->
                Kiosk.removeDeviceOwner(this)
                Toast.makeText(this, R.string.remove_owner_done, Toast.LENGTH_LONG).show()
                exitKiosk()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
