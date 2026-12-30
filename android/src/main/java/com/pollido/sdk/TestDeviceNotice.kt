package com.pollido.sdk

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/** Test cihazı QR kodu okutulunca gösterilen kısa uyarı. Telefon Türkçeyse Türkçe, değilse İngilizce. */
internal data class TestDeviceNotice(val title: String, val message: String, val button: String) {
    companion object {
        val phoneIsTurkish: Boolean get() = Locale.getDefault().language == "tr"

        fun added(name: String?, turkish: Boolean) =
            if (turkish) TestDeviceNotice(
                "Test cihazı eklendi",
                "${name ?: "Bu telefon"} artık test bildirimlerini alabilir.",
                "Tamam",
            ) else TestDeviceNotice(
                "Test device added",
                "${name ?: "This phone"} can now receive test notifications.",
                "OK",
            )

        /** codeRejected: sunucu kodu kabul etmedi (süresi dolmuş veya kullanılmış) */
        fun failed(codeRejected: Boolean, turkish: Boolean) =
            if (turkish) TestDeviceNotice(
                "Test cihazı eklenemedi",
                if (codeRejected) "Kodun süresi dolmuş veya kod daha önce kullanılmış. Panelden yeni kod alın."
                else "İnternet bağlantınızı kontrol edip kodu tekrar okutun.",
                "Tamam",
            ) else TestDeviceNotice(
                "Could not add test device",
                if (codeRejected) "The code has expired or was already used. Get a new code from the panel."
                else "Check your internet connection and scan the code again.",
                "OK",
            )
    }
}

/** Panelin QR kodu `<şema>://pollido/test-device?code=KOD` adresini taşır. Bu adres değilse null. */
internal fun testDeviceCode(url: String): String? {
    val uri = try { URI(url) } catch (e: Exception) { return null }
    if (uri.rawAuthority?.lowercase() != "pollido" || uri.rawPath != "/test-device") return null
    val raw = uri.rawQuery?.split("&")?.firstOrNull { it.startsWith("code=") }?.removePrefix("code=") ?: return null
    val code = try { URLDecoder.decode(raw, "UTF-8").trim() } catch (e: Exception) { return null }
    return code.takeIf { Regex("^[A-Za-z0-9]{6,12}$").matches(it) }?.uppercase(Locale.ROOT)
}
