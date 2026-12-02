package com.luma.companion.automation

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/** Uses Android's contact picker, dialer, and SMS composer; it never places or sends automatically. */
class ContactActionActivity : ComponentActivity() {
    private var action: String = ACTION_CALL
    private var body: String = ""

    private val contactPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK || result.data?.data == null) {
            finish()
            return@registerForActivityResult
        }
        val contactUri = result.data!!.data!!
        val number = contentResolver.query(contactUri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        if (number.isNullOrBlank()) {
            Toast.makeText(this, "I couldn't read a number for that contact.", Toast.LENGTH_LONG).show()
            finish()
        } else openDestination(number)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        action = intent.getStringExtra(EXTRA_ACTION) ?: ACTION_CALL
        body = intent.getStringExtra(EXTRA_BODY).orEmpty()
        val recipient = intent.getStringExtra(EXTRA_RECIPIENT).orEmpty().trim()
        val isNumber = recipient.matches(Regex("[+0-9() .-]+")) && recipient.count(Char::isDigit) >= 3
        if (isNumber) openDestination(PhoneNumberUtils.normalizeNumber(recipient))
        else {
            val pickPhone = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            runCatching { contactPicker.launch(pickPhone) }.onFailure {
                Toast.makeText(this, "I couldn't open your contact picker.", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private fun openDestination(number: String) {
        val target = if (action == ACTION_CALL) {
            Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
        } else {
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).apply {
                putExtra("sms_body", body)
                putExtra(Intent.EXTRA_TEXT, body)
            }
        }
        runCatching { startActivity(target) }.onFailure {
            Toast.makeText(this, "No compatible phone or messaging app was found.", Toast.LENGTH_LONG).show()
        }
        finish()
    }

    companion object {
        const val ACTION_CALL = "call"
        const val ACTION_MESSAGE = "message"
        const val EXTRA_ACTION = "action"
        const val EXTRA_RECIPIENT = "recipient"
        const val EXTRA_BODY = "body"
    }
}
