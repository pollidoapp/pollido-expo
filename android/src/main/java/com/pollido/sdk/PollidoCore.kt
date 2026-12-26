package com.pollido.sdk

import org.json.JSONObject
import java.util.concurrent.Executor

/** Popup'ı ekranda gösteren katman (testlerde sahtesi kullanılır). Ana thread'de çağrılır. */
internal interface PopupPresenting {
    val isShowing: Boolean

    /** onLoad: popup göründüğünde bir kez. onAction: butona veya kapatmaya basılınca. Gösterilemezse false. */
    fun show(html: String, onLoad: () -> Unit, onAction: (PollidoLinkAction, String?) -> Unit): Boolean
    fun dismiss()
}

/**
 * SDK'nın asıl işi: kimlik, olay gönderme, popup, etkileşim ve push kaydı.
 * Durum `queue` (tek thread) üzerinde tutulur; popup ve link açma `main` üzerinde yapılır.
 */
internal class PollidoCore(
    private val identity: Identity,
    private val queue: Executor,
    private val main: Executor,
    private val network: Executor,
    private val orderedNetwork: Executor,
    private val transport: Transport,
    private val presenter: PopupPresenting,
    private val openUrl: (String) -> Unit,
    private val notify: (TestDeviceNotice) -> Unit,
) {
    @Volatile var linkHandler: PollidoLinkHandler? = null

    /** Bildirim linkini uygulama hazır olana kadar bekletmek için (Expo paketi kullanır). Ana thread'de çağrılır. */
    @Volatile var pushLinkGate: ((() -> Unit) -> Unit)? = null

    private var client: ApiClient? = null
    private var urlScheme: String? = null
    private var pushToken: String? = null

    val anonymousId: String get() = identity.anonymousId

    /** Anahtar ve adres geçerliyse true */
    fun start(sdkKey: String, apiBase: String, urlScheme: String?): Boolean {
        val key = sdkKey.trim()
        if (!key.startsWith("pk_")) {
            Log.warn(
                if (key.startsWith("sk_")) "start: secret anahtar (sk_) uygulamaya KONULMAMALI. Panelden public anahtar (pk_) alın."
                else "start: geçersiz SDK anahtarı. Panelden alınan public anahtarı (pk_test_... / pk_live_...) kullanın.",
            )
            return false
        }
        if (!Regex("^https?://.+", RegexOption.IGNORE_CASE).matches(apiBase.trim())) {
            Log.warn("start: apiBase bir web adresi olmalı (https://...)")
            return false
        }
        queue.execute {
            client = ApiClient(apiBase.trim(), key, transport, network, orderedNetwork)
            this.urlScheme = urlScheme?.trim()?.lowercase()?.ifEmpty { null }
            Log.debug("Başlatıldı. Anonim kimlik: ${identity.anonymousId}")
            syncPushToken()
        }
        return true
    }

    fun identify(userId: String) {
        val value = PayloadSanitizer.userId(userId) ?: return
        queue.execute {
            if (identity.userId != value) {
                identity.userId = value
                syncPushToken() // bildirimler bu kullanıcıya gitsin
            }
        }
    }

    fun reset() = queue.execute {
        identity.userId = null
        syncPushToken() // çıkış yapan kullanıcıya bildirim gitmesin
        Log.debug("Kullanıcı numarası silindi (reset)")
    }

    // Olaylar

    fun screen(name: String, properties: Map<String, Any?>) {
        val screen = name.trim()
        if (screen.isEmpty()) return Log.warn("screen: ekran adı boş olamaz")
        send("\$screen_view", properties + ("screen" to screen), allowSystem = true)
    }

    fun track(name: String, properties: Map<String, Any?>) = send(name, properties, allowSystem = false)

    fun purchase(orderId: String?, properties: Map<String, Any?>) {
        val id = orderId?.trim().orEmpty()
        send("\$purchase", if (id.isEmpty()) properties else properties + ("orderId" to id), allowSystem = true)
    }

    private fun send(name: String, properties: Map<String, Any?>, allowSystem: Boolean) {
        val eventName = PayloadSanitizer.eventName(name, allowSystem) ?: return
        val cleaned = PayloadSanitizer.properties(properties)
        queue.execute {
            val client = client
            if (client == null) {
                Log.warn("Önce Pollido.start(...) çağırın. Olay gönderilmedi: $eventName")
                return@execute
            }
            val event = JSONObject().put("name", eventName)
                .put("properties", JSONObject().apply { cleaned.forEach { (key, value) -> put(key, value) } })
            val body = person().put("platform", PLATFORM).put("sdkVersion", Pollido.SDK_VERSION).put("event", event)
            Log.debug("Olay gönderiliyor: $eventName")
            client.evaluate(body) { result ->
                result.onFailure { Log.warn("Olay gönderilemedi ($eventName): ${it.message}") }
                result.getOrNull()?.firstOrNull()?.let { campaign -> main.execute { present(campaign, client) } }
            }
        }
    }

    // Popup

    fun closePopup() = main.execute { presenter.dismiss() }

    /** Aynı anda tek popup: açık olan varsa yenisi gösterilmez. */
    private fun present(campaign: Campaign, client: ApiClient) {
        if (presenter.isShowing) return Log.debug("Açık bir popup var; yenisi gösterilmedi")

        fun report(type: String) = queue.execute {
            val body = person().apply { campaign.experienceId?.let { put("experienceId", it) } }
            client.interaction(type, campaign.id, body) { result ->
                result.onFailure { Log.warn("$type bildirilemedi: ${it.message}") }
            }
        }
        presenter.show(
            campaign.html,
            onLoad = { report("impression") },
            onAction = { action, link ->
                report(if (action == PollidoLinkAction.CLICK) "click" else "close")
                presenter.dismiss()
                handleLink(link, action)
            },
        )
    }

    /** Ana thread'de çağrılır. */
    private fun handleLink(link: String?, action: PollidoLinkAction) {
        when (val decision = LinkPolicy.decide(link)) {
            LinkDecision.DismissOnly -> Unit
            is LinkDecision.Blocked -> Log.warn("Link açılmadı: ${decision.reason}")
            is LinkDecision.Open -> {
                if (linkHandler?.shouldOpen(decision.url, action) == false) {
                    Log.debug("Link uygulama tarafından yönetildi: ${decision.url}")
                } else {
                    openUrl(decision.url)
                }
            }
        }
    }

    // Push

    fun setPushToken(token: String) {
        if (token.isBlank()) return Log.warn("setPushToken: boş cihaz anahtarı")
        queue.execute {
            if (identity.pushOff) return@execute
            pushToken = token
            syncPushToken()
        }
    }

    fun allowPush() = queue.execute { identity.pushOff = false }

    /** permanent: kullanıcı uygulama içinden kapattı (sonraki açılışlarda da geçerli) */
    fun removePushToken(permanent: Boolean) = queue.execute {
        if (permanent) identity.pushOff = true
        pushToken = null
        if (!permanent && !identity.pushRegistered) return@execute
        val client = client ?: return@execute
        client.removePushToken(JSONObject().put("anonymousId", identity.anonymousId)) { result ->
            result.onSuccess { queue.execute { if (pushToken == null) identity.pushRegistered = false } }
            result.onFailure { Log.warn("Bildirim anahtarı silinemedi: ${it.message}") }
        }
    }

    val isPushOff: Boolean get() = identity.pushOff

    /** Bildirime dokunuldu. messageKey: aynı dokunuş iki kez gelirse sayılmasın. İlk dokunuşsa true. */
    fun notificationOpened(pushId: String, messageKey: String, link: String?): Boolean {
        if (!ApiClient.isObjectId(pushId) || !identity.markOpened(messageKey)) return false
        queue.execute { reportOpened(pushId) }
        if (link != null) main.execute {
            val open = { handleLink(link, PollidoLinkAction.PUSH) }
            pushLinkGate?.invoke(open) ?: open()
        }
        return true
    }

    fun handleUrl(url: String): Boolean {
        val code = testDeviceCode(url) ?: return false
        queue.execute { pairTestDevice(code) }
        return true
    }

    // Aşağıdakiler queue üzerinde çağrılır

    private fun person() = JSONObject()
        .put("anonymousId", identity.anonymousId)
        .put("userId", identity.userId ?: JSONObject.NULL)

    private fun reportOpened(pushId: String) {
        client?.pushOpened(JSONObject().put("anonymousId", identity.anonymousId).put("pushId", pushId)) { result ->
            result.onFailure { Log.warn("Bildirim açılması bildirilemedi: ${it.message}") }
        }
    }

    private fun pairTestDevice(code: String) {
        val turkish = TestDeviceNotice.phoneIsTurkish
        client?.pairTestDevice(JSONObject().put("anonymousId", identity.anonymousId).put("code", code)) { result ->
            val notice = result.fold(
                { name -> TestDeviceNotice.added(name, turkish) },
                { error ->
                    Log.warn("Test cihazı eklenemedi: ${error.message}")
                    TestDeviceNotice.failed((error as? ApiException)?.status == 400, turkish)
                },
            )
            main.execute { notify(notice) }
        }
    }

    /** Bilinen anahtarı güncel kullanıcıyla sunucuya gönderir */
    private fun syncPushToken() {
        val token = pushToken ?: return
        val client = client ?: return
        identity.pushRegistered = true
        // userId null da gönderilir: sunucu cihazı kullanıcıdan ayırır
        val body = person().put("pushToken", token).put("platform", PLATFORM).put("sdkVersion", Pollido.SDK_VERSION)
        urlScheme?.let { body.put("urlScheme", it) }
        client.registerPushToken(body) { result ->
            result.onSuccess { Log.debug("Bildirim anahtarı kaydedildi") }
            result.onFailure { Log.warn("Bildirim anahtarı kaydedilemedi: ${it.message}") }
        }
    }

    private companion object {
        const val PLATFORM = "android"
    }
}
