package com.pollido.sdk

import java.io.File
import java.util.Properties
import java.util.UUID

/** Küçük anahtar-değer deposu. */
internal interface Store {
    fun get(key: String): String?
    fun set(key: String, value: String?)
}

/**
 * Yedeklenmeyen klasörde (`noBackupFilesDir`) tek dosya. SharedPreferences bilerek kullanılmaz:
 * Google yedeğiyle yeni telefona taşınır ve iki telefon aynı anonim kimliği kullanırdı.
 */
internal class FileStore(private val file: File) : Store {
    private val values: Properties by lazy {
        Properties().apply {
            try {
                if (file.exists()) file.inputStream().use { load(it) }
            } catch (e: Exception) {
                Log.warn("Kayıtlı bilgiler okunamadı: ${e.message}")
            }
        }
    }

    @Synchronized
    override fun get(key: String): String? = values.getProperty(key)

    @Synchronized
    override fun set(key: String, value: String?) {
        if (value == null) values.remove(key) else values.setProperty(key, value)
        try {
            val temp = File(file.path + ".tmp")
            temp.outputStream().use { values.store(it, null) }
            if (!temp.renameTo(file)) Log.warn("Bilgiler kaydedilemedi")
        } catch (e: Exception) {
            Log.warn("Bilgiler kaydedilemedi: ${e.message}")
        }
    }
}

/**
 * Cihazın anonim kimliği (`android_<uuid>`) ve varsa uygulamanın kullanıcı numarası.
 * Uygulama silinince kimlik de silinir.
 */
internal class Identity(private val store: Store) {
    val anonymousId: String
        @Synchronized get() {
            store.get(ANONYMOUS_ID)?.takeIf { isValidId(it) }?.let { return it }
            val fresh = "android_" + UUID.randomUUID()
            store.set(ANONYMOUS_ID, fresh)
            return fresh
        }

    var userId: String?
        get() = store.get(USER_ID)
        set(value) = store.set(USER_ID, value)

    /** `removePushToken` çağrıldı mı. `registerForPushNotifications` çağrılınca kalkar. */
    var pushOff: Boolean
        get() = store.get(PUSH_OFF) == "1"
        set(value) = store.set(PUSH_OFF, if (value) "1" else null)

    /** Bu cihazın bildirim anahtarı sunucuya gönderildi mi */
    var pushRegistered: Boolean
        get() = store.get(PUSH_REGISTERED) == "1"
        set(value) = store.set(PUSH_REGISTERED, if (value) "1" else null)

    /**
     * Bildirim dokunuşunu bir kez saymak için. Android, uygulamayı yeniden oluştururken aynı
     * intent'i tekrar verebilir. İlk kez görülüyorsa true.
     */
    @Synchronized
    fun markOpened(messageKey: String): Boolean {
        val seen = store.get(OPENED)?.split("\n").orEmpty()
        if (messageKey in seen) return false
        store.set(OPENED, (seen + messageKey).takeLast(MAX_OPENED).joinToString("\n"))
        return true
    }

    companion object {
        private const val ANONYMOUS_ID = "anonymous_id"
        private const val USER_ID = "user_id"
        private const val PUSH_OFF = "push_off"
        private const val PUSH_REGISTERED = "push_registered"
        private const val OPENED = "opened"
        private const val MAX_OPENED = 20
        private val ID = Regex("^[A-Za-z0-9_-]{1,64}$")

        /** Backend kuralı (utils/sdkPayload.js) */
        fun isValidId(value: String) = ID.matches(value)
    }
}
