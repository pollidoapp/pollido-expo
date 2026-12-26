package com.pollido.sdk

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executor

internal data class Campaign(val id: String, val experienceId: String?, val html: String)

internal class HttpResult(val status: Int, val body: String)

/** Testlerde sahtesi kullanılır. */
internal fun interface Transport {
    @Throws(IOException::class)
    fun post(url: String, headers: Map<String, String>, body: String): HttpResult
}

internal class ApiException(val status: Int, message: String?) : Exception(
    if (status == 0) (message ?: "Bağlantı kurulamadı") else "HTTP $status ${message.orEmpty()}".trim(),
)

/** Pollido SDK uç noktalarına (pk_ anahtarıyla) istek gönderir. */
internal class ApiClient(
    baseUrl: String,
    private val sdkKey: String,
    private val transport: Transport,
    private val network: Executor,
    /** Push istekleri sırayla gider: "çıkış yaptı" bilgisi "giriş yaptı"dan önce ulaşmasın */
    private val ordered: Executor,
) {
    private val base = baseUrl.trimEnd('/')

    fun evaluate(body: JSONObject, done: (Result<List<Campaign>>) -> Unit) =
        post("campaigns/evaluate", body, done) { json ->
            val list = json.optJSONArray("campaigns") ?: return@post emptyList()
            (0 until list.length()).mapNotNull { i ->
                val item = list.optJSONObject(i) ?: return@mapNotNull null
                val id = item.text("id") ?: return@mapNotNull null
                val html = item.text("html") ?: return@mapNotNull null
                Campaign(id, item.text("experienceId"), html)
            }
        }

    /** type: impression, click veya close */
    fun interaction(type: String, campaignId: String, body: JSONObject, done: (Result<Unit>) -> Unit) {
        // Kampanya numarası adrese girer: yalnızca MongoDB ObjectId biçimi kabul edilir
        if (!isObjectId(campaignId)) return done(Result.failure(ApiException(0, "Geçersiz kampanya numarası")))
        post("campaigns/$campaignId/$type", body, done) { }
    }

    fun registerPushToken(body: JSONObject, done: (Result<Unit>) -> Unit) = post("push/token", body, done, ordered) { }

    fun removePushToken(body: JSONObject, done: (Result<Unit>) -> Unit) = post("push/token/remove", body, done, ordered) { }

    fun pushOpened(body: JSONObject, done: (Result<Unit>) -> Unit) = post("push/opened", body, done) { }

    /** Başarılıysa panelde verilen cihaz adını döner */
    fun pairTestDevice(body: JSONObject, done: (Result<String?>) -> Unit) =
        post("push/test-device", body, done) { it.optJSONObject("data")?.text("name") }

    private fun <T> post(
        path: String,
        body: JSONObject,
        done: (Result<T>) -> Unit,
        executor: Executor = network,
        parse: (JSONObject) -> T,
    ) {
        val text = body.toString()
        executor.execute {
            val result = try {
                val response = transport.post(
                    "$base/sdk/v1/$path",
                    mapOf("Content-Type" to "application/json", "X-API-Key" to sdkKey),
                    text,
                )
                val json = try { JSONObject(response.body) } catch (e: Exception) { JSONObject() }
                if (response.status in 200..299) Result.success(parse(json))
                else Result.failure(ApiException(response.status, json.text("message")))
            } catch (e: IOException) {
                Result.failure(ApiException(0, e.message))
            } catch (e: SecurityException) { // INTERNET izni kaldırılmış
                Result.failure(ApiException(0, e.message))
            }
            done(result)
        }
    }

    companion object {
        private val OBJECT_ID = Regex("^[0-9a-fA-F]{24}$")
        fun isObjectId(value: String) = OBJECT_ID.matches(value)
    }
}

/** JSON null değeri "null" metnine dönüşmesin */
private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }

internal object HttpTransport : Transport {
    private const val TIMEOUT_MS = 15_000

    override fun post(url: String, headers: Map<String, String>, body: String): HttpResult {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.doOutput = true
            headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
            connection.outputStream.use { it.write(body.toByteArray()) }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            return HttpResult(status, stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }
}
