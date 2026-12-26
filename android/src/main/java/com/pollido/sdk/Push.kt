package com.pollido.sdk

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessaging

/** Bildirim izni ve cihazı Firebase'e kaydetme. */
internal object Push {
    private const val PERMISSION = "android.permission.POST_NOTIFICATIONS"

    fun isAllowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Açılışta: izin varsa anahtarı yenile, izin sonradan kapatıldıysa cihazı listeden çıkar */
    fun refresh(app: Application, core: PollidoCore) {
        if (core.isPushOff) return
        if (isAllowed(app)) register(app, core) else core.removePushToken(permanent = false)
    }

    fun register(app: Application, core: PollidoCore) {
        Notifications.createChannel(app)
        val messaging = try {
            FirebaseMessaging.getInstance()
        } catch (e: IllegalStateException) {
            return Log.warn("Firebase ayarı yok, bildirim gelmez. google-services.json dosyasını uygulamaya ekleyin.")
        }
        messaging.token.addOnCompleteListener { task ->
            if (task.isSuccessful) core.setPushToken(task.result)
            else Log.warn("Firebase cihaz anahtarı alınamadı: ${task.exception?.message}")
        }
    }

    fun requestPermission(app: Application, done: (Boolean) -> Unit) {
        val needsAsking = Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED
        if (!needsAsking) return MainExecutor.execute { done(isAllowed(app)) }
        MainExecutor.execute {
            val activity = ActivityTracker.current
            if (activity == null) {
                Log.warn("Bildirim izni istenemedi: açık bir ekran yok")
                done(false)
            } else {
                PushPermissionActivity.waiting += done
                activity.startActivity(Intent(activity, PushPermissionActivity::class.java))
            }
        }
    }
}

/** Görünmez ekran: izin sorusunu gösterir ve sonucu SDK'ya döner. */
class PushPermissionActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state == null && Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        finish()
        overridePendingTransition(0, 0)
        answer(results.firstOrNull() == PackageManager.PERMISSION_GRANTED)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) answer(Push.isAllowed(this)) // soru yanıtlanmadan kapandıysa
    }

    private fun answer(granted: Boolean) {
        val callbacks = waiting.toList()
        waiting.clear()
        callbacks.forEach { it(granted) }
    }

    internal companion object {
        val waiting = mutableListOf<(Boolean) -> Unit>()
    }
}
