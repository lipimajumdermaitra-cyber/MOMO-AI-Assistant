package com.momo.assistant.notifications

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils

/**
 * Opt-in notification reader & quick-reply bridge for MOMO.
 * Stores only recent non-ongoing notification summaries in RAM while enabled.
 */
class MomoNotificationListenerService : NotificationListenerService() {

    data class Item(
        val key: String,
        val packageName: String,
        val appLabel: String,
        val title: String,
        val text: String,
        val postTime: Long,
        val canReply: Boolean
    )

    companion object {
        @Volatile var instance: MomoNotificationListenerService? = null
            private set

        private val recentItems = mutableListOf<Item>()

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val expected = ComponentName(context, MomoNotificationListenerService::class.java).flattenToString()
            val splitter = TextUtils.SimpleStringSplitter(':').apply { setString(enabled) }
            while (splitter.hasNext()) {
                if (splitter.next().equals(expected, ignoreCase = true)) return true
            }
            return false
        }

        fun openSettings(context: Context): Boolean = runCatching {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)

        @Synchronized
        fun listRecent(limit: Int = 12): List<Item> {
            val active = instance?.let { svc ->
                runCatching {
                    svc.activeNotifications.orEmpty()
                        .filter { !it.isOngoing && it.packageName != svc.packageName }
                        .sortedByDescending { it.postTime }
                        .take(limit)
                        .mapNotNull { svc.toItem(it) }
                }.getOrNull()
            }
            return active ?: recentItems.take(limit)
        }

        @Synchronized
        fun clearMemory() {
            recentItems.clear()
        }

        fun replyToLatest(query: String, replyText: String): Pair<Boolean, String> {
            val svc = instance ?: return false to "Notification Access enable kora nei."
            val sbnList = runCatching { svc.activeNotifications.orEmpty() }.getOrDefault(emptyArray())
            val qLower = query.trim().lowercase()
            val target = sbnList
                .filter { !it.isOngoing && it.packageName != svc.packageName }
                .sortedByDescending { it.postTime }
                .firstOrNull { sbn ->
                    val item = svc.toItem(sbn) ?: return@firstOrNull false
                    item.canReply && (qLower.isBlank() ||
                        item.title.lowercase().contains(qLower) ||
                        item.appLabel.lowercase().contains(qLower) ||
                        item.packageName.lowercase().contains(qLower))
                } ?: return false to "Reply korar moto matching notification paoa jayni ('$query')."

            val action = target.notification.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() }
                ?: return false to "Ei notification-e inline reply support nei."
            val remoteInput = action.remoteInputs.firstOrNull()
                ?: return false to "RemoteInput paoa jayni."

            return runCatching {
                val intent = Intent()
                val bundle = Bundle().apply { putCharSequence(remoteInput.resultKey, replyText) }
                RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, bundle)
                action.actionIntent.send(svc, 0, intent)
                val title = target.notification.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                true to "Notification reply sent to ${title.ifBlank { target.packageName }}."
            }.getOrElse {
                false to "Notification reply send hoyni: ${it.message.orEmpty()}"
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val item = sbn?.takeIf { !it.isOngoing && it.packageName != packageName }?.let(::toItem) ?: return
        synchronized(Companion) {
            recentItems.removeAll { it.key == item.key }
            recentItems.add(0, item)
            while (recentItems.size > 25) recentItems.removeAt(recentItems.lastIndex)
        }
        val matched = NotificationRuleEngine.findMatchingRule(
            NotificationRuleEngine.listRules(applicationContext),
            item.appLabel,
            item.packageName,
            item.title,
            item.text
        )
        if (matched != null) {
            NotificationRuleEngine.recordMatch(applicationContext, matched, item.title)
            if (matched.mode == NotificationRuleEngine.RuleMode.AUTO && item.canReply) {
                replyToLatest(item.title, matched.replyTemplate)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        synchronized(Companion) {
            recentItems.removeAll { it.key == key }
        }
    }

    private fun toItem(sbn: StatusBarNotification): Item? {
        val extras = sbn.notification.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return null
        val appLabel = runCatching {
            val appInfo = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault(sbn.packageName)
        val canReply = sbn.notification.actions?.any { !it.remoteInputs.isNullOrEmpty() } == true
        return Item(
            key = sbn.key,
            packageName = sbn.packageName,
            appLabel = appLabel,
            title = title,
            text = text,
            postTime = sbn.postTime,
            canReply = canReply
        )
    }
}
