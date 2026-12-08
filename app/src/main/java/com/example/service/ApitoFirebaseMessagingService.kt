package com.example.service

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.example.util.NotificationHelper

class ApitoFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "ApitoFCMService"
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Refreshed FCM Token: $token")
        // TODO: Sync FCM token with Supabase backend for targeted geo-matching pushes
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d(TAG, "FCM Message Received from: ${remoteMessage.from}")

        val data = remoteMessage.data
        val matchId = data["match_id"] ?: "match_${System.currentTimeMillis()}"
        val title = data["title"] ?: remoteMessage.notification?.title ?: "⚽ Nova Partida Disponível!"
        val price = data["price"]?.toDoubleOrNull() ?: 120.0
        val location = data["location"] ?: remoteMessage.notification?.body ?: "Próximo à sua região"

        NotificationHelper.showNewMatchNotification(
            context = applicationContext,
            matchId = matchId,
            matchTitle = title,
            matchPrice = price,
            matchLocation = location
        )
    }
}
