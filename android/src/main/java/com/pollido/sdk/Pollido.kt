package com.pollido.sdk

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.google.firebase.messaging.RemoteMessage
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Pollido Android SDK'nın giriş noktası.
 *
 * ```kotlin
 * // Application.onCreate içinde bir kez:
 * Pollido.start(this, sdkKey = "pk_live_...")
 *
 * Pollido.identify("musteri-123")          // kullanıcı giriş yapınca
 * Pollido.screen("Sepet")                   // her ekran açıldığında
 * Pollido.track("Add To Cart", mapOf("sku" to "X1", "price" to 249.9))
 * Pollido.purchase(orderId = "12345")       // satış tamamlanınca
 * Pollido.reset()                           // kullanıcı çıkış yapınca
 * ```
 *
 * Tüm çağrılar herhangi bir thread'den yapılabilir.
 */
object Pollido {
    /** SDK sürümü (sunucuya `sdkVersion` olarak gönderilir). */
    const val SDK_VERSION = "1.0.0"

    const val DEFAULT_API_BASE = "https://api.pollido.com"

    @Volatile internal var core: PollidoCore? = null
        private set
    private var app: Application? = null
    private var pendingLinkHandler: PollidoLinkHandler? = null
    internal var pushLinkGate: ((() -> Unit) -> Unit)? = null

    /** Geliştirme sırasında Logcat'e ayrıntılı log yazdırır. Varsayılan: kapalı. */
    @JvmStatic
    var debugLogging: Boolean
        get() = Log.enabled
        set(value) { Log.enabled = value }

    /** Popup ve bildirim linklerini uygulamanın kendisi yönetmek isterse (isteğe bağlı). */
    @JvmStatic
    var linkHandler: PollidoLinkHandler?
        get() = core?.linkHandler ?: pendingLinkHandler
        set(value) {
            pendingLinkHandler = value
            core?.linkHandler = value
        }

    /**
     * SDK'yı başlatır. `Application.onCreate` içinde bir kez çağırın.
     *
     * @param sdkKey Panelden alınan public anahtar (`pk_test_...` veya `pk_live_...`). Secret anahtar (`sk_`) KULLANMAYIN.
     * @param urlScheme Uygulamanızın adres şeması (ör. `myapp`). Paneldeki test cihazı QR kodu bu adresle uygulamanızı açar.
     */
    @JvmStatic
    @JvmOverloads
    @Synchronized
    fun start(context: Context, sdkKey: String, apiBase: String = DEFAULT_API_BASE, urlScheme: String? = null) {
        val application = context.applicationContext as Application
        val first = core == null
        val core = core ?: createCore(application)
        if (!core.start(sdkKey, apiBase, urlScheme)) return
        if (!first) return

        app = application
        core.linkHandler = pendingLinkHandler
        core.pushLinkGate = pushLinkGate
        this.core = core
        ActivityTracker.install(application, context as? Activity)
        Push.refresh(application, core)
    }

    /**
     * Uygulamanın kendi kullanıcı numarasını bağlar. E-posta veya telefon değil, iç kullanıcı
     * numarasını gönderin. Cihazda saklanır, `reset()` ile silinir.
     */
    @JvmStatic
    fun identify(userId: String) = withCore("identify") { it.identify(userId) }

    /** Kullanıcı çıkış yapınca çağırın. Cihazın anonim kimliği korunur. */
    @JvmStatic
    fun reset() = withCore("reset") { it.reset() }

    /** Bir ekranın açıldığını bildirir. iOS ve Android uygulamanızda aynı ekran için AYNI adı kullanın. */
    @JvmStatic
    @JvmOverloads
    fun screen(name: String, properties: Map<String, Any?> = emptyMap()) =
        withCore("screen") { it.screen(name, properties) }

    /** Özel bir olay gönderir. Özellikler düz olmalıdır: metin, sayı, true/false. */
    @JvmStatic
    @JvmOverloads
    fun track(name: String, properties: Map<String, Any?> = emptyMap()) =
        withCore("track") { it.track(name, properties) }

    /** Satışı bildirir. `orderId` gönderilirse aynı sipariş iki kez sayılmaz. */
    @JvmStatic
    @JvmOverloads
    fun purchase(orderId: String? = null, properties: Map<String, Any?> = emptyMap()) =
        withCore("purchase") { it.purchase(orderId, properties) }

    /** Açık popup'ı kapatır. */
    @JvmStatic
    fun closePopup() = withCore("closePopup") { it.closePopup() }

    // Push

    /**
     * Bildirim izni ister (Android 13 ve üstü sorar, öncesinde izin zaten vardır) ve cihazı
     * Pollido'ya kaydeder. Sonuç ana thread'de döner.
     */
    @JvmStatic
    @JvmOverloads
    fun registerForPushNotifications(callback: PermissionCallback? = null) {
        val core = core
        val app = app
        if (core == null || app == null) {
            Log.warn("Önce Pollido.start(...) çağırın: registerForPushNotifications")
            MainExecutor.execute { callback?.onResult(false) }
            return
        }
        core.allowPush()
        Push.requestPermission(app) { granted ->
            if (granted) Push.register(app, core)
            callback?.onResult(granted)
        }
    }

    /**
     * Firebase'in verdiği cihaz anahtarını kaydeder. Yalnızca kendi `FirebaseMessagingService`
     * sınıfınız varsa gerekir: `onNewToken` içinde çağırın.
     */
    @JvmStatic
    fun setPushToken(token: String) = withCore("setPushToken") { core ->
        app?.let { if (Push.isAllowed(it)) core.setPushToken(token) }
    }

    /** Bu cihaza Pollido bildirimi gönderilmesini durdurur. Tekrar açmak için `registerForPushNotifications` çağırın. */
    @JvmStatic
    fun removePushToken() = withCore("removePushToken") { it.removePushToken(permanent = true) }

    /**
     * Yalnızca kendi `FirebaseMessagingService` sınıfınız varsa gerekir: `onMessageReceived` içinde
     * çağırın. Bildirim Pollido'dansa gösterir ve true döner, değilse hiçbir şey yapmaz.
     */
    @JvmStatic
    fun handleMessage(context: Context, message: RemoteMessage): Boolean = Notifications.show(context, message)

    /**
     * Ana activity'nizin `onNewIntent` metodunda çağırın. Bildirime dokunmayı ve test cihazı QR kodunu
     * işler. Pollido'ya ait olmayan intent'lerde hiçbir şey yapmaz ve false döner.
     * (Uygulama kapalıyken açılışı SDK kendisi yakalar.)
     */
    @JvmStatic
    fun handleIntent(intent: Intent?): Boolean {
        val core = core ?: return false
        if (intent == null) return false
        return try {
            if (intent.getBooleanExtra(HANDLED, false)) return false
            val pushId = intent.getStringExtra(Notifications.PUSH_ID)
            val handled = when {
                pushId != null -> core.notificationOpened(
                    pushId,
                    messageKey = intent.getStringExtra(Notifications.MESSAGE_ID) ?: pushId,
                    link = intent.getStringExtra(Notifications.LINK),
                )
                // "Son uygulamalar"dan açılışta Android eski adresi tekrar verir
                intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 -> false
                else -> intent.dataString?.let { core.handleUrl(it) } ?: false
            }
            if (handled) intent.putExtra(HANDLED, true)
            handled
        } catch (e: RuntimeException) { // başka uygulamadan gelen bozuk intent
            Log.warn("Intent okunamadı: ${e.message}")
            false
        }
    }

    /** Bu cihazın anonim kimliği (destek ve test için). */
    @JvmStatic
    val anonymousId: String? get() = core?.anonymousId

    private const val HANDLED = "pollido_handled"

    private inline fun withCore(name: String, block: (PollidoCore) -> Unit) {
        val core = core ?: return Log.warn("Önce Pollido.start(...) çağırın: $name")
        block(core)
    }

    private fun createCore(app: Application) = PollidoCore(
        identity = Identity(FileStore(File(app.noBackupFilesDir, "pollido.properties"))),
        queue = worker("pollido", 1),
        main = MainExecutor,
        network = worker("pollido-net", 2),
        orderedNetwork = worker("pollido-push", 1),
        transport = HttpTransport,
        presenter = PopupPresenter(),
        openUrl = { Links.open(app, it) },
        notify = ::showNotice,
    )

    private fun worker(name: String, threads: Int) =
        Executors.newFixedThreadPool(threads) { Thread(it, name).apply { isDaemon = true } }

    fun interface PermissionCallback {
        fun onResult(granted: Boolean)
    }
}

/** Hangi aksiyon için link açılıyor. */
enum class PollidoLinkAction {
    /** Popup'ın ana butonu */
    CLICK,
    /** Popup'ın kapatma butonu */
    CLOSE,
    /** Bildirime dokunuldu */
    PUSH,
}

fun interface PollidoLinkHandler {
    /**
     * Güvenli bir link açılmak üzere. true dönerseniz SDK açar, false dönerseniz açmaz
     * (uygulama içi yönlendirmeyi kendiniz yaparsınız). Ana thread'de çağrılır.
     */
    fun shouldOpen(url: String, action: PollidoLinkAction): Boolean
}

/**
 * Bildirim linki açılmadan önce uygulamanın hazır olmasını bekletir. `start`'tan önce çağrılır.
 * pollido-expo paketi kullanır, uygulamaların çağırması gerekmez.
 */
fun deferPushLinks(gate: (open: () -> Unit) -> Unit) {
    Pollido.pushLinkGate = gate
}

internal object MainExecutor : Executor {
    private val handler = Handler(Looper.getMainLooper())

    override fun execute(command: Runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) command.run() else handler.post(command)
    }
}
