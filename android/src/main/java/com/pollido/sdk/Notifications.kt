package com.pollido.sdk

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.RemoteMessage
import java.net.HttpURLConnection
import java.net.URL

/**
 * Uygulama açıkken gelen bildirimi gösterir. Uygulama arkadayken veya kapalıyken bildirimi
 * Android kendisi gösterir; dokununca `data` alanları ana ekranın intent'ine eklenir.
 */
internal object Notifications {
    const val PUSH_ID = "pollido_push_id"
    const val LINK = "pollido_link"
    const val MESSAGE_ID = "google.message_id"

    /** Sunucu da aynı adı kullanır (utils/push/fcm.js) */
    const val CHANNEL = "pollido"
    private const val META_ICON = "com.google.firebase.messaging.default_notification_icon"
    private const val META_COLOR = "com.google.firebase.messaging.default_notification_color"
    private const val IMAGE_TIMEOUT_MS = 8_000
    private const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
    private const val MAX_IMAGE_SIDE = 1440

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL, context.getString(R.string.pollido_channel_name), NotificationManager.IMPORTANCE_HIGH,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Pollido bildirimi değilse false. Arka plan thread'inden çağrılır (görsel indirir). */
    fun show(context: Context, message: RemoteMessage): Boolean {
        val pushId = message.data[PUSH_ID] ?: return false
        val content = message.notification ?: return true
        createChannel(context)

        val tap = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return true
        tap.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        message.data.forEach { (key, value) -> tap.putExtra(key, value) }
        val messageKey = message.messageId ?: pushId
        tap.putExtra(MESSAGE_ID, messageKey)

        val meta = metaData(context)
        val icon = meta?.getInt(META_ICON)?.takeIf { it != 0 } ?: context.applicationInfo.icon
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(if (icon != 0) icon else android.R.drawable.ic_popup_reminder)
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, messageKey.hashCode(), tap,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        meta?.getInt(META_COLOR)?.takeIf { it != 0 }?.let { builder.setColor(context.getColor(it)) }
        content.imageUrl?.let { download(it.toString()) }?.let { image ->
            builder.setLargeIcon(image).setStyle(
                NotificationCompat.BigPictureStyle().bigPicture(image).bigLargeIcon(null as Bitmap?)
                    .setSummaryText(content.body),
            )
        }
        try {
            NotificationManagerCompat.from(context).notify(messageKey, 0, builder.build())
        } catch (e: SecurityException) { // izin bu sırada kaldırıldı
            Log.warn("Bildirim gösterilemedi: izin yok")
        }
        return true
    }

    private fun metaData(context: Context): Bundle? = try {
        context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA).metaData
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    /** Görsel alınamazsa bildirim görselsiz gösterilir */
    private fun download(url: String): Bitmap? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        return try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = IMAGE_TIMEOUT_MS
            connection.readTimeout = IMAGE_TIMEOUT_MS
            try {
                if (connection.responseCode != 200 || connection.contentLength > MAX_IMAGE_BYTES) return null
                val bytes = connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (out.size() + n > MAX_IMAGE_BYTES) return null
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                }
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
                var sample = 1
                while (maxOf(size.outWidth, size.outHeight) / sample > MAX_IMAGE_SIDE) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            Log.warn("Bildirim görseli indirilemedi: ${e.message}")
            null
        }
    }
}
