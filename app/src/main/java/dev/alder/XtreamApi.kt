package dev.alder

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

object XtreamApi {

    data class Provider(val name: String, val url: String, val username: String, val password: String)
    data class Category(val id: String, val name: String)
    data class Channel(val id: String, val name: String, val icon: String?, val categoryId: String)
    data class VodContent(val id: String, val name: String, val icon: String?, val categoryId: String, val ext: String)
    data class SeriesInfo(val id: String, val name: String, val icon: String?, val categoryId: String)
    data class Episode(val id: String, val title: String, val seasonNum: Int, val epNum: Int, val ext: String)

    private fun prefs(c: Context) = c.getSharedPreferences("iptv_provider", Context.MODE_PRIVATE)
    private fun favPrefs(c: Context) = c.getSharedPreferences("iptv_favorites", Context.MODE_PRIVATE)

    fun provider(c: Context): Provider? {
        val p = prefs(c)
        val name = p.getString("name", null) ?: return null
        val url  = p.getString("url",  null) ?: return null
        val user = p.getString("username", null) ?: return null
        val pass = p.getString("password", null) ?: return null
        return Provider(name, url.trimEnd('/'), user, pass)
    }

    fun save(c: Context, p: Provider) {
        prefs(c).edit()
            .putString("name", p.name).putString("url", p.url.trimEnd('/'))
            .putString("username", p.username).putString("password", p.password).apply()
    }

    fun clear(c: Context) = prefs(c).edit().clear().apply()

    private fun api(p: Provider, action: String? = null, extra: String = ""): String {
        val base = "${p.url}/player_api.php?username=${p.username}&password=${p.password}"
        return if (action != null) "$base&action=$action$extra" else base
    }

    fun test(p: Provider): Boolean = try {
        JSONObject(Http.get(api(p))).has("user_info")
    } catch (_: Exception) { false }

    fun expirationDate(p: Provider): String? = try {
        val exp = JSONObject(Http.get(api(p))).optJSONObject("user_info")?.optString("exp_date") ?: return null
        val ts = exp.toLongOrNull() ?: return null
        "Expire: ${SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(ts * 1000L))}"
    } catch (_: Exception) { null }

    private fun arr(url: String): List<JSONObject> = try {
        val a = JSONArray(Http.get(url)); (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    } catch (_: Exception) { emptyList() }

    private fun cats(url: String): List<Category> = arr(url).mapNotNull {
        val id = it.optString("category_id"); val n = it.optString("category_name")
        if (id.isNotEmpty() && n.isNotEmpty()) Category(id, n) else null
    }

    fun categories(p: Provider) = cats(api(p, "get_live_categories"))
    fun vodCategories(p: Provider) = cats(api(p, "get_vod_categories"))
    fun seriesCategories(p: Provider) = cats(api(p, "get_series_categories"))

    fun channels(p: Provider, catId: String): List<Channel> =
        arr(api(p, "get_live_streams", "&category_id=$catId")).mapNotNull {
            val id = it.optString("stream_id"); if (id.isEmpty()) null else
            Channel(id, it.optString("name"), it.optString("stream_icon").takeIf { s -> s.isNotEmpty() }, catId)
        }

    fun vodStreams(p: Provider, catId: String): List<VodContent> =
        arr(api(p, "get_vod_streams", "&category_id=$catId")).mapNotNull {
            val id = it.optString("stream_id"); if (id.isEmpty()) null else
            VodContent(id, it.optString("name"), it.optString("stream_icon").takeIf { s -> s.isNotEmpty() },
                catId, it.optString("container_extension", "mp4"))
        }

    fun seriesList(p: Provider, catId: String): List<SeriesInfo> =
        arr(api(p, "get_series", "&category_id=$catId")).mapNotNull {
            val id = it.optString("series_id"); if (id.isEmpty()) null else
            SeriesInfo(id, it.optString("name"), it.optString("cover").takeIf { s -> s.isNotEmpty() }, catId)
        }

    fun episodes(p: Provider, seriesId: String): List<Episode> = try {
        val eps = JSONObject(Http.get(api(p, "get_series_info", "&series_id=$seriesId"))).optJSONObject("episodes") ?: return emptyList()
        val result = mutableListOf<Episode>()
        eps.keys().forEach { season ->
            val a = eps.optJSONArray(season) ?: return@forEach
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.forEach {
                val id = it.optString("id"); if (id.isNotEmpty())
                result.add(Episode(id, it.optString("title", "Episode"), season.toIntOrNull() ?: 1,
                    it.optInt("episode_num", 1), it.optString("container_extension", "mp4")))
            }
        }
        result.sortWith(compareBy({ it.seasonNum }, { it.epNum })); result
    } catch (_: Exception) { emptyList() }

    fun allChannels(p: Provider, limit: Int = 300): List<Channel> =
        arr(api(p, "get_live_streams")).mapNotNull {
            val id = it.optString("stream_id"); if (id.isEmpty()) null else
            Channel(id, it.optString("name"), it.optString("stream_icon").takeIf { s -> s.isNotEmpty() }, it.optString("category_id", "0"))
        }

    fun allVodStreams(p: Provider, limit: Int = 300): List<VodContent> =
        arr(api(p, "get_vod_streams")).mapNotNull {
            val id = it.optString("stream_id"); if (id.isEmpty()) null else
            VodContent(id, it.optString("name"), it.optString("stream_icon").takeIf { s -> s.isNotEmpty() },
                it.optString("category_id", "0"), it.optString("container_extension", "mp4"))
        }

    fun allSeries(p: Provider, limit: Int = 300): List<SeriesInfo> =
        arr(api(p, "get_series")).mapNotNull {
            val id = it.optString("series_id"); if (id.isEmpty()) null else
            SeriesInfo(id, it.optString("name"), it.optString("cover").takeIf { s -> s.isNotEmpty() }, it.optString("category_id", "0"))
        }

    fun streamUrl(p: Provider, ch: Channel) = "${p.url}/live/${p.username}/${p.password}/${ch.id}.ts"
    fun vodUrl(p: Provider, v: VodContent) = "${p.url}/movie/${p.username}/${p.password}/${v.id}.${v.ext}"
    fun episodeUrl(p: Provider, ep: Episode) = "${p.url}/series/${p.username}/${p.password}/${ep.id}.${ep.ext}"

    fun getFavoriteChannels(c: Context): List<Channel> = try {
        val a = JSONArray(favPrefs(c).getString("channels", "[]") ?: "[]")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
            Channel(it.optString("id"), it.optString("name"),
                it.optString("icon").takeIf { s -> s.isNotEmpty() }, it.optString("cat"))
        }
    } catch (_: Exception) { emptyList() }

    fun addFavorite(c: Context, ch: Channel) {
        val list = getFavoriteChannels(c).toMutableList()
        if (list.any { it.id == ch.id }) return
        list.add(ch); saveFavs(c, list)
    }

    fun removeFavorite(c: Context, id: String) = saveFavs(c, getFavoriteChannels(c).filter { it.id != id })
    fun isFavorite(c: Context, id: String) = getFavoriteChannels(c).any { it.id == id }

    fun epgListing(p: Provider, streamId: String): List<JSONObject> = try {
        val json = JSONObject(Http.get(api(p, "get_simple_data_table", "&stream_id=$streamId")))
        val arr = json.optJSONArray("epg_listings") ?: return emptyList()
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    } catch (_: Exception) { emptyList() }

    private fun saveFavs(c: Context, list: List<Channel>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("icon", it.icon ?: "").put("cat", it.categoryId)) }
        favPrefs(c).edit().putString("channels", a.toString()).apply()
    }
}
