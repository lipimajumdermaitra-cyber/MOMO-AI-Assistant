package com.momo.assistant.automation

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.momo.assistant.contacts.ContactDirectory
import java.io.File
import java.util.Locale

/**
 * Central Android device control, permission capability matrix, media/hardware actions,
 * local file finder, and dynamic app-automation catalog for MOMO.
 */
object DeviceControl {

    data class CapabilityStatus(
        val overlayGranted: Boolean,
        val accessibilityEnabled: Boolean,
        val microphoneGranted: Boolean,
        val contactsGranted: Boolean,
        val phoneGranted: Boolean,
        val storageGranted: Boolean,
        val notificationsGranted: Boolean
    ) {
        val grantedCount: Int
            get() = listOf(
                overlayGranted, accessibilityEnabled, microphoneGranted,
                contactsGranted, phoneGranted, storageGranted, notificationsGranted
            ).count { it }

        val totalCount: Int get() = 7

        fun summaryForPlanner(): String = buildString {
            append("DEVICE CAPABILITIES: ")
            append("accessibility=").append(accessibilityEnabled)
            append(", contacts=").append(contactsGranted)
            append(", phone_call=").append(phoneGranted)
            append(", files_storage=").append(storageGranted)
            append(", mic=").append(microphoneGranted)
        }
    }

    fun getCapabilities(context: Context): CapabilityStatus {
        val overlay = Settings.canDrawOverlays(context)
        val accessibility = AutomationAccessibilityService.isEnabled(context)
        val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val contacts = ContactDirectory.hasPermission(context)
        val phone = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val storage = hasStorageAccess(context)
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        return CapabilityStatus(overlay, accessibility, mic, contacts, phone, storage, notifications)
    }

    fun hasStorageAccess(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            return true
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun runtimePermissionsToRequest(): Array<String> = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.READ_CONTACTS)
        add(Manifest.permission.CALL_PHONE)
        add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
            add(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }.toTypedArray()

    fun openAllFilesSettings(context: Context): Boolean {
        return runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            }.getOrDefault(false)
        }
    }

    val settingsActions: Map<String, String> = mapOf(
        "settings" to Settings.ACTION_SETTINGS,
        "wifi" to Settings.ACTION_WIFI_SETTINGS,
        "wi-fi" to Settings.ACTION_WIFI_SETTINGS,
        "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
        "mobile_data" to Settings.ACTION_DATA_ROAMING_SETTINGS,
        "network" to Settings.ACTION_WIRELESS_SETTINGS,
        "airplane" to Settings.ACTION_AIRPLANE_MODE_SETTINGS,
        "hotspot" to Settings.ACTION_WIRELESS_SETTINGS,
        "display" to Settings.ACTION_DISPLAY_SETTINGS,
        "brightness" to Settings.ACTION_DISPLAY_SETTINGS,
        "sound" to Settings.ACTION_SOUND_SETTINGS,
        "volume" to Settings.ACTION_SOUND_SETTINGS,
        "battery" to Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
        "power" to Settings.ACTION_BATTERY_SAVER_SETTINGS,
        "location" to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
        "gps" to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
        "security" to Settings.ACTION_SECURITY_SETTINGS,
        "privacy" to Settings.ACTION_PRIVACY_SETTINGS,
        "apps" to Settings.ACTION_APPLICATION_SETTINGS,
        "storage" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
        "date" to Settings.ACTION_DATE_SETTINGS,
        "time" to Settings.ACTION_DATE_SETTINGS,
        "language" to Settings.ACTION_LOCALE_SETTINGS,
        "keyboard" to Settings.ACTION_INPUT_METHOD_SETTINGS,
        "accessibility" to Settings.ACTION_ACCESSIBILITY_SETTINGS,
        "notifications" to Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,
        "nfc" to Settings.ACTION_NFC_SETTINGS,
        "cast" to Settings.ACTION_CAST_SETTINGS,
        "vpn" to Settings.ACTION_VPN_SETTINGS,
        "accounts" to Settings.ACTION_SYNC_SETTINGS,
        "search_settings" to Settings.ACTION_SEARCH_SETTINGS,
        "home_settings" to Settings.ACTION_HOME_SETTINGS,
        "developer" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
        "night_display" to Settings.ACTION_NIGHT_DISPLAY_SETTINGS,
        "overlay" to Settings.ACTION_MANAGE_OVERLAY_PERMISSION
    )

    val knownAppPackages: Map<String, String> = mapOf(
        "instagram" to "com.instagram.android",
        "insta" to "com.instagram.android",
        "whatsapp" to "com.whatsapp",
        "whatsapp business" to "com.whatsapp.w4b",
        "youtube" to "com.google.android.youtube",
        "yt" to "com.google.android.youtube",
        "youtube music" to "com.google.android.apps.youtube.music",
        "spotify" to "com.spotify.music",
        "chrome" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "google maps" to "com.google.android.apps.maps",
        "maps" to "com.google.android.apps.maps",
        "gmail" to "com.google.android.gm",
        "mail" to "com.google.android.gm",
        "telegram" to "org.telegram.messenger",
        "facebook" to "com.facebook.katana",
        "fb" to "com.facebook.katana",
        "messenger" to "com.facebook.orca",
        "x" to "com.twitter.android",
        "twitter" to "com.twitter.android",
        "linkedin" to "com.linkedin.android",
        "snapchat" to "com.snapchat.android",
        "reddit" to "com.reddit.frontpage",
        "netflix" to "com.netflix.mediaclient",
        "prime video" to "com.amazon.avod.thirdpartyclient",
        "hotstar" to "in.startv.hotstar",
        "jiocinema" to "com.jio.media.ondemand",
        "play store" to "com.android.vending",
        "photos" to "com.google.android.apps.photos",
        "gallery" to "com.miui.gallery",
        "camera" to "com.android.camera",
        "calculator" to "com.google.android.calculator",
        "clock" to "com.google.android.deskclock",
        "calendar" to "com.google.android.calendar",
        "contacts" to "com.google.android.contacts",
        "phone" to "com.google.android.dialer",
        "dialer" to "com.google.android.dialer",
        "messages" to "com.google.android.apps.messaging",
        "truecaller" to "com.truecaller",
        "amazon" to "in.amazon.mShop.android.shopping",
        "flipkart" to "com.flipkart.android",
        "zomato" to "com.application.zomato",
        "swiggy" to "in.swiggy.android",
        "uber" to "com.ubercab",
        "ola" to "com.olacabs.customer",
        "paytm" to "net.one97.paytm",
        "phonepe" to "com.phonepe.app",
        "google pay" to "com.google.android.apps.nbu.paisa.user",
        "gpay" to "com.google.android.apps.nbu.paisa.user",
        "chatgpt" to "com.openai.chatgpt",
        "gemini" to "com.google.android.apps.bard",
        "files" to "com.google.android.apps.nbu.files",
        "notes" to "com.google.android.keep"
    )

    private const val ACTIONS_PER_APP = 14 // open, wait, read, tap, type, scroll, search, share, back, info, etc.

    /**
     * Computes the real available automation footprint on this device:
     * (installed launcher apps * 14 UI/launch automations) + system settings + media/hardware + comms + file tools.
     */
    fun estimatedAutomationCount(context: Context): Int {
        val installedCount = runCatching { listInstalledApps(context).size }.getOrDefault(45)
        val systemPrimitives = settingsActions.size + 48
        return installedCount * ACTIONS_PER_APP + systemPrimitives
    }

    fun listInstalledApps(context: Context): List<Pair<String, String>> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
        }
        return matches.map { info ->
            info.loadLabel(pm).toString().trim() to info.activityInfo.packageName
        }.distinctBy { it.second }
    }

    fun installedAppsHintForRequest(context: Context, request: String): String {
        val apps = runCatching { listInstalledApps(context) }.getOrDefault(emptyList())
        if (apps.isEmpty()) return ""
        val lower = request.lowercase(Locale.ROOT)
        val tokens = Regex("[a-z0-9]{3,}").findAll(lower).map { it.value }.toSet()
        val matching = apps.filter { (label, pkg) ->
            val l = label.lowercase(Locale.ROOT)
            tokens.any { t -> l.contains(t) || pkg.contains(t) }
        }.take(8)
        if (matching.isEmpty()) return ""
        return "INSTALLED APPS MATCHING REQUEST: " + matching.joinToString(", ") { "${it.first} (${it.second})" }
    }

    fun openDeviceSetting(context: Context, settingKey: String): Pair<Boolean, String> {
        val norm = settingKey.trim().lowercase(Locale.ROOT).replace(' ', '_')
        val action = settingsActions[norm]
            ?: settingsActions.entries.firstOrNull { norm.contains(it.key) || it.key.contains(norm) }?.value
            ?: Settings.ACTION_SETTINGS
        return runCatching {
            val intent = Intent(action).apply {
                if (action == Settings.ACTION_MANAGE_OVERLAY_PERMISSION) {
                    data = Uri.parse("package:${context.packageName}")
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to "Opened device setting: $norm"
        }.getOrElse {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true to "Opened Android Settings"
            }.getOrElse { false to "Could not open setting '$settingKey': ${it.message.orEmpty()}" }
        }
    }

    fun controlMedia(context: Context, command: String): Pair<Boolean, String> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return when (command.trim().lowercase(Locale.ROOT)) {
            "volume_up", "up" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                true to "Media volume increased"
            }
            "volume_down", "down" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                true to "Media volume decreased"
            }
            "mute" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                true to "Media muted"
            }
            "unmute" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                true to "Media unmuted"
            }
            "ring_mute", "silent" -> {
                am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                true to "Ringtone muted"
            }
            "play_pause", "play", "pause" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Toggled media play/pause")
            "next", "skip" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_NEXT, "Skipped to next track")
            "previous", "prev" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Switched to previous track")
            "stop" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_STOP, "Stopped media playback")
            else -> false to "Unsupported media control: $command"
        }
    }

    private fun dispatchMediaKey(am: AudioManager, keyCode: Int, successMsg: String): Pair<Boolean, String> {
        return runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            true to successMsg
        }.getOrElse { false to "Media key failed: ${it.message.orEmpty()}" }
    }

    fun toggleFlashlight(context: Context, enable: Boolean?): Pair<Boolean, String> {
        return runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false to "No flashlight hardware found on this phone."
            val targetState = enable ?: true
            cm.setTorchMode(cameraId, targetState)
            true to if (targetState) "Flashlight turned ON" else "Flashlight turned OFF"
        }.getOrElse {
            false to "Flashlight control unavailable: ${it.message.orEmpty()}"
        }
    }

    fun setAlarm(context: Context, timeSpec: String, label: String): Pair<Boolean, String> {
        val parts = Regex("(\\d{1,2}):(\\d{2})").find(timeSpec)
        val hour = parts?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val minute = parts?.groupValues?.get(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        return runCatching {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Momo Alarm" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to String.format(Locale.US, "Alarm requested for %02d:%02d", hour, minute)
        }.getOrElse { false to "Could not open Alarm clock: ${it.message.orEmpty()}" }
    }

    fun setTimer(context: Context, secondsRaw: String, label: String): Pair<Boolean, String> {
        val secs = Regex("\\d+").find(secondsRaw)?.value?.toIntOrNull()?.coerceIn(1, 86400) ?: 60
        return runCatching {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, secs)
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Momo Timer" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to "Timer requested for $secs seconds"
        }.getOrElse { false to "Could not open Timer: ${it.message.orEmpty()}" }
    }

    fun createCalendarEvent(context: Context, title: String, description: String): Pair<Boolean, String> {
        return runCatching {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title.ifBlank { "Momo Event" })
                putExtra(CalendarContract.Events.DESCRIPTION, description)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to "Calendar event compose opened: $title"
        }.getOrElse { false to "Could not open Calendar: ${it.message.orEmpty()}" }
    }

    fun findAndOpenFile(context: Context, query: String): Pair<Boolean, String> {
        if (!hasStorageAccess(context)) {
            return false to "Files/Storage permission deoa nei. App settings theke Files permission allow koro."
        }
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        if (cleanQuery.isBlank()) return false to "Kon file khujte hobe tar naam bolo."

        // 1) Try MediaStore first (works cleanly across Android 10–16 without raw path issues)
        val uriAndName = searchMediaStore(context, cleanQuery)
        if (uriAndName != null) {
            val (contentUri, displayName, mimeType) = uriAndName
            return runCatching {
                val view = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(contentUri, mimeType ?: "*/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(view)
                true to "Found & opened file: $displayName"
            }.getOrElse {
                false to "File paoa geche ($displayName) kintu open korte parini: ${it.message.orEmpty()}"
            }
        }

        // 2) Fallback: scan Download & Documents folders when All Files Access or legacy storage is granted
        val dirs = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        )
        val matchedFile = dirs.asSequence()
            .filter { it != null && it.exists() && it.canRead() }
            .flatMap { dir -> dir.walkTopDown().maxDepth(3).filter { it.isFile } }
            .firstOrNull { it.name.lowercase(Locale.ROOT).contains(cleanQuery) }

        if (matchedFile != null) {
            return runCatching {
                val fileUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", matchedFile)
                val mime = guessMime(matchedFile)
                val view = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(fileUri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(view)
                true to "Found & opened file: ${matchedFile.name}"
            }.getOrElse {
                false to "File paoa geche (${matchedFile.name}) kintu open korte parini: ${it.message.orEmpty()}"
            }
        }

        return false to "Phone storage-e '$query' naamer kono file paoa jayni."
    }

    private fun searchMediaStore(context: Context, queryLower: String): Triple<Uri, String, String?>? {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE
        )
        val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("%$queryLower%")
        return runCatching {
            context.contentResolver.query(collection, projection, selection, selectionArgs, "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC")?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    val name = c.getString(1) ?: "file"
                    val mime = c.getString(2)
                    Triple(ContentUris.withAppendedId(collection, id), name, mime)
                } else null
            }
        }.getOrNull()
    }

    private fun guessMime(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        return when (ext) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg", "webp" -> "image/jpeg"
            "mp4", "mkv" -> "video/*"
            "mp3", "wav", "m4a", "ogg" -> "audio/*"
            "txt", "md", "log", "json" -> "text/plain"
            "apk" -> "application/vnd.android.package-archive"
            else -> "*/*"
        }
    }
}
