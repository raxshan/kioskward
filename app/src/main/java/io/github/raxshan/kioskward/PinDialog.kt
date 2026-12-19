package io.github.raxshan.kioskward

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast

/** Asks for the PIN and runs [onOk] only if it's right. */
object PinDialog {
    fun show(activity: Activity, prefs: Prefs, onOk: () -> Unit) {
        val dp = activity.resources.displayMetrics.density
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            isSingleLine = true
        }
        val box = FrameLayout(activity).apply {
            val pad = (24 * dp).toInt()
            setPadding(pad, (8 * dp).toInt(), pad, 0)
            addView(input)
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.pin_title)
            .setView(box)
            .setPositiveButton(R.string.ok, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            input.requestFocus()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                when (val result = prefs.checkPin(input.text.toString())) {
                    Prefs.PinResult.Ok -> {
                        dialog.dismiss()
                        onOk()
                    }
                    Prefs.PinResult.Wrong -> {
                        input.text.clear()
                        input.error = activity.getString(R.string.pin_wrong)
                    }
                    is Prefs.PinResult.Locked -> {
                        dialog.dismiss()
                        Toast.makeText(activity, activity.getString(R.string.pin_locked, result.seconds), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
    }
}
