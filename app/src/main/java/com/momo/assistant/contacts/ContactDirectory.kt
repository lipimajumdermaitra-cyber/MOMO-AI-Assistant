package com.momo.assistant.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Small, on-device contact index for resolving names in voice requests.
 * Contact names/numbers are read only after the user grants READ_CONTACTS.
 * The index lives in process memory only; no phone numbers are sent to Gemini.
 */
object ContactDirectory {
    data class Entry(val contactId: Long, val displayName: String, val phoneNumbers: List<String>)

    @Volatile private var entries: List<Entry> = emptyList()
    @Volatile var lastSyncAtMillis: Long = 0L
        private set

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    @Synchronized
    fun sync(context: Context): Int {
        check(hasPermission(context)) { "Contacts permission has not been granted." }
        val byId = linkedMapOf<Long, Pair<String, MutableList<String>>>()
        val contactsProjection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME
        )
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            contactsProjection,
            null,
            null,
            ContactsContract.Contacts.DISPLAY_NAME + " COLLATE NOCASE ASC"
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(ContactsContract.Contacts._ID)
            val nameIndex = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val id = if (idIndex >= 0) cursor.getLong(idIndex) else continue
                val name = if (nameIndex >= 0) cursor.getString(nameIndex).orEmpty().trim() else ""
                if (name.isNotBlank()) byId[id] = name to mutableListOf()
            }
        }

        // Read phone rows separately so contacts with no phone number are still indexed by name.
        val phoneProjection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            phoneProjection,
            null,
            null,
            null
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val id = if (idIndex >= 0) cursor.getLong(idIndex) else continue
                val number = if (numberIndex >= 0) cursor.getString(numberIndex).orEmpty().trim() else ""
                val current = byId[id] ?: continue
                if (number.isNotBlank() && number !in current.second) current.second += number
            }
        }
        entries = byId.map { (id, value) -> Entry(id, value.first, value.second.toList()) }
        lastSyncAtMillis = System.currentTimeMillis()
        return entries.size
    }

    fun cachedCount(): Int = entries.size

    /**
     * Returns only names likely relevant to this request. Phone numbers never leave the device.
     * This is supplemental context, not an authorization to message a contact.
     */
    fun contextForRequest(context: Context, request: String): String {
        if (!hasPermission(context)) return ""
        val lower = request.lowercase(Locale.ROOT)
        val contactIntent = listOf("whatsapp", "contact", "call", "message", "text", "মেসেজ", "ফোন", "কল", "হোয়াটসঅ্যাপ", "হোয়াটসাপ")
            .any { lower.contains(it) }
        if (!contactIntent) return ""

        val ignored = setOf("whatsapp", "contact", "call", "message", "text", "send", "open", "search", "chat", "please", "amar", "ke", "kore", "pathao", "dao", "hi", "hello")
        val requestTokens = Regex("[\\p{L}\\p{N}]{3,}")
            .findAll(lower)
            .map { it.value }
            .filterNot { it in ignored }
            .toSet()
        if (requestTokens.isEmpty()) return ""

        val matches = entries.mapNotNull { entry ->
            val nameTokens = Regex("[\\p{L}\\p{N}]{2,}")
                .findAll(entry.displayName.lowercase(Locale.ROOT))
                .map { it.value }
                .toSet()
            if (nameTokens.any { it in requestTokens }) entry.displayName else null
        }.distinct().take(6)
        if (matches.isEmpty()) return ""
        return "On-device contact-name candidates (names only; do not expose or infer phone numbers): ${matches.joinToString(", ")}. Use the exact user-provided recipient and stop if the app shows multiple matches."
    }

    @Synchronized
    fun clearMemory() {
        entries = emptyList()
        lastSyncAtMillis = 0L
    }
}
