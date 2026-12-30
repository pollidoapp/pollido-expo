package com.pollido.sdk

import android.net.Uri
import org.json.JSONObject

/**
 * Gönderilecek veriyi backend'in kurallarına uydurur (backend: utils/sdkPayload.js).
 * Kurala uymayan özellikler atılır ve uyarı yazılır; uzun metinler kısaltılır.
 */
internal object PayloadSanitizer {
    private val SYSTEM_EVENTS = setOf("\$page_view", "\$screen_view", "\$purchase")
    private val URL_KEYS = setOf("url", "path", "referrer")
    private val KEY = Regex("^[A-Za-z0-9_-]{1,40}$")
    private const val MAX_EVENT_NAME = 64
    private const val MAX_PROPERTIES = 30
    private const val MAX_STRING = 500
    private const val MAX_URL = 2048
    private const val MAX_USER_ID = 128

    /** Geçerli olay adı ya da null. `$` ile başlayan adlar yalnızca SDK'nın kendi olayları için. */
    fun eventName(raw: String, allowSystem: Boolean): String? {
        val name = raw.trim()
        val problem = when {
            name.isEmpty() -> "Olay adı boş olamaz"
            name.length > MAX_EVENT_NAME -> "Olay adı en fazla $MAX_EVENT_NAME karakter olabilir: ${name.take(20)}…"
            hasControlCharacters(name) -> "Olay adı geçersiz karakter içeriyor"
            name.startsWith("$") && !(allowSystem && name in SYSTEM_EVENTS) ->
                "\"$\" ile başlayan olay adları sisteme ayrılmıştır: $name"
            else -> return name
        }
        Log.warn(problem)
        return null
    }

    fun userId(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty() || value.length > MAX_USER_ID || hasControlCharacters(value)) {
            Log.warn("identify: kullanıcı numarası geçersiz (boş, $MAX_USER_ID karakterden uzun veya kontrol karakteri içeriyor)")
            return null
        }
        return value
    }

    fun properties(raw: Map<String, Any?>): Map<String, Any> {
        val result = LinkedHashMap<String, Any>()
        for (key in raw.keys.sorted()) {
            if (!KEY.matches(key)) {
                Log.warn("Geçersiz özellik adı atlandı: \"${key.take(50)}\" (en fazla 40 karakter; harf, rakam, \"-\" ve \"_\")")
                continue
            }
            val value = jsonValue(key, raw[key])
            if (value == null) {
                Log.warn("\"$key\" atlandı: yalnızca metin, sayı, true/false veya null gönderilebilir")
                continue
            }
            if (result.size >= MAX_PROPERTIES) {
                Log.warn("Bir olayda en fazla $MAX_PROPERTIES özellik gönderilebilir; fazlası atlandı")
                break
            }
            result[key] = value
        }
        return result
    }

    private fun jsonValue(key: String, value: Any?): Any? = when (value) {
        null -> JSONObject.NULL
        is Boolean -> value
        is Double -> value.takeIf { it.isFinite() }
        is Float -> value.toDouble().takeIf { it.isFinite() }
        is Byte, is Short, is Int, is Long -> value
        is Number -> value.toDouble().takeIf { it.isFinite() } // BigDecimal vb.
        is CharSequence -> value.toString().take(if (key in URL_KEYS) MAX_URL else MAX_STRING)
        is Uri -> value.toString().take(MAX_URL)
        else -> null
    }

    private fun hasControlCharacters(value: String) = value.any { it.code < 0x20 || it.code == 0x7f }
}
