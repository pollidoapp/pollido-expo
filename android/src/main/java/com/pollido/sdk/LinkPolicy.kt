package com.pollido.sdk

import java.net.URI

/** Popup butonundaki veya bildirimdeki bir linkle ne yapılacağı. */
internal sealed class LinkDecision {
    /** Güvenli: aç (uygulama reddetmezse) */
    data class Open(val url: String) : LinkDecision()

    /** Hiçbir şey açma (boş link, `app://cancel`, site içi yol) */
    object DismissOnly : LinkDecision()

    /** Tehlikeli veya geçersiz: asla açma */
    data class Blocked(val reason: String) : LinkDecision()
}

/**
 * Linklerin güvenlik kuralı (backend: utils/popupLink.js, mobil kuralı).
 * `intent:` ve `content:` yalnızca Android'de tehlikelidir: başka uygulamaların kapalı
 * ekranlarını veya dosyalarını açabilir.
 */
internal object LinkPolicy {
    private val BLOCKED = setOf("javascript", "data", "vbscript", "file", "blob", "intent", "content", "android-app")
    private const val CANCEL = "app://cancel"
    private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*):")

    fun decide(raw: String?): LinkDecision {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return LinkDecision.DismissOnly

        // Linkteki boşluk ve kontrol karakterleri yok sayılabilir ("java\tscript:").
        // Şema bunlar temizlenmiş haliyle okunur.
        val cleaned = trimmed.filter { it.code > 0x20 && it.code != 0x7f }
        val scheme = SCHEME.find(cleaned)?.groupValues?.get(1)?.lowercase()

        if (scheme in BLOCKED) return LinkDecision.Blocked("\"$scheme:\" linkleri güvenlik nedeniyle açılmaz")
        if (cleaned.lowercase() == CANCEL || scheme == null) return LinkDecision.DismissOnly
        if (cleaned != trimmed) return LinkDecision.Blocked("Geçersiz link")
        if (scheme == "http" || scheme == "https") {
            val authority = try {
                URI(trimmed.substringBefore('?').substringBefore('#')).rawAuthority
            } catch (e: Exception) {
                trimmed.substringAfter("://", "").substringBefore('/')
            }
            if (authority.isNullOrEmpty()) return LinkDecision.Blocked("Geçersiz web adresi")
            // Android şemayı küçük harfle arar ("HTTPS://" açılmaz)
            return LinkDecision.Open(scheme + trimmed.substring(scheme.length))
        }
        return LinkDecision.Open(scheme + trimmed.substring(scheme.length))
    }
}
