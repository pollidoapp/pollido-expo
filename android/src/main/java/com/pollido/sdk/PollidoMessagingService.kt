package com.pollido.sdk

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Firebase mesajlarını alır. Android tek bir mesaj servisine izin verir. Pollido'ya ait olmayan mesajlar
 * ve cihaz anahtarı, uygulamadaki diğer servise (ör. expo-notifications) olduğu gibi iletilir.
 */
class PollidoMessagingService : FirebaseMessagingService() {
    private val next: FirebaseMessagingService? by lazy { findNext() }

    override fun onNewToken(token: String) {
        Pollido.setPushToken(token)
        next?.onNewToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (!Pollido.handleMessage(this, message)) next?.onMessageReceived(message)
    }

    override fun onDeletedMessages() {
        next?.onDeletedMessages()
    }

    private fun findNext(): FirebaseMessagingService? = try {
        packageManager
            .queryIntentServices(Intent("com.google.firebase.MESSAGING_EVENT").setPackage(packageName), 0)
            .map { it.serviceInfo.name }
            .firstOrNull { it != javaClass.name && it != FirebaseMessagingService::class.java.name }
            ?.let { name ->
                val service = Class.forName(name).getDeclaredConstructor().newInstance() as FirebaseMessagingService
                // Android'in servisi başlatırken yaptığı bağlama
                ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
                    .apply { isAccessible = true }
                    .invoke(service, applicationContext)
                service
            }
    } catch (e: Exception) {
        Log.warn("Diğer bildirim servisi başlatılamadı: ${e.message}")
        null
    }
}
