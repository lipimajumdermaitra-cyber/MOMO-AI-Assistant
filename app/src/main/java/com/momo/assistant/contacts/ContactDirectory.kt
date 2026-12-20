package com.momo.assistant.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * On-device contact index for resolving names, phone numbers, and email addresses
 * in WhatsApp, Email, Call, and SMS requests.
 * Contact records are read only after explicit READ_CONTACTS permission and stay in memory.
 */
object ContactDirectory {
    data class Entry(
        val contactId: Long,
        val displayName: String,
        val phoneNumbers: List<String>,
        val emails: List<String> = emptyList()
    )

    sealed class ContactLookupResult {
        data class UniquePhone(val displayName: String, val phoneNumber: String) : ContactLookupResult()
        data class UniqueEmail(val displayName: String, val email: String) : ContactLookupResult()
        data class Ambiguous(val names: List<String>) : ContactLookupResult()
        data object NotFound : ContactLookupResult()
    }

    @Volatile private var entries: List<Entry> = emptyList()
    @Volatile var lastSyncAtMillis: Long = 0L
        private set

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    @Synchronized
    fun sync(context: Context): Int {
        check(hasPermission(context)) { "Contacts permission has not been granted." }
        val byId = linkedMapOf<Long, Triple<String, MutableList<String>, MutableList<String>>>()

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
                if (name.isNotBlank()) byId[id] = Triple(name, mutableListOf(), mutableListOf())
            }
        }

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

        val emailProjection = arrayOf(
            ContactsContract.CommonDataKinds.Email.CONTACT_ID,
            ContactsContract.CommonDataKinds.Email.ADDRESS
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            emailProjection,
            null,
            null,
            null
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
            val addrIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
            while (cursor.moveToNext()) {
                val id = if (idIndex >= 0) cursor.getLong(idIndex) else continue
                val email = if (addrIndex >= 0) cursor.getString(addrIndex).orEmpty().trim() else ""
                val current = byId[id] ?: continue
                if (email.contains('@') && email !in current.third) current.third += email
            }
        }

        entries = byId.map { (id, triple) ->
            Entry(id, triple.first, triple.second.toList(), triple.third.toList())
        }
        lastSyncAtMillis = System.currentTimeMillis()
        return entries.size
    }

    fun cachedCount(): Int = entries.size

    fun ensureLoaded(context: Context) {
        if (entries.isEmpty() && hasPermission(context)) {
            runCatching { sync(context) }
        }
    }

    fun findPhoneForRecipient(context: Context, query: String): ContactLookupResult {
        val clean = query.trim()
        if (clean.isBlank()) return ContactLookupResult.NotFound
        // If user already supplied a phone number, use it directly.
        val digits = clean.filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } >= 7 && clean.none { it.isLetter() }) {
            return ContactLookupResult.UniquePhone(clean, digits)
        }
        ensureLoaded(context)
        val matched = matchEntries(clean).filter { it.phoneNumbers.isNotEmpty() }
        return when {
            matched.isEmpty() -> ContactLookupResult.NotFound
            matched.size == 1 -> ContactLookupResult.UniquePhone(matched[0].displayName, matched[0].phoneNumbers.first())
            else -> {
                val exact = matched.filter { it.displayName.equals(clean, ignoreCase = true) }
                if (exact.size == 1) {
                    ContactLookupResult.UniquePhone(exact[0].displayName, exact[0].phoneNumbers.first())
                } else {
                    ContactLookupResult.Ambiguous(matched.map { it.displayName }.distinct().take(5))
                }
            }
        }
    }

    fun findEmailForRecipient(context: Context, query: String): ContactLookupResult {
        val clean = query.trim()
        if (clean.isBlank()) return ContactLookupResult.NotFound
        val inlineEmail = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}").find(clean)?.value
        if (!inlineEmail.isNullOrBlank()) {
            return ContactLookupResult.UniqueEmail(inlineEmail, inlineEmail)
        }
        ensureLoaded(context)
        val matched = matchEntries(clean).filter { it.emails.isNotEmpty() }
        return when {
            matched.isEmpty() -> ContactLookupResult.NotFound
            matched.size == 1 -> ContactLookupResult.UniqueEmail(matched[0].displayName, matched[0].emails.first())
            else -> {
                val exact = matched.filter { it.displayName.equals(clean, ignoreCase = true) }
                if (exact.size == 1) {
                    ContactLookupResult.UniqueEmail(exact[0].displayName, exact[0].emails.first())
                } else {
                    ContactLookupResult.Ambiguous(matched.map { it.displayName }.distinct().take(5))
                }
            }
        }
    }

    private fun matchEntries(query: String): List<Entry> {
        val qLower = query.lowercase(Locale.ROOT)
        val exact = entries.filter { it.displayName.equals(qLower, ignoreCase = true) }
        if (exact.isNotEmpty()) return exact
        val prefix = entries.filter { it.displayName.lowercase(Locale.ROOT).startsWith(qLower) }
        if (prefix.isNotEmpty()) return prefix
        val qTokens = Regex("[\\p{L}\\p{N}]{2,}").findAll(qLower).map { it.value }.toList()
        return entries.filter { entry ->
            val lowerName = entry.displayName.lowercase(Locale.ROOT)
            lowerName.contains(qLower) || (qTokens.isNotEmpty() && qTokens.all { lowerName.contains(it) })
        }
    }

    /**
     * Returns only matching display names and capability flags (never raw numbers/emails)
     * as supplemental context for Gemini planning.
     */
    fun contextForRequest(context: Context, request: String): String {
        if (!hasPermission(context)) return ""
        ensureLoaded(context)
        val lower = request.lowercase(Locale.ROOT)
        val contactIntent = listOf(
            "whatsapp", "contact", "call", "phone", "dial", "message", "msg", "text",
            "email", "mail", "gmail", "sms", "মেসেজ", "ফোন", "কল", "হোয়াটসঅ্যাপ", "ইমেইল"
        ).any { lower.contains(it) }
        if (!contactIntent) return ""

        val ignored = setOf(
            "whatsapp", "contact", "call", "phone", "dial", "message", "massage", "msg", "text",
            "email", "mail", "gmail", "sms", "send", "sent", "open", "search", "chat", "please",
            "amar", "ke", "kore", "pathao", "dao", "hi", "hello", "saying", "about", "momo"
        )
        val requestTokens = Regex("[\\p{L}\\p{N}]{2,}")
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
            if (nameTokens.any { it in requestTokens } || requestTokens.any { entry.displayName.lowercase(Locale.ROOT).contains(it) }) {
                val flags = buildList {
                    if (entry.phoneNumbers.isNotEmpty()) add("phone")
                    if (entry.emails.isNotEmpty()) add("email")
                }.joinToString("/")
                if (flags.isNotEmpty()) "${entry.displayName} ($flags)" else entry.displayName
            } else null
        }.distinct().take(6)
        if (matches.isEmpty()) return ""
        return "On-device contact candidates: ${matches.joinToString(", ")}. Use the exact name in send_whatsapp/send_email/make_call/send_sms; MOMO resolves numbers/emails locally."
    }

    @Synchronized
    fun clearMemory() {
        entries = emptyList()
        lastSyncAtMillis = 0L
    }
}
