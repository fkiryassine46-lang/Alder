package dev.alder

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Client for the ZenStream backend.
 * Set [backendUrl] once at app start before any calls are made.
 * For the Android emulator use "http://10.0.2.2:3000"; for a real device use the server's LAN IP.
 * Every function blocks — run them off the main thread.
 */
object ZenStream {
    /** Base URL of the ZenStream backend. Override at app start for the target environment. */
    var backendUrl = "https://zenstream.tech"

    /**
     * The JWT token for the currently signed-in profile; set by [verifyCode] on success and stored
     * on the [Profile] as its authKey for all subsequent requests.
     */
    var authToken: String? = null

    /** The user's Real-Debrid API key, extracted from the /api/auth/verify-code response. */
    var rdKey: String? = null

    /** Subscription expiry date string (ISO-8601 or similar) returned by /api/auth/verify-code as "sub_end". */
    var subEnd: String? = null
    var tmdbRegion: String? = null

    /**
     * The active country's addon, set by [loadCountryAddon] after country selection.
     * MainActivity reads this instead of calling Stremio.addons().
     */
    var selectedAddon: Addon? = null

    /**
     * All addons active for the current session: OmniCatalog (country) + Cinemeta + Torrentio.
     * Falls back to [listOfNotNull(selectedAddon)] when empty, for backward compat.
     */
    var addons: List<Addon> = emptyList()

    val zenMetaAddon: Addon by lazy {
        Addon(JSONObject()
            .put("transportUrl", "https://zenstream4k.duckdns.org/zenstream-meta")
            .put("manifest", JSONObject()
                .put("id", "org.zenstream.meta").put("name", "ZenStream Meta").put("version", "1.0.0")
                .put("resources", JSONArray().put(JSONObject()
                    .put("name", "meta")
                    .put("types", JSONArray().put("movie").put("series"))
                    .put("idPrefixes", JSONArray().put("tt"))))
                .put("types", JSONArray().put("movie").put("series"))
                .put("catalogs", JSONArray())))
    }

    /**
     * POST /api/auth/verify-code {"code": "XXXXXXXXXX"}.
     * Returns the JWT token string on success, null if the code is wrong or the server is unreachable.
     */
    class CodeDisabledException : Exception()
    class CodeExpiredException : Exception()

    fun verifyCode(code: String): String {
        val body = JSONObject().put("code", code).toString()
        val response = Http.post("$backendUrl/api/auth/verify-code", body)
        val json = JSONObject(response)
        if (!json.optBoolean("ok", true)) when (json.optString("error")) {
            "code_disabled" -> throw CodeDisabledException()
            "code_expired"  -> throw CodeExpiredException()
            else            -> throw Exception("invalid_code")
        }
        rdKey = json.optString("rd_key").takeIf { it.isNotEmpty() }
        subEnd = json.optJSONObject("user")?.optString("sub_end")?.takeIf { it.isNotEmpty() }
        return json.optString("token").takeIf { it.isNotEmpty() } ?: throw Exception("no_token")
    }

    /**
     * GET /api/countries with a Bearer [token].
     * Returns a list of maps with keys: id, name, code, omnicatalog_url.
     * Returns an empty list on any failure.
     */
    fun getCountries(token: String): List<Map<String, String>> = runCatching {
        val response = Http.get(
            "$backendUrl/api/countries",
            strict = true,
            headers = mapOf("Authorization" to "Bearer $token")
        )
        val array = JSONArray(response)
        (0 until array.length()).map { i ->
            val obj = array.getJSONObject(i)
            mapOf(
                "id"              to obj.optString("id"),
                "name"            to obj.optString("name"),
                "code"            to obj.optString("code"),
                "omnicatalog_url" to obj.optString("omnicatalog_url"),
                "tmdb_region"     to obj.optString("tmdb_region")
            )
        }
    }.getOrElse { emptyList() }

    /**
     * Fetches a Stremio-protocol manifest from [manifestUrl] and returns a ready-to-use [Addon].
     * The URL is normalised to end with /manifest.json before the request is made.
     * Returns null on any network or parse failure.
     */
    fun fetchManifest(manifestUrl: String): Addon? = runCatching {
        val url = when {
            manifestUrl.endsWith("/manifest.json") -> manifestUrl
            manifestUrl.endsWith("/") -> "${manifestUrl}manifest.json"
            else -> "$manifestUrl/manifest.json"
        }
        android.util.Log.d("ZenStream", "fetchManifest url=$url")
        val manifest = JSONObject(Http.get(url, strict = true))
        val descriptor = JSONObject()
            .put("transportUrl", url.removeSuffix("/manifest.json"))
            .put("manifest", manifest)
        Addon(descriptor)
    }.getOrNull().also { addon ->
        android.util.Log.d("ZenStream", "fetchManifest result=$addon")
    }

    /**
     * Looks up [countryCode] in the backend's country list, fetches its omnicatalog manifest, and
     * returns the ready-to-use [Addon]. Also stores it in [selectedAddon].
     * Returns null when the country is not found or the manifest fetch fails.
     */
    @Suppress("unused")
    fun loadCountryAddon(token: String, countryCode: String): Addon? {
        val country = getCountries(token)
            .firstOrNull { it["code"].equals(countryCode, ignoreCase = true) }
            ?: return null
        val url = country["omnicatalog_url"]?.takeIf { it.isNotEmpty() } ?: return null
        return fetchManifest(url)?.also { selectedAddon = it }
    }
    /**
     * Fetches active addons from the ZenStream backend.
     */
    fun loadBackendAddons(): List<Addon> = runCatching {
        val token = authToken ?: return@runCatching emptyList()
        val response = Http.get(
            "$backendUrl/api/user/addons",
            strict = false,
            headers = mapOf("Authorization" to "Bearer $token")
        )
        val array = JSONArray(response)
        (0 until array.length()).mapNotNull { i ->
            val obj = array.getJSONObject(i)
            val url = obj.optString("manifest_url").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            fetchManifest(url)
        }
    }.getOrElse { emptyList() }

}

/** Local favorites list for ZenStream users, stored in SharedPreferences as JSON. */
object ZenStreamLibrary {
    private const val PREFS = "zen_library"
    private const val KEY = "favorites"

    fun getAll(context: Context): List<JSONObject> = runCatching {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]")!!
        val array = JSONArray(json)
        (0 until array.length()).map { array.getJSONObject(it) }
    }.getOrElse { emptyList() }

    fun isInList(context: Context, id: String): Boolean =
        getAll(context).any { it.optString("_id") == id }

    fun add(context: Context, id: String, type: String, name: String, poster: String?) {
        if (isInList(context, id)) return
        val entry = JSONObject()
            .put("_id", id).put("type", type).put("name", name)
            .put("poster", poster ?: "").put("posterShape", "poster")
            .put("removed", false).put("temp", false)
            .put("state", JSONObject().put("lastWatched", "").put("timeOffset", 0))
        val all = getAll(context)
        val updated = JSONArray().also { arr -> all.forEach(arr::put); arr.put(entry) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, updated.toString()).apply()
    }

    fun remove(context: Context, id: String) {
        val updated = JSONArray().also { arr -> getAll(context).filter { it.optString("_id") != id }.forEach(arr::put) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, updated.toString()).apply()
    }

    fun fakeItem(id: String, type: String, name: String, poster: String?, inList: Boolean): JSONObject =
        JSONObject().put("_id", id).put("type", type).put("name", name)
            .put("poster", poster ?: "").put("posterShape", "poster")
            .put("removed", !inList).put("temp", false)
            .put("state", JSONObject().put("lastWatched", "").put("timeOffset", 0))
}


/** Automatic watch history for ZenStream: records every title the user starts watching. */
object WatchHistory {
    private const val PREFS = "zen_history"
    private const val KEY = "history"
    private const val MAX = 500

    fun getAll(context: Context): List<JSONObject> = runCatching {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]")!!
        val array = org.json.JSONArray(json)
        (0 until array.length()).map { array.getJSONObject(it) }
    }.getOrElse { emptyList() }

    fun record(context: Context, id: String, type: String, name: String, poster: String?, videoId: String = id) {
        val existing = getAll(context).filter { it.optString("_id") != id }
        val entry = JSONObject()
            .put("_id", id).put("type", type).put("name", name)
            .put("poster", poster ?: "").put("posterShape", "poster")
            .put("removed", false).put("temp", false)
            .put("state", JSONObject()
                .put("lastWatched", System.currentTimeMillis().toString())
                .put("timeOffset", 0).put("video_id", videoId))
        val updated = org.json.JSONArray()
        updated.put(entry)
        existing.take(MAX - 1).forEach(updated::put)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, updated.toString()).apply()
    }

    fun updateOffset(context: Context, id: String, videoId: String, offset: Long, duration: Long) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = getAll(context)
        val entry = existing.firstOrNull { it.optString("_id") == id } ?: return
        val state = entry.optJSONObject("state") ?: JSONObject()
        state.put("timeOffset", offset).put("duration", duration).put("video_id", videoId)
        entry.put("state", state)
        val updated = org.json.JSONArray()
        existing.forEach(updated::put)
        prefs.edit().putString(KEY, updated.toString()).apply()
    }
}


