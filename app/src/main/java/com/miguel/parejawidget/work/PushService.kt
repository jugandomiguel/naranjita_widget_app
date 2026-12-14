package com.miguel.parejawidget.work

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** Avisos del servidor: solo dicen «hay algo nuevo»; la recogida es la de siempre. */
class PushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        Scheduler.pushSync(this)
    }

    /** La dirección cambió: la recogida la registra. */
    override fun onNewToken(token: String) {
        Scheduler.syncNow(this)
    }
}
