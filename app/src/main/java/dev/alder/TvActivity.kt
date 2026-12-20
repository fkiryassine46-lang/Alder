package dev.alder

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

class TvActivity : Screen() {

    enum class ContentType { LIVE, VOD, SERIES }

    private lateinit var root: FrameLayout
    private var currentType = ContentType.LIVE
    private var categories: List<XtreamApi.Category> = emptyList()
    private var selectedCat: XtreamApi.Category? = null
    private var catLayout: LinearLayout? = null
    private var chanLayout: LinearLayout? = null
    private val imgCache = ConcurrentHashMap<String, Bitmap>()
    private val FAV_ID = "__fav__"
    private val FAV_CAT = XtreamApi.Category(FAV_ID, "⭐ Favoris")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this); root.setBackgroundColor(Color.BLACK); setContentView(root)
        val prov = XtreamApi.provider(this)
        if (prov == null) showSetup() else showTypePicker(prov)
    }

    // ── Setup ─────────────────────────────────────────────────────────────────

    private fun showSetup() {
        root.removeAllViews()
        val nameF = field(getString(R.string.iptv_name))
        val urlF  = field(getString(R.string.iptv_url)).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
        val userF = field(getString(R.string.iptv_username))
        val passF = field(getString(R.string.iptv_password)).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val status = text("", 14f, color = 0xFFFF6B6B.toInt())

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xFF111122.toInt()); cornerRadius = dp(16).toFloat() }
            setPadding(dp(36), dp(36), dp(36), dp(36))
            addView(text(getString(R.string.iptv_setup_title), 22f, bold = true, color = 0xFFFFFFFF.toInt()),
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(24) })
            for ((lbl, fld) in listOf(getString(R.string.iptv_name) to nameF,
                getString(R.string.iptv_url) to urlF,
                getString(R.string.iptv_username) to userF,
                getString(R.string.iptv_password) to passF)) {
                addView(text(lbl, 12f, color = 0xFF8888AA.toInt()),
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
                addView(fld, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            }
            addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            addView(connectBtn(nameF, urlF, userF, passF, status),
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(20); gravity = Gravity.CENTER_HORIZONTAL })
        }
        root.addView(card, FrameLayout.LayoutParams(dp(460), -2, Gravity.CENTER))
        nameF.post {
            nameF.requestFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(nameF, InputMethodManager.SHOW_FORCED)
        }
    }

    private fun field(hint: String) = EditText(this).apply {
        this.hint = hint; setHintTextColor(0xFF555577.toInt()); setTextColor(0xFFFFFFFF.toInt())
        background = GradientDrawable().apply { setColor(0xFF1A1A30.toInt()); cornerRadius = dp(8).toFloat() }
        setPadding(dp(14), dp(12), dp(14), dp(12)); textSize = 15f
        isFocusable = true; isFocusableInTouchMode = true; setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT
        setOnFocusChangeListener { _, focused ->
            background = GradientDrawable().apply {
                setColor(if (focused) 0xFF22223A.toInt() else 0xFF1A1A30.toInt())
                cornerRadius = dp(8).toFloat()
                if (focused) setStroke(dp(1), 0xFF1DB954.toInt())
            }
        }
    }

    private fun connectBtn(nF: EditText, uF: EditText, usF: EditText, pF: EditText, st: TextView) =
        text(getString(R.string.iptv_connect), 15f, bold = true, color = Color.BLACK).apply {
            background = GradientDrawable().apply { setColor(0xFF1DB954.toInt()); cornerRadius = dp(8).toFloat() }
            setPadding(dp(36), dp(14), dp(36), dp(14)); gravity = Gravity.CENTER
            isFocusable = true; isClickable = true
            setOnClickListener {
                val name = nF.text.toString().trim(); val url = uF.text.toString().trim()
                val user = usF.text.toString().trim(); val pass = pF.text.toString().trim()
                if (name.isEmpty() || url.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                    st.text = getString(R.string.iptv_fill_all); return@setOnClickListener
                }
                st.text = getString(R.string.iptv_connecting); isEnabled = false
                val prov = XtreamApi.Provider(name, url, user, pass)
                Thread {
                    val ok = XtreamApi.test(prov)
                    main.post { if (ok) { XtreamApi.save(this@TvActivity, prov); showTypePicker(prov) }
                    else { st.text = getString(R.string.iptv_error_conn); isEnabled = true } }
                }.start()
            }
        }

    // ── Type Picker ───────────────────────────────────────────────────────────

    private fun showTypePicker(prov: XtreamApi.Provider) {
        root.removeAllViews()
        val expiry = text("", 13f, color = 0xFF55AA55.toInt()).apply { gravity = Gravity.CENTER }
        Thread { val e = XtreamApi.expirationDate(prov); main.post { expiry.text = e ?: "" } }.start()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(text(prov.name, 22f, bold = true, color = 0xFFFFFFFF.toInt()),
                LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(6); gravity = Gravity.CENTER_HORIZONTAL })
            addView(expiry, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(36); gravity = Gravity.CENTER_HORIZONTAL })
            addView(LinearLayout(this@TvActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
                addView(typeCard("Live TV", "▶", ContentType.LIVE, prov))
                addView(typeCard("Films",   "▤", ContentType.VOD,    prov))
                addView(typeCard("Séries",  "⊞", ContentType.SERIES, prov))
            })
            addView(text("Changer de fournisseur", 12f, color = 0xFF555577.toInt()).apply {
                gravity = Gravity.CENTER; setPadding(dp(16), dp(10), dp(16), dp(10)); isFocusable = true
                setOnFocusChangeListener { _, f -> setTextColor(if (f) 0xFF1DB954.toInt() else 0xFF555577.toInt()) }
                setOnClickListener { XtreamApi.clear(this@TvActivity); showSetup() }
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(32); gravity = Gravity.CENTER_HORIZONTAL })
        }
        root.addView(container, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
    }

    private fun typeCard(label: String, icon: String, type: ContentType, prov: XtreamApi.Provider): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            isFocusable = true; isClickable = true
            val sz = dp(160); val mg = dp(14)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply { setMargins(mg, 0, mg, 0) }
            background = GradientDrawable().apply { setColor(0xFF111130.toInt()); cornerRadius = dp(16).toFloat() }
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(text(icon, 32f, color = 0xFF1DB954.toInt()),
                LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(14); gravity = Gravity.CENTER_HORIZONTAL })
            addView(text(label, 15f, bold = true, color = 0xFFFFFFFF.toInt()),
                LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
            setOnFocusChangeListener { _, focused ->
                background = GradientDrawable().apply {
                    setColor(if (focused) 0xFF1A1A40.toInt() else 0xFF111130.toInt())
                    cornerRadius = dp(16).toFloat()
                    if (focused) setStroke(dp(2), 0xFF1DB954.toInt())
                }
            }
            setOnClickListener { showMain(type, prov) }
        }

    // ── Main two-panel ────────────────────────────────────────────────────────

    private fun showMain(type: ContentType, prov: XtreamApi.Provider) {
        currentType = type; imgCache.clear(); root.removeAllViews()
        val expTv = text("", 12f, color = 0xFF55AA55.toInt())
        Thread { val e = XtreamApi.expirationDate(prov); main.post { expTv.text = e ?: "" } }.start()
        val typeLabel = when (type) { ContentType.LIVE -> "Live TV"; ContentType.VOD -> "Films"; ContentType.SERIES -> "Séries" }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setBackgroundColor(0xFF08080F.toInt())
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(10))
            addView(text("← $typeLabel", 15f, bold = true, color = 0xFFFFFFFF.toInt()).apply {
                isFocusable = true; setPadding(0, 0, dp(16), 0)
                setOnFocusChangeListener { _, f -> setTextColor(if (f) 0xFF1DB954.toInt() else 0xFFFFFFFF.toInt()) }
                setOnClickListener { showTypePicker(prov) }
            })
            addView(View(this@TvActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(expTv)
        }

        catLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chanLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val catScroll = ScrollView(this).apply { setBackgroundColor(0xFF0A0A14.toInt()); addView(catLayout) }
        val chanScroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(chanLayout) }

        val loading = text(getString(R.string.iptv_loading), 15f, color = 0xFF666688.toInt()).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(40), 0, 0)
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(topBar, LinearLayout.LayoutParams(-1, -2))
            addView(loading, LinearLayout.LayoutParams(-1, -2))
            addView(LinearLayout(this@TvActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(catScroll, LinearLayout.LayoutParams(dp(220), -1))
                addView(View(this@TvActivity).apply { setBackgroundColor(0xFF222233.toInt()) }, LinearLayout.LayoutParams(dp(1), -1))
                addView(chanScroll, LinearLayout.LayoutParams(0, -1, 1f))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        }, FrameLayout.LayoutParams(-1, -1))

        Thread {
            val cats = when (type) { ContentType.LIVE -> XtreamApi.categories(prov); ContentType.VOD -> XtreamApi.vodCategories(prov); ContentType.SERIES -> XtreamApi.seriesCategories(prov) }
            main.post {
                loading.visibility = View.GONE; categories = cats
                if (cats.isEmpty()) { loading.text = getString(R.string.iptv_no_categories); loading.visibility = View.VISIBLE; return@post }
                val displayCats = if (type == ContentType.LIVE) listOf(FAV_CAT) + cats else cats
                displayCats.forEach { catLayout?.addView(catRow(it, prov)) }
                selectCat(displayCats.first(), prov)
            }
        }.start()
    }

    private fun catRow(cat: XtreamApi.Category, prov: XtreamApi.Provider): View =
        text(cat.name, 14f, color = 0xFFCCCCDD.toInt()).apply {
            setPadding(dp(16), dp(13), dp(16), dp(13)); isFocusable = true
            setOnClickListener { selectCat(cat, prov) }
            setOnFocusChangeListener { _, f ->
                setTextColor(if (f || cat.id == selectedCat?.id) 0xFF1DB954.toInt() else 0xFFCCCCDD.toInt())
                setBackgroundColor(if (f) 0xFF161628.toInt() else Color.TRANSPARENT)
            }
        }

    private fun selectCat(cat: XtreamApi.Category, prov: XtreamApi.Provider) {
        selectedCat = cat
        catLayout?.let { cl ->
            val dc = if (currentType == ContentType.LIVE) listOf(FAV_CAT) + categories else categories
            dc.forEachIndexed { i, c -> (cl.getChildAt(i) as? TextView)?.setTextColor(if (c.id == cat.id) 0xFF1DB954.toInt() else 0xFFCCCCDD.toInt()) }
        }
        chanLayout?.removeAllViews()
        chanLayout?.addView(text(getString(R.string.iptv_loading), 14f, color = 0xFF555566.toInt()).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) })

        if (cat.id == FAV_ID) {
            val favs = XtreamApi.getFavoriteChannels(this)
            chanLayout?.removeAllViews()
            if (favs.isEmpty()) chanLayout?.addView(msgView("Pas encore de favoris\nAppui long sur une chaîne pour l'ajouter"))
            else favs.forEach { chanLayout?.addView(chanRow(it, prov, true)) }
            return
        }
        Thread {
            when (currentType) {
                ContentType.LIVE -> {
                    val chans = XtreamApi.channels(prov, cat.id)
                    val favIds = XtreamApi.getFavoriteChannels(this).map { it.id }.toSet()
                    main.post { chanLayout?.removeAllViews(); if (chans.isEmpty()) chanLayout?.addView(msgView()) else chans.forEach { chanLayout?.addView(chanRow(it, prov, favIds.contains(it.id))) } }
                }
                ContentType.VOD -> {
                    val vods = XtreamApi.vodStreams(prov, cat.id)
                    main.post { chanLayout?.removeAllViews(); if (vods.isEmpty()) chanLayout?.addView(msgView()) else vods.forEach { chanLayout?.addView(vodRow(it, prov)) } }
                }
                ContentType.SERIES -> {
                    val series = XtreamApi.seriesList(prov, cat.id)
                    main.post { chanLayout?.removeAllViews(); if (series.isEmpty()) chanLayout?.addView(msgView()) else series.forEach { chanLayout?.addView(seriesRow(it, prov)) } }
                }
            }
        }.start()
    }

    // ── Content rows ──────────────────────────────────────────────────────────

    private fun chanRow(ch: XtreamApi.Channel, prov: XtreamApi.Provider, isFav: Boolean): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(16), dp(10)); isFocusable = true; isLongClickable = true
            val logo = ImageView(this@TvActivity).apply { scaleType = ImageView.ScaleType.FIT_CENTER; isFocusable = false }
            addView(logo, LinearLayout.LayoutParams(dp(44), dp(28)).apply { rightMargin = dp(10) })
            addView(text(ch.name, 14f, color = 0xFFEEEEFF.toInt()).apply { isFocusable = false }, LinearLayout.LayoutParams(0, -2, 1f))
            if (isFav) addView(text("★", 14f, color = 0xFFFFD700.toInt()))
            loadImage(ch.icon, logo)
            setOnFocusChangeListener { _, f -> setBackgroundColor(if (f) 0xFF1A253A.toInt() else Color.TRANSPARENT) }
            setOnClickListener { play(XtreamApi.streamUrl(prov, ch), ch.name, "iptv:${ch.id}", "live") }
            setOnLongClickListener { showFavDialog(ch, prov); true }
        }

    private fun vodRow(v: XtreamApi.VodContent, prov: XtreamApi.Provider): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(16), dp(10)); isFocusable = true
            val logo = ImageView(this@TvActivity).apply { scaleType = ImageView.ScaleType.FIT_CENTER; isFocusable = false }
            addView(logo, LinearLayout.LayoutParams(dp(44), dp(28)).apply { rightMargin = dp(10) })
            addView(text(v.name, 14f, color = 0xFFEEEEFF.toInt()).apply { isFocusable = false }, LinearLayout.LayoutParams(0, -2, 1f))
            loadImage(v.icon, logo)
            setOnFocusChangeListener { _, f -> setBackgroundColor(if (f) 0xFF1A253A.toInt() else Color.TRANSPARENT) }
            setOnClickListener { play(XtreamApi.vodUrl(prov, v), v.name, "iptv_vod:${v.id}", "movie") }
        }

    private fun seriesRow(s: XtreamApi.SeriesInfo, prov: XtreamApi.Provider): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(16), dp(10)); isFocusable = true
            val logo = ImageView(this@TvActivity).apply { scaleType = ImageView.ScaleType.FIT_CENTER; isFocusable = false }
            addView(logo, LinearLayout.LayoutParams(dp(44), dp(28)).apply { rightMargin = dp(10) })
            addView(text(s.name, 14f, color = 0xFFEEEEFF.toInt()).apply { isFocusable = false }, LinearLayout.LayoutParams(0, -2, 1f))
            loadImage(s.icon, logo)
            setOnFocusChangeListener { _, f -> setBackgroundColor(if (f) 0xFF1A253A.toInt() else Color.TRANSPARENT) }
            setOnClickListener { showEpisodes(s, prov) }
        }

    private fun showEpisodes(s: XtreamApi.SeriesInfo, prov: XtreamApi.Provider) {
        chanLayout?.removeAllViews()
        chanLayout?.addView(text(getString(R.string.iptv_loading), 14f, color = 0xFF555566.toInt()).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) })
        Thread {
            val eps = XtreamApi.episodes(prov, s.id)
            main.post {
                chanLayout?.removeAllViews()
                if (eps.isEmpty()) { chanLayout?.addView(msgView()); return@post }
                chanLayout?.addView(text("← ${s.name}", 13f, color = 0xFF888899.toInt()).apply {
                    setPadding(dp(16), dp(10), dp(16), dp(10)); isFocusable = true
                    setOnFocusChangeListener { _, f -> setTextColor(if (f) 0xFFFFFFFF.toInt() else 0xFF888899.toInt()) }
                    setOnClickListener { selectedCat?.let { selectCat(it, prov) } }
                })
                eps.forEach { ep ->
                    chanLayout?.addView(text("S${ep.seasonNum}E${ep.epNum} – ${ep.title}", 14f, color = 0xFFEEEEFF.toInt()).apply {
                        setPadding(dp(16), dp(13), dp(16), dp(13)); isFocusable = true
                        setOnFocusChangeListener { _, f -> setBackgroundColor(if (f) 0xFF1A253A.toInt() else Color.TRANSPARENT) }
                        setOnClickListener { play(XtreamApi.episodeUrl(prov, ep), "${s.name} S${ep.seasonNum}E${ep.epNum}", "ep:${ep.id}", "series") }
                    })
                }
            }
        }.start()
    }

    private fun msgView(msg: String = getString(R.string.iptv_no_channels)): View =
        text(msg, 14f, color = 0xFF555566.toInt()).apply { setPadding(dp(16), dp(20), dp(16), dp(16)) }

    // ── Favorites dialog ──────────────────────────────────────────────────────

    private fun showFavDialog(ch: XtreamApi.Channel, prov: XtreamApi.Provider) {
        val isFav = XtreamApi.isFavorite(this, ch.id)
        AlertDialog.Builder(this)
            .setTitle("Favoris")
            .setMessage(if (isFav) "Supprimer '${ch.name}' des favoris ?" else "Ajouter '${ch.name}' aux favoris ?")
            .setPositiveButton("Oui") { _, _ ->
                if (isFav) XtreamApi.removeFavorite(this, ch.id) else XtreamApi.addFavorite(this, ch)
                selectedCat?.let { selectCat(it, prov) }
            }.setNegativeButton("Non", null).show()
    }

    // ── Image loading ─────────────────────────────────────────────────────────

    private fun loadImage(url: String?, target: ImageView) {
        if (url.isNullOrEmpty()) return
        imgCache[url]?.let { target.setImageBitmap(it); return }
        Thread {
            try {
                val bmp = BitmapFactory.decodeStream(URL(url).openStream())
                if (bmp != null) { imgCache[url] = bmp; main.post { target.setImageBitmap(bmp) } }
            } catch (_: Exception) {}
        }.start()
    }

    // ── Playback ──────────────────────────────────────────────────────────────

    private fun play(url: String, name: String, id: String, type: String) {
        val src = JSONArray().put(JSONObject().put("url", url).put("name", name).put("description", "IPTV").put("size", 0))
        startActivity(Intent(this, PlayerActivity::class.java)
            .putExtra("type", type).putExtra("id", id).putExtra("videoId", id)
            .putExtra("name", name).putExtra("label", name).putExtra("sources", src.toString()))
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) { finish(); return true }
        return super.onKeyDown(keyCode, event)
    }
}
