package com.halotap.app.setup

import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import com.halotap.app.escalation.EmergencyContact

/**
 * The system contact picker, restricted to phone-number rows. A picker rather than
 * READ_CONTACTS: it grants access to the chosen row only, never the whole address book.
 */
fun pickContactIntent(): Intent =
    Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

fun Context.resolvePickedContact(data: Intent?): EmergencyContact? {
    val uri = data?.data ?: return null
    val projection = arrayOf(
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER,
    )
    return contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val name = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: return@use null
        val rawNumber = cursor.getString(1) ?: return@use null
        val number = rawNumber.filter { it.isDigit() || it == '+' }
        if (number.isBlank()) null else EmergencyContact(name = name, phoneNumber = number)
    }
}
