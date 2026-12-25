package dev.alder

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object RealDebrid {
    private const val BASE = "https://api.real-debrid.com/rest/1.0"

    fun addMagnet(rdKey: String, infoHash: String, trackers: List<String>): String {
        val magnet = "magnet:?xt=urn:btih:$infoHash" +
            trackers.joinToString("") { "&tr=${URLEncoder.encode(it, "UTF-8")}" }
        val body = "magnet=${URLEncoder.encode(magnet, "UTF-8")}"
        val resp = postForm("$BASE/torrents/addMagnet", body, rdKey)
        android.util.Log.w("Alder", "RD addMagnet resp: $resp")
        val json = JSONObject(resp)
        if (json.has("error")) throw Exception("RD: ${json.optString("error")} code=${json.optInt("error_code")}")
        return json.getString("id")
    }

    fun selectFiles(rdKey: String, rdId: String) {
        postForm("$BASE/torrents/selectFiles/$rdId", "files=all", rdKey)
    }

    fun getInfo(rdKey: String, rdId: String): JSONObject =
        JSONObject(get("$BASE/torrents/info/$rdId", rdKey))

    fun unrestrict(rdKey: String, link: String): String {
        val body = "link=${URLEncoder.encode(link, "UTF-8")}"
        return JSONObject(postForm("$BASE/unrestrict/link", body, rdKey)).getString("download")
    }

    private fun get(url: String, rdKey: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("Authorization", "Bearer $rdKey")
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        val code = c.responseCode
        val stream = if (code < 400) c.inputStream else c.errorStream ?: throw HttpError(code)
        return stream.use { it.readLimited(4 * 1024 * 1024) }.toString(Charsets.UTF_8)
    }

    private fun postForm(url: String, body: String, rdKey: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer $rdKey")
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        val stream = if (code < 400) c.inputStream else c.errorStream ?: throw HttpError(code)
        return stream.use { it.readLimited(4 * 1024 * 1024) }.toString(Charsets.UTF_8)
    }
}
