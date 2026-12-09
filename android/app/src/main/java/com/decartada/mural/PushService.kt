package com.decartada.mural

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.flow.MutableSharedFlow

/** Avisa o app aberto que chegou mudança nova. */
object PushEvents {
    val flow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

/** Avisa a aba Oportunidades para refazer o GET no Gist. */
object FreelasEvents {
    val flow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

class PushService : FirebaseMessagingService() {

    // Com o app fechado o próprio Android mostra o aviso; aqui é o caso do app aberto.
    override fun onMessageReceived(message: RemoteMessage) {
        if (isFreelas(message)) {
            FreelasEvents.flow.tryEmit(Unit)
            notify(
                channel = FREELAS_CHANNEL,
                id = FREELAS_NOTIFICATION_ID,
                title = message.notification?.title ?: message.data["title"] ?: "Nova oportunidade",
                body = message.notification?.body ?: message.data["body"]
                    ?: "Abra a aba Oportunidades para ver os freelas.",
            )
            return
        }

        PushEvents.flow.tryEmit(Unit)
        val note = message.notification ?: return
        notify(
            channel = CHANNEL,
            id = message.data["sha"].hashCode(),
            title = note.title ?: "Nova mudança",
            body = note.body.orEmpty(),
        )
    }

    override fun onNewToken(token: String) {
        subscribe()
    }

    private fun isFreelas(message: RemoteMessage): Boolean =
        message.from?.contains("/topics/${FreelasConfig.TOPIC}") == true ||
            message.data["topic"] == FreelasConfig.TOPIC

    private fun notify(channel: String, id: Int, title: String, body: String) {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_clock)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(id, notification)
    }

    companion object {
        private const val CHANNEL = "commits"
        private const val FREELAS_CHANNEL = "oportunidades"
        private const val FREELAS_NOTIFICATION_ID = 2
        private const val TAG = "PushService"

        fun setUp(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Novas mudanças", NotificationManager.IMPORTANCE_HIGH),
            )
            manager.createNotificationChannel(
                NotificationChannel(FREELAS_CHANNEL, "Oportunidades", NotificationManager.IMPORTANCE_DEFAULT),
            )
            // Sem google-services.json o Firebase não inicia, e o app segue sem avisos.
            if (FirebaseApp.getApps(context).isEmpty()) {
                Log.w(TAG, "Firebase não inicializado; a aba Oportunidades segue só com o Gist")
                return
            }
            subscribe()
        }

        private fun subscribe() {
            runCatching {
                FirebaseMessaging.getInstance().subscribeToTopic("commits")
                FirebaseMessaging.getInstance().subscribeToTopic(FreelasConfig.TOPIC)
            }.onFailure { Log.w(TAG, "Não deu para assinar os tópicos: ${it.message}") }
        }
    }
}
