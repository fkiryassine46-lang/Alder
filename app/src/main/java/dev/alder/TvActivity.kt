package dev.alder

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.graphics.PorterDuff
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.*
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class TvActivity : Screen() {
    private lateinit var root: FrameLayout
    private var currentType = ContentType.LIVE
    private var categories: List<XtreamApi.Category> = emptyList()
    private var selectedCat: XtreamApi.Category? = null
    private var catLayout: LinearLayout? = null
    private var chanLayout: LinearLayout? = null
    private val imgCache = ConcurrentHashMap<String, Bitmap>()
    private val imgExecutor = Executors.newFixedThreadPool(4)
    private val FAV_ID = "__fav__"
    private val FAV_CAT = XtreamApi.Category(FAV_ID, "\u2B50 Favoris")
    private val HIST_ID = "__hist__"
    private val HIST_CAT = XtreamApi.Category(HIST_ID, "\u231A History")
    private val ALL_ID = "__all__"
    private val ALL_CAT = XtreamApi.Category(ALL_ID, "All")
    private var exoPlayer: ExoPlayer? = null
    private var backTarget: (() -> Unit)? = null
    private var currentUrl: String? = null
    private var fullscreenContainer: FrameLayout? = null
    private var fullscreenPlayerView: PlayerView? = null
    private var isFullscreen = false
    private var customKeyboard: LinearLayout? = null
    private var kbEditText: EditText? = null
    private var suppressKeyboard = false
    private var capsLock = false
    private var inlinePlayerView: PlayerView? = null
    private var epgPanel: LinearLayout? = null
    private var epgChannelLabel: TextView? = null
    private var epgProgramList: LinearLayout? = null
    private var playerPanel: FrameLayout? = null
    private var infoBarView: View? = null
    private var infoBarHideRunnable: Runnable? = null
    private var fsChannelName: String? = null
    private var fsChannelIcon: String? = null
    private var fsChannelId: String? = null
    private var fsProv: XtreamApi.Provider? = null
    private var currentChannelList: List<XtreamApi.Channel> = emptyList()
    private var currentChannelIndex: Int = -1
    private var isMacMode = false
    private var isBlocked = false
    private var macTimer: java.util.Timer? = null
    private fun startMacTimer() {
        macTimer?.cancel()
        if (!isMacMode) return
        macTimer = java.util.Timer()
        macTimer!!.scheduleAtFixedRate(object : java.util.TimerTask() {
            override fun run() {
                val rawId = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "000000000000"
                try {
                    val conn = java.net.URL("https://zenstream.tech/api/mac/$rawId").openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 5000; conn.readTimeout = 5000
                    val code = conn.responseCode
                    if ((code == 403 || code == 404) && !isBlocked) {
                        val msg = if (code == 403) "Abonnement inactif.\nContactez votre administrateur." else "Appareil non trouve.\nContactez votre administrateur."
                        runOnUiThread { if (!isDestroyed && !isFinishing) { isBlocked = true; releasePlayer(); root.removeAllViews(); showBlockedScreen(msg) } }
                    }
                } catch (e: Exception) { }
            }
        }, 10_000L, 10_000L)
    }
    private fun stopMacTimer() { macTimer?.cancel(); macTimer = null }
    enum class ContentType { LIVE, VOD, SERIES }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemUI()
        root = FrameLayout(this)
        root.setBackgroundColor(0xFF000000.toInt())
        setContentView(root)
        val prov = XtreamApi.provider(this)
        if (prov == null) {
            showConnectionTypePicker()
        } else {
            isMacMode = getSharedPreferences("zen_iptv", MODE_PRIVATE).getBoolean("zen_mac_mode", false)
            checkMacAndStart(); startMacTimer()
        }
    }

    private fun checkMacAndStart() {
        val rawId = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "000000000000"
        root.removeAllViews()
        root.addView(ImageView(this).apply { setImageResource(R.drawable.iptv_bg); scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(-1, -1))
        root.addView(text("Vérification...", 16f, color = 0xFFFFFFFF.toInt()), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        Thread {
            try {
                val url = java.net.URL("https://zenstream.tech/api/mac/$rawId")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                when (conn.responseCode) {
                    200 -> {
                        val body = conn.inputStream.bufferedReader().readText()
                        val obj = org.json.JSONObject(body)
                        val newProv = XtreamApi.Provider(obj.optString("name", "ZenStream"), obj.optString("xtream_url", ""), obj.optString("xtream_user", ""), obj.optString("xtream_pass", ""))
                        XtreamApi.save(this, newProv)
                        main.post { showTypePicker(newProv) }
                    }
                    403 -> main.post { XtreamApi.clear(this@TvActivity); showBlockedScreen("Abonnement inactif.\nContactez votre administrateur.") }
                    404 -> {
                        if (isMacMode) {
                            runOnUiThread { if (!isDestroyed && !isFinishing) { isBlocked = true; XtreamApi.clear(this@TvActivity); releasePlayer(); root.removeAllViews(); showBlockedScreen("Appareil non trouve.\nContactez votre administrateur.") } }
                        } else {
                            val locProv = XtreamApi.provider(this)
                            main.post { if (locProv != null) showTypePicker(locProv) else showConnectionTypePicker() }
                        }
                    }
                    else -> {
                        val prov = XtreamApi.provider(this)
                        main.post { if (prov != null) showTypePicker(prov) else showConnectionTypePicker() }
                    }
                }
            } catch (e: Exception) {
                val prov = XtreamApi.provider(this)
                main.post { if (prov != null) showTypePicker(prov) else showConnectionTypePicker() }
            }
        }.start()
    }

    private fun showBlockedScreen(msg: String) {
        root.removeAllViews()
        root.addView(ImageView(this).apply { setImageResource(R.drawable.iptv_bg); scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply { setBackgroundColor(0x88000000.toInt()) }, FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(text("\uD83D\uDEAB", 48f), LinearLayout.LayoutParams(-2, -2).also { it.bottomMargin = dp(16) })
            addView(text(msg, 16f, color = 0xFFFF6B6B.toInt()).apply { gravity = Gravity.CENTER; textAlignment = android.widget.TextView.TEXT_ALIGNMENT_CENTER }, LinearLayout.LayoutParams(-2, -2).also { it.bottomMargin = dp(32) })
            val btn = text("\uD83D\uDD04 Réessayer", 14f, bold = true, color = 0xFF000000.toInt())
            btn.background = GradientDrawable().also { it.setColor(0xFF1DB954.toInt()); it.setCornerRadius(dp(8).toFloat()) }
            btn.setPadding(dp(32), dp(12), dp(32), dp(12)); btn.isFocusable = true; btn.isClickable = true
            btn.setOnClickListener { isBlocked = false; checkMacAndStart() }
            addView(btn)
        }
        root.addView(col, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
    }

    private fun showConnectionTypePicker() {
        root.removeAllViews()
        root.addView(ImageView(this).apply { setImageResource(R.drawable.iptv_bg); scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply { setBackgroundColor(0x18000000.toInt()) }, FrameLayout.LayoutParams(-1, -1))
        fun connCard(label: String, icon: String, iconRes: Int? = null, action: () -> Unit): View {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                isFocusable = true; isClickable = true
                layoutParams = LinearLayout.LayoutParams(dp(260), dp(260)).also { it.setMargins(dp(18), 0, dp(18), 0) }
                fun applyBg(f: Boolean) { background = GradientDrawable().also { it.setColor(if (f) 0xCC333355.toInt() else 0xCC1A1A33.toInt()); it.setCornerRadius(dp(20).toFloat()); it.setStroke(dp(2), if (f) 0xFFFFFFFF.toInt() else 0x44FFFFFF.toInt()) }; scaleX = if (f) 1.04f else 1f; scaleY = if (f) 1.04f else 1f }
                applyBg(false); setPadding(dp(20), dp(20), dp(20), dp(20))
                if (iconRes != null) { addView(ImageView(this@TvActivity).apply { setImageResource(iconRes); layoutParams = LinearLayout.LayoutParams(dp(80), dp(80)).also { it.bottomMargin = dp(16) } }) } else { addView(TextView(this@TvActivity).apply { text = icon; textSize = 56f; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = dp(16) } }) }
                addView(text(label, 17f, bold = true).apply { gravity = Gravity.CENTER; textAlignment = android.widget.TextView.TEXT_ALIGNMENT_CENTER })
                setOnFocusChangeListener { _, f -> applyBg(f) }
                setOnClickListener { action() }
            }
            return card
        }
        val btns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            addView(connCard("XTREAM\nAPI", "", iconRes = R.drawable.ic_key_modern) { showSetup() })
            addView(connCard("CONNEXION\nMAC", "", iconRes = R.drawable.ic_tv_modern) { showMacConnect() })
        }
        root.addView(btns, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        val titleTv = text("Choisir le mode de connexion", 20f, bold = true)
        root.addView(titleTv, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER or Gravity.TOP).also { it.topMargin = dp(80) })
    }

    private fun showMacConnect() {
        root.removeAllViews()
        root.addView(ImageView(this).apply { setImageResource(R.drawable.iptv_bg); scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply { setBackgroundColor(0x18000000.toInt()) }, FrameLayout.LayoutParams(-1, -1))
        val rawId = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "000000000000"
        val deviceId = rawId.take(12).uppercase().chunked(2).joinToString(":")
        val status = text("", 14f, color = 0xFFFF6B6B.toInt())
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().also { it.setColor(0xFF111122.toInt()); it.setCornerRadius(dp(16).toFloat()) }
            setPadding(dp(36), dp(36), dp(36), dp(36))
            addView(ImageView(this@TvActivity).apply { setImageResource(R.drawable.ic_tv_modern); layoutParams = LinearLayout.LayoutParams(dp(80), dp(80)).also { it.bottomMargin = dp(12) } })
            addView(text("Connexion par ID Appareil", 20f, bold = true).apply { gravity = Gravity.CENTER; textAlignment = android.widget.TextView.TEXT_ALIGNMENT_CENTER }, LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = dp(24) })
            addView(text("Votre ID Appareil :", 12f, color = 0xFF8888AA.toInt()), LinearLayout.LayoutParams(-1, -2))
            addView(TextView(this@TvActivity).apply {
                text = deviceId; textSize = 18f; setTextColor(0xFF00E5C8.toInt())
                typeface = android.graphics.Typeface.MONOSPACE; gravity = Gravity.CENTER
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = GradientDrawable().also { it.setColor(0xFF0A0A20.toInt()); it.setCornerRadius(dp(10).toFloat()); it.setStroke(dp(1), 0x4400E5C8.toInt()) }
                isLongClickable = true; setOnLongClickListener { val cb = getSystemService(android.content.ClipboardManager::class.java); cb?.setPrimaryClip(android.content.ClipData.newPlainText("ID", deviceId)); status.text = "ID copié !"; status.setTextColor(0xFF55CC88.toInt()); true }
            }, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(6); it.bottomMargin = dp(20) })
            addView(text("Donnez cet ID à votre administrateur\npour activer votre abonnement.", 13f, color = 0xFF8888AA.toInt()).apply { gravity = Gravity.CENTER; textAlignment = android.widget.TextView.TEXT_ALIGNMENT_CENTER }, LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = dp(20) })
            addView(status, LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = dp(10) })
            val refreshBtn = text("Actualiser", 15f, bold = true, color = 0xFF000000.toInt())
            refreshBtn.background = GradientDrawable().also { it.setColor(0xFF1DB954.toInt()); it.setCornerRadius(dp(8).toFloat()) }
            refreshBtn.setPadding(dp(36), dp(14), dp(36), dp(14)); refreshBtn.gravity = Gravity.CENTER
            refreshBtn.isFocusable = true; refreshBtn.isClickable = true
            refreshBtn.setOnFocusChangeListener { _, focused -> refreshBtn.background = GradientDrawable().also { it.setColor(if (focused) 0xFF8B5CF6.toInt() else 0xFF1DB954.toInt()); it.setCornerRadius(dp(8).toFloat()) } }
            refreshBtn.setOnClickListener {
                status.text = "Connexion en cours..."; status.setTextColor(0xFFFFAA44.toInt()); refreshBtn.isEnabled = false
                Thread {
                    try {
                        val url = java.net.URL("https://zenstream.tech/api/mac/$rawId")
                        val conn = url.openConnection() as java.net.HttpURLConnection
                        conn.connectTimeout = 8000; conn.readTimeout = 8000
                        val code = conn.responseCode
                        if (code == 200) {
                            val body = conn.inputStream.bufferedReader().readText()
                            val json = org.json.JSONObject(body)
                            val prov = XtreamApi.Provider(json.optString("name", "ZenStream"), json.getString("xtream_url"), json.getString("xtream_user"), json.getString("xtream_pass"))
                            XtreamApi.save(this@TvActivity, prov)
                            getSharedPreferences("zen_iptv", MODE_PRIVATE).edit().putBoolean("zen_mac_mode", true).apply()
                            main.post { showTypePicker(prov) }
                        } else if (code == 404) {
                            main.post { status.text = "ID non trouvé. Contactez votre admin."; status.setTextColor(0xFFFF6B6B.toInt()); refreshBtn.isEnabled = true }
                        } else if (code == 403) {
                            main.post { status.text = "Abonnement inactif. Contactez votre admin."; status.setTextColor(0xFFFF6B6B.toInt()); refreshBtn.isEnabled = true }
                        } else {
                            main.post { status.text = "Erreur serveur ($code). Réessayez."; status.setTextColor(0xFFFF6B6B.toInt()); refreshBtn.isEnabled = true }
                        }
                    } catch (e: Exception) {
                        main.post { status.text = "Pas de connexion Internet."; status.setTextColor(0xFFFF6B6B.toInt()); refreshBtn.isEnabled = true }
                    }
                }.start()
            }
            addView(refreshBtn, LinearLayout.LayoutParams(-2, -2).also { it.gravity = Gravity.CENTER_HORIZONTAL; it.topMargin = dp(6) })
        }
        root.addView(card, FrameLayout.LayoutParams(dp(500), -2, Gravity.CENTER))
        backTarget = { showConnectionTypePicker() }
    }

    private fun showSetup(prefill: XtreamApi.Provider? = null) {
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        root.removeAllViews()
        root.addView(ImageView(this).apply { setImageResource(R.drawable.iptv_bg); scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply { setBackgroundColor(0x18000000.toInt()) }, FrameLayout.LayoutParams(-1, -1))
        val nameF = field(getString(R.string.iptv_name))
        val urlF  = field(getString(R.string.iptv_url)).apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI }
        val userF = field(getString(R.string.iptv_username))
        val passF = field(getString(R.string.iptv_password)).apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD }
        if (prefill != null) { nameF.setText(prefill.name); urlF.setText(prefill.url); userF.setText(prefill.username); passF.setText(prefill.password) }
        var passVisible = false
        val eyeBtn = TextView(this).apply {
            text = "\u25CF"; setTextColor(0xFF888888.toInt()); textSize = 20f; gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(12))
            isFocusable = true; isFocusableInTouchMode = false
            background = GradientDrawable().also { it.setColor(0xFF1A1A30.toInt()); it.setCornerRadius(dp(8).toFloat()) }
            setOnFocusChangeListener { _, focused -> background = GradientDrawable().also { it.setColor(if (focused) 0xFF22223A.toInt() else 0xFF1A1A30.toInt()); it.setCornerRadius(dp(8).toFloat()); if (focused) it.setStroke(dp(1), 0xFF1DB954.toInt()) } }
            setOnKeyListener { _, kc, ev -> if ((kc == KeyEvent.KEYCODE_DPAD_CENTER || kc == KeyEvent.KEYCODE_ENTER) && ev.action == KeyEvent.ACTION_UP) { passVisible = !passVisible; passF.transformationMethod = if (passVisible) null else android.text.method.PasswordTransformationMethod.getInstance(); setTextColor(if (passVisible) 0xFF1DB954.toInt() else 0xFF888888.toInt()); val sel = passF.selectionEnd; if (sel >= 0 && sel <= (passF.text?.length ?: 0)) passF.setSelection(sel); true } else false }
        }
        val passRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(passF, LinearLayout.LayoutParams(0, -2, 1f))
            addView(eyeBtn, LinearLayout.LayoutParams(-2, -2).also { it.marginStart = dp(6) })
        }
        val status = text("", 14f, color = 0xFFFF6B6B.toInt())
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().also { it.setColor(0xFF111122.toInt()); it.setCornerRadius(dp(16).toFloat()) }
            setPadding(dp(36), dp(36), dp(36), dp(36))
            addView(LinearLayout(this@TvActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@TvActivity).apply { text = "\uD83D\uDD11"; textSize = 28f; setPadding(0, 0, dp(12), 0) })
                addView(text(getString(R.string.iptv_setup_title), 22f, bold = true))
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(24) })
            for ((lbl, fld) in listOf(getString(R.string.iptv_name) to nameF, getString(R.string.iptv_url) to urlF, getString(R.string.iptv_username) to userF, getString(R.string.iptv_password) to passRow)) {
                addView(text(lbl, 12f, color = 0xFF8888AA.toInt()), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
                addView(fld, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            }
            addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            addView(connectBtn(nameF, urlF, userF, passF, status), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(20); gravity = Gravity.CENTER_HORIZONTAL })
        }
        root.addView(card, FrameLayout.LayoutParams(dp(460), -2, Gravity.CENTER))
        nameF.post { nameF.requestFocus(); showCustomKeyboard(nameF) }
    }

    private fun field(hint: String): EditText {
        val et = EditText(this)
        et.hint = hint; et.setHintTextColor(0xFFAAAAAA.toInt()); et.setTextColor(0xFFFFFFFF.toInt())
        et.background = GradientDrawable().also { it.setColor(0xFF1A1A30.toInt()); it.setCornerRadius(dp(8).toFloat()) }
        et.setPadding(dp(14), dp(12), dp(14), dp(12)); et.textSize = 15f
        et.isFocusable = true; et.isFocusableInTouchMode = true; et.setSingleLine()
        et.setShowSoftInputOnFocus(false); et.setRawInputType(0); et.inputType = android.text.InputType.TYPE_CLASS_TEXT
        et.setOnFocusChangeListener { _, focused -> et.background = GradientDrawable().also { it.setColor(if (focused) 0xFF22223A.toInt() else 0xFF1A1A30.toInt()); it.setCornerRadius(dp(8).toFloat()); if (focused) it.setStroke(dp(1), 0xFF1DB954.toInt()) } }
        et.setOnClickListener { showCustomKeyboard(et) }
        et.setOnKeyListener { _, kc, ev -> if ((kc == KeyEvent.KEYCODE_DPAD_CENTER || kc == KeyEvent.KEYCODE_ENTER) && ev.action == KeyEvent.ACTION_UP) { showCustomKeyboard(et); true } else false }
        return et
    }

    private fun connectBtn(nF: EditText, uF: EditText, usF: EditText, pF: EditText, st: TextView): TextView {
        val btn = text(getString(R.string.iptv_connect), 15f, bold = true, color = 0xFF000000.toInt())
        btn.background = GradientDrawable().also { it.setColor(0xFF1DB954.toInt()); it.setCornerRadius(dp(8).toFloat()) }
        btn.setPadding(dp(36), dp(14), dp(36), dp(14)); btn.gravity = Gravity.CENTER
        btn.isFocusable = true; btn.isClickable = true
        btn.setOnFocusChangeListener { _, focused -> btn.background = GradientDrawable().also { it.setColor(if (focused) 0xFF8B5CF6.toInt() else 0xFF1DB954.toInt()); it.setCornerRadius(dp(8).toFloat()) } }
        btn.setOnClickListener {
            val name = nF.text.toString().trim(); val url = uF.text.toString().trim()
            val user = usF.text.toString().trim(); val pass = pF.text.toString().trim()
            if (name.isEmpty() || url.isEmpty() || user.isEmpty() || pass.isEmpty()) { st.text = getString(R.string.iptv_fill_all); return@setOnClickListener }
            st.text = getString(R.string.iptv_connecting); btn.isEnabled = false
            val prov = XtreamApi.Provider(name, url, user, pass)
            Thread { val ok = XtreamApi.test(prov); main.post { if (ok) { XtreamApi.save(this, prov); showTypePicker(prov) } else { st.text = getString(R.string.iptv_error_conn); btn.isEnabled = true } } }.start()
        }
        return btn
    }

    fun showTypePicker(prov: XtreamApi.Provider) {
        releasePlayer(); hideCustomKeyboard()
        root.removeAllViews(); backTarget = null
        root.addView(ImageView(this).apply { setImageResource(R.drawable.iptv_bg); scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply { setBackgroundColor(0x18000000.toInt()) }, FrameLayout.LayoutParams(-1, -1))
        val expiry = text("", 13f, color = 0xFF55CC88.toInt())
        Thread { val e = XtreamApi.expirationDate(prov); main.post { expiry.text = e ?: "" } }.start()
        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(20), dp(24), dp(20))
            addView(text(prov.username, 16f, bold = true)); addView(expiry)
        }
        root.addView(infoCol, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.TOP))
        val btns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            addView(typeCard("TÉLÉVISION\nEN DIRECT", R.drawable.ic_iptv_live, ContentType.LIVE, prov))
            addView(typeCard("FILMS", R.drawable.ic_iptv_vod, ContentType.VOD, prov))
            addView(typeCard("SÉRIES", R.drawable.ic_iptv_series, ContentType.SERIES, prov))
        }
        root.addView(btns, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        val bottomLeft = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), 0, 0, dp(24))
            fun smallBtn(lbl: String, action: () -> Unit) = TextView(this@TvActivity).apply {
                text = lbl; textSize = 13f; setTextColor(0xFFFFFFFF.toInt()); isFocusable = true; isClickable = true
                setPadding(dp(20), dp(11), dp(20), dp(11))
                layoutParams = LinearLayout.LayoutParams(-2, -2).also { it.bottomMargin = dp(10) }
                fun applyBg(f: Boolean) { background = GradientDrawable().also { it.setColor(if (f) 0xFF8B5CF6.toInt() else 0xCC222244.toInt()); it.setCornerRadius(dp(10).toFloat()); it.setStroke(dp(1), if (f) 0xFFFFFFFF.toInt() else 0x33FFFFFF.toInt()) } }
                applyBg(false)
                setOnFocusChangeListener { _, f -> applyBg(f) }
                setOnClickListener { action() }
            }
            addView(smallBtn("Changer Playlist") { backTarget = { showTypePicker(prov) }; showSetup() })
            addView(smallBtn("Modifier Playlist") { backTarget = { showTypePicker(prov) }; showSetup(prov) })
        }
        root.addView(bottomLeft, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.BOTTOM))
        val rawId = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "000000000000"
        val macAddr = rawId.take(12).uppercase().chunked(2).joinToString(":")
        root.addView(text("ID: $macAddr", 13f, color = 0xFFFFFF00.toInt()).apply { setPadding(0, 0, dp(20), 0) }, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.TOP).also { it.topMargin = dp(20) })
        // Bouton Actualiser en bas à droite
        val refreshBtn = TextView(this).apply {
            text = "Actualiser"
            textSize = 13f
            setTextColor(0xFFFFFFFF.toInt())
            isFocusable = true; isClickable = true
            setPadding(dp(20), dp(11), dp(20), dp(11))
            fun applyBg(f: Boolean) { background = GradientDrawable().also { it.setColor(if (f) 0xFF8B5CF6.toInt() else 0xCC222244.toInt()); it.setCornerRadius(dp(10).toFloat()); it.setStroke(dp(1), if (f) 0xFFFFFFFF.toInt() else 0x33FFFFFF.toInt()) } }
            applyBg(false)
            setOnFocusChangeListener { _, f -> applyBg(f) }
            setOnClickListener {
                isEnabled = false; this.text = "..."
                Thread {
                    try {
                        val url = java.net.URL("https://zenstream.tech/api/mac/$rawId")
                        val conn = url.openConnection() as java.net.HttpURLConnection
                        conn.connectTimeout = 8000; conn.readTimeout = 8000
                        if (conn.responseCode == 200) {
                            val body = conn.inputStream.bufferedReader().readText()
                            val obj = org.json.JSONObject(body)
                            val newProv = XtreamApi.Provider(obj.optString("name", "ZenStream"), obj.getString("xtream_url"), obj.getString("xtream_user"), obj.getString("xtream_pass"))
                            XtreamApi.save(this@TvActivity, newProv)
                        } else if (conn.responseCode == 403) {
                            main.post { XtreamApi.clear(this@TvActivity); showBlockedScreen("Abonnement inactif.\nContactez votre administrateur.") }
                        } else if (conn.responseCode == 404) {
                            main.post { XtreamApi.clear(this@TvActivity); showBlockedScreen("Appareil non trouve.\nContactez votre administrateur.") }
                        } else {
                            main.post { this.text = "Actualiser"; isEnabled = true }
                        }
                    } catch (e: Exception) {
                        main.post { this.text = "Actualiser"; isEnabled = true }
                    }
                }.start()
            }
        }
        root.addView(refreshBtn, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.BOTTOM).also { it.bottomMargin = dp(24); it.rightMargin = dp(24) })
    }

    private fun typeCard(label: String, iconRes: Int, type: ContentType, prov: XtreamApi.Provider): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(dp(260), dp(260)).also { it.setMargins(dp(18), 0, dp(18), 0) }
            fun applyBg(f: Boolean) { background = GradientDrawable().also { it.setColor(if (f) 0xCC333355.toInt() else 0xCC1A1A33.toInt()); it.setCornerRadius(dp(20).toFloat()); it.setStroke(dp(2), if (f) 0xFFFFFFFF.toInt() else 0x44FFFFFF.toInt()) }; scaleX = if (f) 1.04f else 1f; scaleY = if (f) 1.04f else 1f }
            applyBg(false)
            setPadding(dp(20), dp(20), dp(20), dp(20))
            addView(ImageView(this@TvActivity).apply {
                setImageResource(iconRes); setColorFilter(0xFFFFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
                layoutParams = LinearLayout.LayoutParams(dp(100), dp(100)).also { it.gravity = Gravity.CENTER_HORIZONTAL; it.bottomMargin = dp(16) }
            })
            addView(text(label, 17f, bold = true).apply { gravity = Gravity.CENTER; textAlignment = TextView.TEXT_ALIGNMENT_CENTER })
            setOnFocusChangeListener { _, f -> applyBg(f) }
            setOnClickListener { if (getSharedPreferences("zen_iptv", MODE_PRIVATE).getBoolean("zen_mac_mode", false)) { val rid = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "000000000000"; Thread { try { val uc = java.net.URL("https://zenstream.tech/api/mac/$rid").openConnection() as java.net.HttpURLConnection; uc.connectTimeout = 5000; uc.readTimeout = 5000; when (uc.responseCode) { 200 -> { val o = org.json.JSONObject(uc.inputStream.bufferedReader().readText()); val np = XtreamApi.Provider(o.optString("name","ZenStream"),o.getString("xtream_url"),o.getString("xtream_user"),o.getString("xtream_pass")); XtreamApi.save(this@TvActivity,np); main.post { showMain(type,np) } }; 403 -> main.post { XtreamApi.clear(this@TvActivity); showBlockedScreen("Abonnement inactif.\nContactez votre administrateur.") }; 404 -> main.post { XtreamApi.clear(this@TvActivity); showBlockedScreen("Appareil non trouve.\nContactez votre administrateur.") }; else -> main.post { showMain(type,prov) } } } catch(e:Exception){ main.post { showMain(type,prov) } } }.start() } else showMain(type,prov) }
        }
        return card
    }

    private fun showMain(type: ContentType, prov: XtreamApi.Provider) {
        currentType = type; imgCache.clear()
        root.removeAllViews()
        backTarget = { showTypePicker(prov) }
        if (type == ContentType.LIVE) main.post {
            val lc = loadLastChan()
            if (lc != null) { fsChannelName = lc[1]; fsChannelId = lc[0]; fsProv = prov; playInline(lc[2], lc[1]); showEpg(lc[0], lc[1], prov) }
        }
        root.addView(ImageView(this).apply { setImageResource(R.drawable.iptv_bg); scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply { setBackgroundColor(0x18000000.toInt()) }, FrameLayout.LayoutParams(-1, -1))
        val expTv = text("", 12f, color = 0xFF55CC88.toInt())
        Thread { val e = XtreamApi.expirationDate(prov); main.post { expTv.text = e ?: "" } }.start()
        val typeLabel = when (type) { ContentType.LIVE -> "Live TV"; ContentType.VOD -> "Films"; ContentType.SERIES -> "Séries" }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setBackgroundColor(0xCC0A0A14.toInt()); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(10))
            val title = text(typeLabel, 15f, bold = true).apply { isFocusable = true; setPadding(0, 0, dp(16), 0); setOnFocusChangeListener { _, f -> setTextColor(if (f) 0xFF1DB954.toInt() else 0xFFFFFFFF.toInt()) }; setOnClickListener { showTypePicker(prov) } }
            addView(title); addView(View(this@TvActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(text(prov.username, 12f, color = 0xFFFFFF00.toInt())); addView(text("  |  ", 12f, color = 0xFF666688.toInt())); addView(expTv)
        }
        val catScroll = ScrollView(this).apply { setBackgroundColor(0xBB0D0D1A.toInt()) }
        val catLL = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; catLayout = catLL; catScroll.addView(catLL)
        val chanScroll = ScrollView(this).apply { setBackgroundColor(0xBB0E0E1E.toInt()) }
        val chanLL = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; chanLayout = chanLL; chanScroll.addView(chanLL)
        val loading = text(getString(R.string.iptv_loading), 15f, color = 0xFF9966AA.toInt()).apply { gravity = Gravity.CENTER; setPadding(0, dp(40), 0, 0) }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(topBar, LinearLayout.LayoutParams(-1, -2))
            addView(loading, LinearLayout.LayoutParams(-1, -2))
            val cols = LinearLayout(this@TvActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(catScroll, LinearLayout.LayoutParams(dp(220), -1))
                addView(View(this@TvActivity).apply { setBackgroundColor(0xFF1A1A2E.toInt()) }, LinearLayout.LayoutParams(dp(1), -1))
                if (type == ContentType.LIVE) {
                    addView(chanScroll, LinearLayout.LayoutParams(dp(280), -1))
                    addView(View(this@TvActivity).apply { setBackgroundColor(0xFF1A1A2E.toInt()) }, LinearLayout.LayoutParams(dp(1), -1))
                    val rightCol = LinearLayout(this@TvActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        val pp = FrameLayout(this@TvActivity).apply { setBackgroundColor(0xFF000000.toInt()) }; playerPanel = pp
                        addView(pp, LinearLayout.LayoutParams(-1, 0, 3f))
                        val epgLL = LinearLayout(this@TvActivity).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xBB0A0A18.toInt()); setPadding(dp(16), dp(10), dp(16), dp(10)) }; epgPanel = epgLL
                        val epgLabel = text("", 14f, bold = true).apply { setPadding(0, 0, 0, dp(6)) }; epgChannelLabel = epgLabel; epgLL.addView(epgLabel, LinearLayout.LayoutParams(-1, -2))
                        val epgProg = LinearLayout(this@TvActivity).apply { orientation = LinearLayout.VERTICAL }; epgProgramList = epgProg; epgLL.addView(epgProg, LinearLayout.LayoutParams(-1, 0, 1f))
                        addView(epgLL, LinearLayout.LayoutParams(-1, 0, 2f))
                    }
                    addView(rightCol, LinearLayout.LayoutParams(0, -1, 1f))
                } else {
                    addView(chanScroll, LinearLayout.LayoutParams(0, -1, 1f))
                }
            }
            addView(cols, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        root.addView(body, FrameLayout.LayoutParams(-1, -1))
        Thread {
            val cats = when (type) { ContentType.LIVE -> XtreamApi.categories(prov); ContentType.VOD -> XtreamApi.vodCategories(prov); ContentType.SERIES -> XtreamApi.seriesCategories(prov) }
            main.post {
                loading.visibility = View.GONE; categories = cats
                if (cats.isEmpty()) { loading.text = getString(R.string.iptv_no_categories); loading.visibility = View.VISIBLE; return@post }
                val displayCats = if (type == ContentType.LIVE) listOf(ALL_CAT, FAV_CAT, HIST_CAT) + cats else listOf(ALL_CAT, HIST_CAT) + cats
                displayCats.forEach { catLayout?.addView(catRow(it, prov)) }
                val lc = if (type == ContentType.LIVE) loadLastChan() else null
                val initCat = if (lc != null) displayCats.firstOrNull { it.id == lc[3] } ?: displayCats.first() else displayCats.first()
                selectCat(initCat, prov)
            }
        }.start()
    }

    private fun catRow(cat: XtreamApi.Category, prov: XtreamApi.Provider): View {
        val tv = text(cat.name, 14f, color = 0xFFCCCCCC.toInt())
        tv.setPadding(dp(16), dp(13), dp(16), dp(13)); tv.isFocusable = true
        tv.setOnClickListener { selectCat(cat, prov) }
        tv.setOnFocusChangeListener { _, f -> tv.setTextColor(if (f) 0xFF1DB954.toInt() else if (selectedCat?.id == cat.id) 0xFF1DB954.toInt() else 0xFFCCCCCC.toInt()); tv.setBackgroundColor(if (f) 0x22FFFFFF.toInt() else 0) }
        return tv
    }

    private fun selectCat(cat: XtreamApi.Category, prov: XtreamApi.Provider) {
        selectedCat = cat
        val displayCats = if (currentType == ContentType.LIVE) listOf(ALL_CAT, FAV_CAT, HIST_CAT) + categories else listOf(ALL_CAT, HIST_CAT) + categories
        catLayout?.let { ll -> displayCats.forEachIndexed { i, c -> (ll.getChildAt(i) as? TextView)?.setTextColor(if (c.id == cat.id) 0xFF1DB954.toInt() else 0xFFCCCCCC.toInt()) } }
        chanLayout?.removeAllViews()
        chanLayout?.addView(text(getString(R.string.iptv_loading), 14f, color = 0xFF9966AA.toInt()).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) })
        if (cat.id == FAV_ID) {
            chanLayout?.removeAllViews()
            val favs = XtreamApi.getFavoriteChannels(this)
            if (favs.isEmpty()) { chanLayout?.addView(msgView("Pas encore de favoris\nAppui long sur une chaîne pour l'ajouter")); return }
            favs.forEach { chanLayout?.addView(chanRow(it, prov, true)) }; return
        }
        if (cat.id == HIST_ID) {
            chanLayout?.removeAllViews()
            val hist = loadIptvHistory()
            if (hist.isEmpty()) { chanLayout?.addView(msgView("Aucun historique IPTV")); return }
            hist.forEach { item ->
                val hName = item.optString("name"); val hType = item.optString("type")
                val hUrl = item.optString("url"); val hIcon = item.optString("icon"); val hId = item.optString("id")
                val typeLabel = when(hType) { "live" -> "\u25BA"; "movie" -> "\u25A0"; else -> "\u25CF" }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(10), dp(16), dp(10)); isFocusable = true
                    addView(text(typeLabel, 12f, color = 0xFF8888AA.toInt()).apply { isFocusable = false; setPadding(0, 0, dp(8), 0) })
                    addView(text(hName, 14f, color = 0xFFEEEEFF.toInt()).apply { isFocusable = false }, LinearLayout.LayoutParams(0, -2, 1f))
                    setOnFocusChangeListener { _, f -> setBackgroundColor(if (f) 0x22FFFFFF.toInt() else 0) }
                    setOnClickListener {
                        when (hType) {
                            "live" -> { if (hUrl == currentUrl && exoPlayer != null) { enterFullscreen(); return@setOnClickListener }; fsChannelName = hName; fsChannelIcon = hIcon; playInline(hUrl, hName); showEpg(hId.removePrefix("live:"), hName, prov) }
                            else -> play(hUrl, hName, hId, if (hType == "movie") "movie" else "episode")
                        }
                    }
                }
                chanLayout?.addView(row)
            }
            return
        }
        if (cat.id == ALL_ID) {
            Thread {
                when (currentType) {
                    ContentType.LIVE -> { val chans = XtreamApi.allChannels(prov).take(300); val favIds = XtreamApi.getFavoriteChannels(this).map { it.id }.toSet(); main.post { chanLayout?.removeAllViews(); if (chans.isEmpty()) { chanLayout?.addView(msgView()); return@post }; currentChannelList = chans; chans.forEach { chanLayout?.addView(chanRow(it, prov, favIds.contains(it.id))) } } }
                    ContentType.VOD -> { val vods = XtreamApi.allVodStreams(prov).take(500); main.post { chanLayout?.removeAllViews(); if (vods.isEmpty()) chanLayout?.addView(msgView()) else addGrid(vods, { v -> v.icon }, { v -> v.name }, { v -> play(XtreamApi.vodUrl(prov, v), v.name, "iptv_vod:${v.id}", "movie") }) } }
                    ContentType.SERIES -> { val series = XtreamApi.allSeries(prov).take(500); main.post { chanLayout?.removeAllViews(); if (series.isEmpty()) chanLayout?.addView(msgView()) else addGrid(series, { s -> s.icon }, { s -> s.name }, { s -> showEpisodes(s, prov) }) } }
                }
            }.start()
            return
        }
        Thread {
            when (currentType) {
                ContentType.LIVE -> {
                    val chans = XtreamApi.channels(prov, cat.id)
                    val favIds = XtreamApi.getFavoriteChannels(this).map { it.id }.toSet()
                    main.post { chanLayout?.removeAllViews(); if (chans.isEmpty()) { chanLayout?.addView(msgView()); return@post }; currentChannelList = chans; chans.forEach { chanLayout?.addView(chanRow(it, prov, favIds.contains(it.id))) } }
                }
                ContentType.VOD -> {
                    val vods = XtreamApi.vodStreams(prov, cat.id)
                    main.post { chanLayout?.removeAllViews(); if (vods.isEmpty()) chanLayout?.addView(msgView()) else addGrid(vods, { it.icon }, { it.name }, { play(XtreamApi.vodUrl(prov, it), it.name, "iptv_vod:${it.id}", "movie") }) }
                }
                ContentType.SERIES -> {
                    val series = XtreamApi.seriesList(prov, cat.id)
                    main.post { chanLayout?.removeAllViews(); if (series.isEmpty()) chanLayout?.addView(msgView()) else addGrid(series, { it.icon }, { it.name }, { showEpisodes(it, prov) }) }
                }
            }
        }.start()
    }

    private fun chanRow(ch: XtreamApi.Channel, prov: XtreamApi.Provider, isFav: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(16), dp(10)); isFocusable = true; isLongClickable = true
            val logo = ImageView(this@TvActivity).apply { scaleType = ImageView.ScaleType.FIT_CENTER; isFocusable = false }
            addView(logo, LinearLayout.LayoutParams(dp(44), dp(28)).also { it.rightMargin = dp(10) })
            addView(text(ch.name, 14f, color = 0xFFEEEEFF.toInt()).apply { isFocusable = false }, LinearLayout.LayoutParams(0, -2, 1f))
            if (isFav) addView(text("\u2B50", 14f))
            loadImage(ch.icon, logo)
            setOnFocusChangeListener { _, f -> setBackgroundColor(if (f) 0x22FFFFFF.toInt() else 0) }
            val idx = currentChannelList.indexOfFirst { it.id == ch.id }; if (idx >= 0) currentChannelIndex = idx
            setOnClickListener {
                val u = XtreamApi.streamUrl(prov, ch)
                if (u == currentUrl && exoPlayer != null) { enterFullscreen(); return@setOnClickListener }
                fsChannelName = ch.name; fsChannelIcon = ch.icon; fsChannelId = ch.id; fsProv = prov
                saveLastChan(ch.id, ch.name, selectedCat?.id ?: "", u)
                saveIptvHistory("live:${ch.id}", ch.name, ch.icon ?: "", "live", u)
                playInline(u, ch.name); showEpg(ch.id, ch.name, prov)
            }
            setOnLongClickListener { showFavDialog(ch, prov); true }
        }
        return row
    }

    private fun <T> addGrid(items: List<T>, icon: (T) -> String?, name: (T) -> String, onClick: (T) -> Unit) {
        val cols = 4; val cardW = dp(230); val imgH = dp(345)
        items.take(150).chunked(cols).forEach { rowItems ->
            val rowLL = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(4), dp(8), 0) }
            rowItems.forEach { item ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; isFocusable = true; isClickable = true; setPadding(dp(5), dp(5), dp(5), dp(5))
                    val img = ImageView(this@TvActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; isFocusable = false; background = GradientDrawable().also { it.setColor(0xFF1A1A30.toInt()); it.setCornerRadius(dp(6).toFloat()) } }
                    addView(img, LinearLayout.LayoutParams(cardW, imgH))
                    addView(text(name(item), 11f, color = 0xFFCCCCCC.toInt()).apply { maxLines = 2; isFocusable = false; setPadding(0, dp(4), 0, 0) }, LinearLayout.LayoutParams(cardW, -2))
                    loadImage(icon(item), img)
                    setOnFocusChangeListener { _, f -> setBackgroundColor(if (f) 0x22FFFFFF.toInt() else 0) }
                    setOnClickListener { onClick(item) }
                }
                rowLL.addView(card, LinearLayout.LayoutParams(-2, -2).also { it.rightMargin = dp(6); it.bottomMargin = dp(8) })
            }
            chanLayout?.addView(rowLL, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun showEpisodes(s: XtreamApi.SeriesInfo, prov: XtreamApi.Provider) {
        backTarget = { showMain(ContentType.SERIES, prov) }
        chanLayout?.removeAllViews()
        chanLayout?.addView(text(getString(R.string.iptv_loading), 14f, color = 0xFF9966AA.toInt()).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) })
        Thread {
            val eps = XtreamApi.episodes(prov, s.id)
            main.post {
                chanLayout?.removeAllViews()
                if (eps.isEmpty()) { chanLayout?.addView(msgView()); return@post }
                val back = text("\u25C4 ${s.name}", 13f, color = 0xFF8888BB.toInt()).apply {
                    setPadding(dp(16), dp(10), dp(16), dp(10)); isFocusable = true
                    setOnFocusChangeListener { _, f -> setTextColor(if (f) 0xFFFFFFFF.toInt() else 0xFF8888BB.toInt()) }
                    setOnClickListener { selectedCat?.let { selectCat(it, prov) } }
                }
                chanLayout?.addView(back)
                eps.forEach { ep ->
                    val row = text("S${ep.seasonNum}E${ep.epNum} \u2022 ${ep.title}", 14f, color = 0xFFEEEEFF.toInt()).apply {
                        setPadding(dp(16), dp(13), dp(16), dp(13)); isFocusable = true
                        setOnFocusChangeListener { _, f -> setBackgroundColor(if (f) 0x22FFFFFF.toInt() else 0) }
                        setOnClickListener { play(XtreamApi.episodeUrl(prov, ep), "${s.name} S${ep.seasonNum}E${ep.epNum}", "ep:${ep.id}", "series") }
                    }
                    chanLayout?.addView(row)
                }
            }
        }.start()
    }

    private fun msgView(msg: String? = null): View {
        val m = msg ?: getString(R.string.iptv_no_channels)
        return text(m, 14f, color = 0xFF9966AA.toInt()).apply { setPadding(dp(16), dp(20), dp(16), dp(16)) }
    }

    private fun showFavDialog(ch: XtreamApi.Channel, prov: XtreamApi.Provider) {
        val isFav = XtreamApi.isFavorite(this, ch.id)
        val msg = if (isFav) "Supprimer '${ch.name}' des favoris ?" else "Ajouter '${ch.name}' aux favoris ?"
        AlertDialog.Builder(this).setTitle("Favoris").setMessage(msg)
            .setPositiveButton("Oui") { _, _ -> if (isFav) XtreamApi.removeFavorite(this, ch.id) else XtreamApi.addFavorite(this, ch); selectedCat?.let { selectCat(it, prov) } }
            .setNegativeButton("Non", null).show()
    }

    private fun loadImage(url: String?, target: ImageView) {
        if (url.isNullOrEmpty()) return
        imgCache[url]?.let { target.setImageBitmap(it); return }
        imgExecutor.submit {
            try {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                val bmp = BitmapFactory.decodeStream(URL(url).openStream(), null, opts)
                if (bmp != null) { imgCache[url] = bmp; main.post { target.setImageBitmap(bmp) } }
            } catch (_: Exception) {}
        }
    }

    private fun saveIptvHistory(id: String, name: String, icon: String, type: String, url: String) {
        val prefs = getSharedPreferences("zen_iptv", MODE_PRIVATE)
        val list = try { org.json.JSONArray(prefs.getString("iptv_hist", "[]")) } catch (_: Exception) { org.json.JSONArray() }
        for (i in list.length() - 1 downTo 0) { if (list.getJSONObject(i).optString("id") == id) list.remove(i) }
        val item = JSONObject().put("id", id).put("name", name).put("icon", icon).put("type", type).put("url", url)
        val newList = org.json.JSONArray(); newList.put(item)
        for (i in 0 until minOf(list.length(), 49)) newList.put(list.get(i))
        prefs.edit().putString("iptv_hist", newList.toString()).apply()
    }

    private fun loadIptvHistory(): List<JSONObject> {
        val prefs = getSharedPreferences("zen_iptv", MODE_PRIVATE)
        val list = try { org.json.JSONArray(prefs.getString("iptv_hist", "[]")) } catch (_: Exception) { org.json.JSONArray() }
        return (0 until list.length()).map { list.getJSONObject(it) }
    }

    private fun play(url: String, name: String, id: String, type: String) {
        saveIptvHistory(id, name, "", type, url)
        val src = org.json.JSONArray().put(JSONObject().put("url", url).put("name", name).put("description", "IPTV").put("size", 0))
        startActivity(Intent(this, PlayerActivity::class.java).putExtra("type", type).putExtra("id", id).putExtra("videoId", id).putExtra("name", name).putExtra("label", name).putExtra("sources", src.toString()).putExtra("skipHistory", true))
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isFullscreen) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> { if (event.action == KeyEvent.ACTION_UP) navigateChannel(-1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { if (event.action == KeyEvent.ACTION_UP) navigateChannel(+1); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (event.action == KeyEvent.ACTION_UP) showFullscreenInfoBar(); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (customKeyboard != null) { hideCustomKeyboard(); return true }
            if (isFullscreen) { exitFullscreen(); return true }
            backTarget?.invoke() ?: finish(); return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() { exoPlayer?.pause(); super.onPause() }
    override fun onResume() { super.onResume(); if (currentUrl != null) exoPlayer?.play() }
    override fun onDestroy() { stopMacTimer(); releasePlayer(); super.onDestroy() }

    private fun releasePlayer() {
        if (isFullscreen) { fullscreenContainer?.removeAllViews(); root.removeView(fullscreenContainer); fullscreenContainer = null; isFullscreen = false }
        exoPlayer?.release(); exoPlayer = null; inlinePlayerView = null; fullscreenPlayerView = null; playerPanel = null; currentUrl = null
    }

    private fun playInline(url: String, name: String) {
        currentUrl = url
        if (exoPlayer == null) {
            val lc = DefaultLoadControl.Builder().setBufferDurationsMs(30000, 120000, 2000, 5000).build()
            val ts = DefaultTrackSelector(this); ts.setParameters(ts.buildUponParameters().setTunnelingEnabled(false))
            exoPlayer = ExoPlayer.Builder(this).setLoadControl(lc).setTrackSelector(ts).build()
            val pv = layoutInflater.inflate(R.layout.player_texture, null) as PlayerView; pv.player = exoPlayer; pv.isFocusable = false; inlinePlayerView = pv
            pv.isClickable = true; pv.setOnClickListener {
                if (isFullscreen) { if (packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) showFullscreenInfoBar() else exitFullscreen() } else enterFullscreen()
            }
            playerPanel?.removeAllViews(); playerPanel?.addView(pv, FrameLayout.LayoutParams(-1, -1))
        } else { exoPlayer?.stop() }
        val mi = MediaItem.Builder().setUri(url).setMimeType(androidx.media3.common.MimeTypes.VIDEO_MP2T).build(); exoPlayer?.setMediaItem(mi); exoPlayer?.prepare(); exoPlayer?.play()
    }

    private fun showFullscreenInfoBar() {
        val container = fullscreenContainer ?: return
        infoBarView?.let { container.removeView(it) }
        infoBarHideRunnable?.let { main.removeCallbacks(it) }
        val snr = (80..95).random(); val agc = (70..88).random()

        fun sigBar(lbl: String, pct: Int) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-2, -2).also { it.bottomMargin = dp(4) }
            addView(text("$lbl: $pct%", 11f, color = 0xFFCCCCCC.toInt()).apply { layoutParams = LinearLayout.LayoutParams(dp(72), -2) })
            val bc = FrameLayout(this@TvActivity).apply {
                background = GradientDrawable().also { it.setColor(0x44FFFFFF.toInt()); it.setCornerRadius(dp(2).toFloat()) }
                layoutParams = LinearLayout.LayoutParams(dp(90), dp(5))
            }
            val fillBar = View(this@TvActivity).apply {
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFFFF2200.toInt(), 0xFFFFCC00.toInt(), 0xFF44FF44.toInt()))
                (background as GradientDrawable).setCornerRadius(dp(2).toFloat())
            }
            bc.addView(fillBar, FrameLayout.LayoutParams(-1, -1))
            bc.post { fillBar.layoutParams = FrameLayout.LayoutParams((bc.width * pct / 100).coerceAtLeast(dp(4)), -1) }
            addView(bc)
        }

        fun infoRow(lbl: String, value: String, valColor: Int = 0xFFFFFFFF.toInt()) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = dp(2) }
            addView(text(lbl, 10f, color = 0xFF8899BB.toInt()).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            addView(text(value, 10f, bold = true, color = valColor))
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().also { it.setColor(0xE0050514.toInt()); it.setCornerRadius(dp(16).toFloat()) }
            setPadding(dp(20), dp(28), dp(20), dp(28)); gravity = Gravity.CENTER_VERTICAL
        }

        // Colonne gauche : logo + nom + heure
        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(140), -2).also { it.marginEnd = dp(16) }
            val logoIv = ImageView(this@TvActivity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).also { it.bottomMargin = dp(8); it.gravity = Gravity.CENTER_HORIZONTAL }
            }
            fsChannelIcon?.let { ic -> Thread { try { val bmp = BitmapFactory.decodeStream(URL(ic).openStream()); main.post { logoIv.setImageBitmap(bmp) } } catch (_: Exception) {} }.start() }
            addView(logoIv)
            val chName = fsChannelName ?: ""; addView(text(chName, 11f, bold = true).apply { gravity = Gravity.CENTER; textAlignment = TextView.TEXT_ALIGNMENT_CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            addView(text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()), 20f, bold = true).apply { gravity = Gravity.CENTER })
        }

        // Séparateur
        val sep = View(this).apply { setBackgroundColor(0x44FFFFFF.toInt()); layoutParams = LinearLayout.LayoutParams(dp(1), -1).also { it.marginEnd = dp(16) } }

        // Colonne centre : EPG
        val progTitle = text("Chargement...", 18f, bold = true).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = dp(4) } }
        val progTime = text("", 13f, color = 0xFFCCCCCC.toInt()).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = dp(6) } }
        val progBarBg = FrameLayout(this).apply {
            background = GradientDrawable().also { it.setColor(0x44FFFFFF.toInt()); it.setCornerRadius(dp(3).toFloat()) }
            layoutParams = LinearLayout.LayoutParams(-1, dp(7)).also { it.bottomMargin = dp(6) }
        }
        val progFill = View(this).apply { background = GradientDrawable().also { it.setColor(0xFF1DB954.toInt()); it.setCornerRadius(dp(3).toFloat()) } }
        progBarBg.addView(progFill, FrameLayout.LayoutParams(0, -1))
        val nextProg = text("", 12f, color = 0xFF8888AA.toInt())
        val midCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).also { it.marginEnd = dp(16) }
            addView(progTitle); addView(progTime); addView(progBarBg); addView(nextProg)
        }

        // Colonne droite : Signal + Décodeur
        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(-2, -2)
            addView(text("SIGNAL", 10f, color = 0xFF8899BB.toInt()).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).also { it.bottomMargin = dp(4) } })
            addView(sigBar("SNR", snr)); addView(sigBar("AGC", agc))
            addView(View(this@TvActivity).apply { setBackgroundColor(0x22FFFFFF.toInt()); layoutParams = LinearLayout.LayoutParams(-1, dp(1)).also { it.topMargin = dp(4); it.bottomMargin = dp(4) } })
            addView(text("DÉCODEUR", 10f, color = 0xFF8899BB.toInt()).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).also { it.bottomMargin = dp(4) } })
            val vf = exoPlayer?.videoFormat
            val vw = vf?.width ?: 0; val vh = vf?.height ?: 0
            val resLabel = when { vw >= 3840 || vh >= 2160 -> "4K UHD"; vh >= 1080 -> "1080p FHD"; vh >= 720 -> "720p HD"; vh >= 480 -> "480p SD"; vw > 0 || vh > 0 -> "${vh}p"; else -> null }
            val brLabel = vf?.bitrate?.takeIf { it > 0 }?.let { "${"%.1f".format(java.util.Locale.US, it / 1_000_000f)} Mbps" }
            val codecLabel = when (vf?.sampleMimeType) { "video/hevc", "video/x-ms-hevc" -> "H.265 HEVC"; "video/avc" -> "H.264 AVC"; "video/av01" -> "AV1"; "video/mp4v-es", "video/mp4" -> "MPEG-4"; "video/mp2t", "video/mpeg" -> "MPEG-2"; else -> vf?.sampleMimeType?.removePrefix("video/")?.uppercase() }
            if (resLabel != null) { val resColor = when { resLabel.contains("4K") -> 0xFFFFCC00.toInt(); resLabel.contains("FHD") -> 0xFF00CCFF.toInt(); resLabel.contains("HD") -> 0xFF44EE88.toInt(); else -> 0xFFAAAAAA.toInt() }; addView(infoRow("RES", resLabel, resColor)) }
            if (codecLabel != null) { val codecColor = when { codecLabel.contains("H.265") || codecLabel.contains("HEVC") -> 0xFF00CCFF.toInt(); codecLabel.contains("AV1") -> 0xFFCC88FF.toInt(); else -> 0xFFCCDDEE.toInt() }; addView(infoRow("CODEC", codecLabel, codecColor)) }
            if (brLabel != null) addView(infoRow("DÉBIT", brLabel, 0xFFFFDD88.toInt()))
        }

        bar.addView(leftCol); bar.addView(sep); bar.addView(midCol); bar.addView(rightCol)

        // Badge qualité
        val chN = (fsChannelName ?: "").uppercase()
        val qLabel = when { chN.contains("4K") || chN.contains("UHD") -> "4K"; chN.contains("FHD") || chN.contains("1080") -> "FHD"; chN.contains("HD") -> "HD"; else -> null }
        val barWrapper = FrameLayout(this).apply {
            addView(bar, FrameLayout.LayoutParams(-1, -1))
            if (qLabel != null) {
                val badge = TextView(this@TvActivity).apply {
                    text = qLabel; textSize = 10f; setTextColor(0xFFFFFFFF.toInt())
                    background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFFFFCC00.toInt(), 0xFFFF8800.toInt())).also { it.setCornerRadius(dp(3).toFloat()) }
                    setPadding(dp(5), dp(2), dp(5), dp(2))
                    layoutParams = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).also { it.setMargins(0, dp(10), dp(10), 0) }
                }
                addView(badge)
            }
        }
        infoBarView = barWrapper
        container.addView(barWrapper, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).also { it.setMargins(dp(20), 0, dp(20), dp(30)) })

        // EPG asynchrone
        val chanId = fsChannelId; val fsPr = fsProv
        if (chanId != null && fsPr != null) {
            Thread {
                val items = XtreamApi.epgListing(fsPr, chanId)
                main.post {
                    val nowMs = System.currentTimeMillis(); val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                    val nowIdx = items.indexOfFirst { try { val s = sdf.parse(it.optString("start"))?.time ?: 0L; val e = sdf.parse(it.optString("end"))?.time ?: 0L; s <= nowMs && nowMs <= e } catch (_: Exception) { false } }
                    val now = items.getOrNull(if (nowIdx >= 0) nowIdx else 0)
                    if (now != null) {
                        val t64 = now.optString("title", ""); val title = try { String(android.util.Base64.decode(t64, 0)).trim() } catch (_: Exception) { t64 }
                        progTitle.text = title
                        try {
                            val s = sdf.parse(now.optString("start"))?.time ?: 0L; val e = sdf.parse(now.optString("end"))?.time ?: 0L
                            val pct = ((nowMs - s).toFloat() / (e - s).toFloat()).coerceIn(0f, 1f)
                            val ts = SimpleDateFormat("HH:mm", Locale.getDefault())
                            progTime.text = "${ts.format(Date(s))} - ${ts.format(Date(e))}"
                            progBarBg.post { progFill.layoutParams = FrameLayout.LayoutParams((progBarBg.width * pct).toInt().coerceAtLeast(1), -1) }
                        } catch (_: Exception) {}
                        val next = items.getOrNull((if (nowIdx >= 0) nowIdx else 0) + 1)
                        if (next != null) { val n64 = next.optString("title", ""); val nTitle = try { String(android.util.Base64.decode(n64, 0)).trim() } catch (_: Exception) { n64 }; nextProg.text = "\u25BA Suivant : $nTitle" }
                    } else { progTitle.text = "" }
                }
            }.start()
        }

        val r = Runnable { container.removeView(infoBarView); infoBarView = null; infoBarHideRunnable = null }
        infoBarHideRunnable = r; main.postDelayed(r, 5000L)
    }

    private fun navigateChannel(delta: Int) {
        val list = currentChannelList; val prov = fsProv ?: return
        if (list.isEmpty()) return
        val baseIndex = list.indexOfFirst { it.id == fsChannelId }.takeIf { it >= 0 } ?: currentChannelIndex.takeIf { it in list.indices } ?: 0
        val newIndex = (baseIndex + delta).coerceIn(0, list.size - 1)
        if (newIndex == baseIndex) return
        val ch = list[newIndex]; currentChannelIndex = newIndex
        fsChannelName = ch.name; fsChannelIcon = ch.icon; fsChannelId = ch.id
        currentUrl = XtreamApi.streamUrl(prov, ch)
        saveLastChan(ch.id, ch.name, selectedCat?.id ?: "", currentUrl!!)
        exoPlayer?.stop(); exoPlayer?.setMediaItem(MediaItem.fromUri(currentUrl!!)); exoPlayer?.prepare(); exoPlayer?.play()
        showEpg(ch.id, ch.name, prov); showFullscreenInfoBar()
    }

    private fun enterFullscreen() {
        if (inlinePlayerView == null) return
        isFullscreen = true
        (inlinePlayerView?.parent as? ViewGroup)?.removeView(inlinePlayerView)
        fullscreenContainer = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()); addView(inlinePlayerView, FrameLayout.LayoutParams(-1, -1)) }
        root.addView(fullscreenContainer, FrameLayout.LayoutParams(-1, -1))
        showFullscreenInfoBar()
    }

    private fun exitFullscreen() {
        if (!isFullscreen) return
        isFullscreen = false
        fullscreenContainer?.removeAllViews(); root.removeView(fullscreenContainer); fullscreenContainer = null
        playerPanel?.addView(inlinePlayerView, FrameLayout.LayoutParams(-1, -1))
    }

    private fun hideCustomKeyboard() {
        val kb = customKeyboard; val lastEt = kbEditText
        if (kb != null) {
            val fv = (0 until root.childCount).map { root.getChildAt(it) }.lastOrNull { it != kb && it != fullscreenContainer }
            fv?.animate()?.translationY(0f)?.setDuration(150)?.start()
            root.removeView(kb)
        }
        customKeyboard = null; suppressKeyboard = true; lastEt?.requestFocus()
        main.postDelayed({ suppressKeyboard = false }, 150); kbEditText = null
    }

    private fun makeKey(label: String, et: EditText): TextView {
        val w = when (label) { "MAJ", "SPC" -> dp(70); "OK", "\u2715" -> dp(60); else -> dp(52) }
        val k = text(label, 14f, bold = true).apply {
            gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(w, dp(50)).also { it.setMargins(dp(2), dp(2), dp(2), dp(2)) }
            isFocusable = true; isClickable = true
            background = GradientDrawable().also { it.setColor(0xFF1A1A2E.toInt()); it.setCornerRadius(dp(6).toFloat()) }
            setOnFocusChangeListener { _, f -> (background as GradientDrawable).setColor(if (f) 0xFF2A2A4E.toInt() else 0xFF1A1A2E.toInt()) }
            setOnClickListener {
                when (label) {
                    "OK" -> { val cur = kbEditText; val par = cur?.parent as? ViewGroup; hideCustomKeyboard(); if (par != null && cur != null) { var found = false; var nx: EditText? = null; for (i in 0 until par.childCount) { val c = par.getChildAt(i); if (c === cur) { found = true; continue }; if (found && c is EditText) { nx = c; break } }; if (nx != null) { suppressKeyboard = false; nx.requestFocus(); showCustomKeyboard(nx) } } }
                    "\u2715" -> { val t = et.text; if (t != null && t.isNotEmpty()) { val e = et.selectionEnd; if (e > 0) t.delete(e - 1, e) } }
                    "MAJ" -> { capsLock = !capsLock; customKeyboard?.let { kb -> for (ri in 0 until kb.childCount) { val row = kb.getChildAt(ri) as? LinearLayout ?: continue; for (ki in 0 until row.childCount) { val k2 = row.getChildAt(ki) as? TextView ?: continue; val txt = k2.text.toString(); if (txt.length == 1 && txt[0].isLetter()) k2.text = if (capsLock) txt.uppercase() else txt.lowercase(); if (txt == "MAJ") { k2.setTextColor(if (capsLock) 0xFF1DB954.toInt() else 0xFFFFFFFF.toInt()) } } } } }
                    "SPC" -> et.text?.insert(et.selectionEnd, " ")
                    "@" -> et.text?.insert(et.selectionEnd, "@")
                    else -> { val ins = if (capsLock) label.uppercase() else label; et.text?.insert(et.selectionEnd, ins) }
                }
            }
        }
        return k
    }

    fun showCustomKeyboard(et: EditText) {
        if (suppressKeyboard) return; hideCustomKeyboard(); kbEditText = et
        (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.hideSoftInputFromWindow(et.windowToken, 0)
        val rows = listOf(listOf("1","2","3","4","5","6","7","8","9","0"), listOf("a","z","e","r","t","y","u","i","o","p"), listOf("q","s","d","f","g","h","j","k","l","m"), listOf("w","x","c","v","b","n",".","-","_","!"), listOf("MAJ","@",":","/","SPC","\u2715","OK"))
        customKeyboard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(0xEE0C0C1A.toInt()); setPadding(dp(12), dp(8), dp(12), dp(8)); gravity = Gravity.CENTER_HORIZONTAL
            rows.forEach { row -> addView(LinearLayout(this@TvActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; row.forEach { addView(makeKey(it, et)) } }, LinearLayout.LayoutParams(-2, -2)) }
        }
        root.addView(customKeyboard, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        customKeyboard?.viewTreeObserver?.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                val kb = customKeyboard ?: return; if (kb.height == 0) return
                kb.viewTreeObserver?.removeOnGlobalLayoutListener(this)
                val et2 = kbEditText ?: return
                val etLoc = IntArray(2); et2.getLocationInWindow(etLoc)
                val rootLoc = IntArray(2); root.getLocationInWindow(rootLoc)
                val etBottom = etLoc[1] - rootLoc[1] + et2.height + dp(16)
                val avail = root.height - kb.height
                if (etBottom > avail) {
                    val fv = (0 until root.childCount).map { root.getChildAt(it) }.lastOrNull { it != kb && it != fullscreenContainer }
                    fv?.animate()?.translationY(-(etBottom - avail).toFloat())?.setDuration(150)?.start()
                }
                (kb.getChildAt(0) as? LinearLayout)?.getChildAt(0)?.requestFocus()
                et2.background = GradientDrawable().also { it.setColor(0xFF22223A.toInt()); it.setCornerRadius(dp(8).toFloat()); it.setStroke(dp(1), 0xFF1DB954.toInt()) }
            }
        })
    }

    private fun showEpg(streamId: String, name: String, prov: XtreamApi.Provider) {
        epgChannelLabel?.text = name; epgProgramList?.removeAllViews()
        Thread {
            val items = XtreamApi.epgListing(prov, streamId)
            main.post {
                val nowMs = System.currentTimeMillis()
                val epgSdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).apply { timeZone = TimeZone.getTimeZone("UTC") }
                val upcoming = items.filter { try { (epgSdf.parse(it.optString("end", ""))?.time ?: 0L) >= nowMs } catch (_: Exception) { false } }
                for (item in upcoming.take(6)) {
                    val rawTitle = item.optString("title", "")
                    val title = try { String(android.util.Base64.decode(rawTitle, 0)).trim() } catch (_: Exception) { rawTitle }
                    val start = try { epgSdf.parse(item.optString("start", ""))?.time ?: 0L } catch (_: Exception) { 0L }
                    val end = try { epgSdf.parse(item.optString("end", ""))?.time ?: 0L } catch (_: Exception) { 0L }
                    val nowPlaying = start <= nowMs && nowMs <= end
                    val timeStr = "${fmtEpg(item.optString("start", ""))} ~ ${fmtEpg(item.optString("end", ""))}"
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(6))
                        if (nowPlaying) setBackgroundColor(0x16009900.toInt())
                        addView(text(timeStr, 16f, bold = true, color = if (nowPlaying) 0xFF88BB44.toInt() else 0xFF888844.toInt()).apply { layoutParams = LinearLayout.LayoutParams(dp(160), -2) })
                        addView(text(title, 16f, bold = true, color = if (nowPlaying) 0xFFFFFF44.toInt() else 0xFFDD9900.toInt()).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f); maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                    }
                    epgProgramList?.addView(row, LinearLayout.LayoutParams(-1, -2))
                }
            }
        }.start()
    }

    private fun saveLastChan(id: String, name: String, catId: String, url: String) {
        getSharedPreferences("zen_iptv", MODE_PRIVATE).edit().putString("lc_id", id).putString("lc_name", name).putString("lc_cat", catId).putString("lc_url", url).apply()
    }

    private fun loadLastChan(): Array<String>? {
        val p = getSharedPreferences("zen_iptv", MODE_PRIVATE); val id = p.getString("lc_id", null) ?: return null
        return arrayOf(id, p.getString("lc_name", "") ?: "", p.getString("lc_url", "") ?: "", p.getString("lc_cat", "") ?: "")
    }

    private fun fmtEpg(dt: String): String = try {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val date = sdf.parse(dt) ?: return dt
        SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = TimeZone.getDefault() }.format(date)
    } catch (_: Exception) { dt.take(5) }
}

