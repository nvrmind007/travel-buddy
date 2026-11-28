package com.travelmate.app.cloud

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Push from XPLORE (Firebase Cloud Messaging). Only ever started by the system after the user agreed and a token exists.
 * data["type"]: "inbox" (new item for me), "broadcast", "update". Title and body come from the notification payload (or data title/body).
 * Tapping the notification opens the app with intent extra open="inbox" (CloudSync.EXTRA_OPEN). When the app is in the background and the
 * push carries a notification payload, Android shows it itself and the tap intent carries the data keys (so `type=inbox` is also an "open the inbox" signal).
 */
class XploreMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val sync = CloudSync.get(applicationContext)
        if (!sync.consent) return
        val title = message.notification?.title ?: message.data["title"] ?: "XPLORE"
        val body = message.notification?.body ?: message.data["body"] ?: ""
        // every type (inbox, broadcast, update) lands on the Inbox screen, which shows items, announcements and the update card
        if (title.isNotBlank() || body.isNotBlank()) sync.notifyUser((message.messageId ?: title + body).hashCode(), title, body, "inbox")
        CloudSync.enqueueWhenOnline(applicationContext)
    }

    override fun onNewToken(token: String) {
        CloudSync.get(applicationContext).onNewToken(token)
    }
}
