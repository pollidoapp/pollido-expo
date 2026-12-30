package com.pollido.sdk

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import java.lang.ref.WeakReference

/** Ekrandaki activity'yi bilir (popup için) ve uygulama bildirimle açıldıysa yakalar. */
internal object ActivityTracker : Application.ActivityLifecycleCallbacks {
    private var resumed: WeakReference<Activity>? = null
    val current: Activity? get() = resumed?.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    fun install(app: Application, activity: Activity?) {
        app.registerActivityLifecycleCallbacks(this)
        // SDK bir activity içinden başlatıldıysa onun açılışı kaçmış olur
        if (activity != null) {
            resumed = WeakReference(activity)
            Pollido.handleIntent(activity.intent)
        }
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) {
        if (state == null) Pollido.handleIntent(activity.intent)
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity !is PushPermissionActivity) resumed = WeakReference(activity)
    }

    override fun onActivityDestroyed(activity: Activity) {
        PopupPresenter.activityDestroyed(activity)
        if (resumed?.get() === activity) resumed = null
    }

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
}

internal object Links {
    /** Link uygulamanın kendisine aitse (myapp://...) başka uygulama araya girmesin diye önce kendisi denenir. */
    fun open(app: Context, url: String) {
        val context = ActivityTracker.current ?: app
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val own = Intent(intent).setPackage(app.packageName)
        try {
            context.startActivity(if (own.resolveActivity(app.packageManager) != null) own else intent)
        } catch (e: ActivityNotFoundException) {
            Log.warn("Link açılamadı (uygulama yüklü değil olabilir): $url")
        } catch (e: SecurityException) {
            Log.warn("Link açılamadı: $url")
        }
    }
}

/** Test cihazı sonucu: ekranda kısa bir uyarı */
internal fun showNotice(notice: TestDeviceNotice) {
    val activity = ActivityTracker.current ?: return Log.debug(notice.title)
    AlertDialog.Builder(activity)
        .setTitle(notice.title)
        .setMessage(notice.message)
        .setPositiveButton(notice.button, null)
        .show()
}
