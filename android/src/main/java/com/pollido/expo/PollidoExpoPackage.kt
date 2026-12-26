package com.pollido.expo

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.facebook.react.ReactActivity
import com.facebook.react.bridge.ReactMarker
import com.facebook.react.bridge.ReactMarkerConstants
import com.pollido.sdk.Pollido
import com.pollido.sdk.deferPushLinks
import expo.modules.core.interfaces.ApplicationLifecycleListener
import expo.modules.core.interfaces.Package
import expo.modules.core.interfaces.ReactActivityLifecycleListener

/**
 * Uygulama açılışında SDK'yı başlatır ve bildirime dokunmayı SDK'ya iletir.
 * Anahtar, config eklentisinin AndroidManifest'e yazdığı alandan okunur.
 */
class PollidoExpoPackage : Package {
  override fun createApplicationLifecycleListeners(context: Context): List<ApplicationLifecycleListener> =
    listOf(object : ApplicationLifecycleListener {
      override fun onCreate(application: Application) = start(application)
    })

  override fun createReactActivityLifecycleListeners(activityContext: Context): List<ReactActivityLifecycleListener> =
    listOf(object : ReactActivityLifecycleListener {
      override fun onNewIntent(intent: Intent?): Boolean {
        Pollido.handleIntent(intent)
        return false // linki React Native de görsün
      }
    })

  private fun start(app: Application) {
    val meta = app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA).metaData
    val key = meta?.getString("com.pollido.sdk_key")
    if (key.isNullOrEmpty()) {
      android.util.Log.w("Pollido", "SDK anahtarı bulunamadı. app.json içindeki pollido-expo eklentisine sdkKey ekleyip uygulamayı yeniden derleyin.")
      return
    }
    Pollido.debugLogging = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    FirstRender.observe(app)
    deferPushLinks(FirstRender::run)
    Pollido.start(app, key, meta.getString("com.pollido.api_base") ?: Pollido.DEFAULT_API_BASE, meta.getString("com.pollido.url_scheme"))
  }
}

/**
 * Uygulama bildirimle açılınca link, JavaScript linkleri dinlemeye başlamadan açılırsa kaybolur. Bu yüzden
 * React Native ekranı çizene kadar bekletilir. Android'de geri tuşu ekranı kapatır ama uygulama bellekte
 * kalabilir, bu nedenle her yeni ekranda baştan beklenir. Yalnızca ana thread'de kullanılır.
 */
private object FirstRender : Application.ActivityLifecycleCallbacks {
  private const val TIMEOUT_MS = 8_000L
  private val main = Handler(Looper.getMainLooper())
  private val pending = mutableListOf<() -> Unit>()
  private val finish = Runnable {
    ready = true
    val work = pending.toList()
    pending.clear()
    work.forEach { it() }
  }
  private var ready = false

  /** SDK'dan önce çağrılmalı: Android bu olayları kayıt sırasıyla iletir */
  fun observe(app: Application) {
    app.registerActivityLifecycleCallbacks(this)
    ReactMarker.addListener { name, _, _ ->
      // Ekran çizildikten hemen sonra çalışan useEffect'ler dinleyicileri kurabilsin
      if (name == ReactMarkerConstants.CONTENT_APPEARED) schedule(500)
    }
  }

  fun run(work: () -> Unit) {
    if (ready) work() else pending += work
  }

  private fun schedule(delay: Long) {
    main.removeCallbacks(finish)
    main.postDelayed(finish, delay)
  }

  override fun onActivityCreated(activity: Activity, state: Bundle?) {
    if (activity !is ReactActivity) return
    ready = false
    schedule(TIMEOUT_MS)
  }

  override fun onActivityStarted(activity: Activity) = Unit
  override fun onActivityResumed(activity: Activity) = Unit
  override fun onActivityPaused(activity: Activity) = Unit
  override fun onActivityStopped(activity: Activity) = Unit
  override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
  override fun onActivityDestroyed(activity: Activity) = Unit
}
