package com.kairotask.app.feature.birthdays

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.kairotask.app.core.engine.RawContactBirthday
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 100% local Android ContactsContract birthday reader.
 * Reads `ContactsContract.CommonDataKinds.Event` where `TYPE == TYPE_BIRTHDAY`
 * and resolves optional phone numbers strictly on-device with zero network transmission.
 */
@Singleton
class LocalContactsBirthdayImporter @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun readLocalBirthdays(): List<RawContactBirthday> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) return@withContext emptyList()

        val resolver = context.contentResolver
        val results = mutableListOf<RawContactBirthday>()
        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Event.START_DATE
        )
        val selection = "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.Event.TYPE} = ?"
        val selectionArgs = arrayOf(
            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString()
        )

        runCatching {
            resolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val lookupIdx = cursor.getColumnIndex(ContactsContract.Contacts.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val dateIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Event.START_DATE)

                while (cursor.moveToNext()) {
                    val contactId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val lookupKey = if (lookupIdx >= 0) cursor.getString(lookupIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim() else null
                    val rawDate = if (dateIdx >= 0) cursor.getString(dateIdx)?.trim() else null
                    if (!name.isNullOrBlank() && !rawDate.isNullOrBlank()) {
                        val phone = contactId?.let { lookupFirstPhone(it) }
                        results += RawContactBirthday(
                            lookupKey = lookupKey,
                            displayName = name,
                            phoneNumber = phone,
                            rawBirthdayString = rawDate
                        )
                    }
                }
            }
        }
        results
    }

    private fun lookupFirstPhone(contactId: String): String? {
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                arrayOf(contactId),
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.trim() else null
            }
        }.getOrNull()
    }
}
