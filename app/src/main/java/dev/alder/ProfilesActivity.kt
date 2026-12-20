package dev.alder

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager

// Profile picker, Stremio sign-in, and setting up Watchly.
// The app starts here; with a single profile it goes straight on to Home.
class ProfilesActivity : Screen() {
    // The sign-in code being waited on; anything else stops its polling loop.
    private var waitingCode: String? = null
    private var signingIn = false
    private var draftName = ""
    private var draftColor = Profiles.COLORS[0]
    private var pickerGeneration = 0
    private var signInGeneration = 0
    private var nameInput: EditText? = null
    // The unlocked profile the picker was opened from (via "pick"); null otherwise so Back cannot bypass a PIN.
    private var originProfileId: String? = null
    // Where Back goes from the profile menu's screens (PIN, rename); null elsewhere.
    private var backTo: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ZenStream.authToken != null && intent?.getBooleanExtra("selectCountry", false) == false) {
            val isSignInAgain = intent?.extras?.let { it.size() > 0 } ?: false
            if (isSignInAgain || (Profiles.active(this) != null)) {
                finish()
                return
            }
        }
        val profiles = Profiles.all(this)
        // Home found this profile signed out: straight to its sign-in, the profile and its settings kept.
        // The activity is exported, so the extra is untrusted: enter() still asks for the PIN, and a profile that
        // isn't signed out just opens.
        val again = intent.getStringExtra("signIn")?.let { id -> profiles.firstOrNull { it.id == id } }
        if (intent.getBooleanExtra("selectCountry", false)) {
            val token = ZenStream.authToken
            android.util.Log.d("ZenStream", "selectCountry=true, authToken=$token")
            val activeProfile = Profiles.active(this)
            if (token != null && activeProfile != null) {
                showCountryPicker(activeProfile, token)
                return
            }
        }
        // Settings asks before Clear storage: any locked profile's PIN answers it. Only the result goes back, so
        // another app that sends this extra gets nothing cleared.
        if (intent.getBooleanExtra(UNLOCK, false)) {
            val pins = profiles.mapNotNull { it.pin }
            if (pins.isEmpty()) { setResult(RESULT_OK); return finish() }
            return askPin(getString(R.string.clear_storage_title), { setResult(RESULT_CANCELED); finish() }) { typed ->
                (typed in pins).also { ok -> if (ok) { setResult(RESULT_OK); finish() } }
            }
        }
        val pick = intent.getBooleanExtra("pick", false)
        when {
            again != null -> enter(again)
            profiles.isEmpty() -> showName()
            profiles.size == 1 && !pick -> enter(profiles[0])
            else -> {
                if (pick) {
                    val storedActiveId = getSharedPreferences("account", MODE_PRIVATE).getString("active", null)
                    originProfileId = pickerReturnProfile(profiles, storedActiveId)?.id
                }
                showPicker()
            }
        }
    }

    override fun onDestroy() {
        waitingCode = null
        super.onDestroy()
    }

    @Deprecated("Android back callback")
    override fun onBackPressed() {
        backTo?.let { return it() }
        if (signingIn) showName() else super.onBackPressed()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val input = nameInput
        if (input != null && event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_DEL) {
                if (input.length() > 0) input.text.delete(input.length() - 1, input.length())
                return true
            }
            if ((getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).isActive(input) && (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER)) return super.dispatchKeyEvent(event)
        val character = event.unicodeChar.takeIf { it in 32..126 }?.toChar()
            if (character != null) { input.text.append(character); return true }
        }
        return super.dispatchKeyEvent(event)
    }

    /** Opens a profile, asking for its PIN first when it has one; a signed-out one signs in again first. */
    private fun enter(p: Profile) = withPin(p) { if (Profiles.signedOut(this, p.id)) showSignIn(p.name, p) else openHome(p) }

    private fun openHome(profile: Profile) {
        val previousActiveId = getSharedPreferences("account", MODE_PRIVATE).getString("active", null)
        WatchNext.invalidate()
        Profiles.setActive(this, profile.id)
        if (profile.pin != null || previousActiveId != profile.id) clearWatchNextAfterInvalidation()
        val home = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        // Opened from the Google TV home's Continue Watching: Home, with that title's page on top of it.
        // A fresh task, so an app already open in the background doesn't end up with two Homes.
        if (hasValidTitleId(intent)) startActivities(arrayOf(home,
            Intent(intent).setClass(this, DetailsActivity::class.java).setFlags(0)))
        else startActivity(home)
        finish()
    }

    private fun clearWatchNextAfterInvalidation() {
        val generation = WatchNext.currentGeneration()
        val appContext = applicationContext
        pool.execute { WatchNext.clearIfCurrent(appContext, generation) }
    }

    // ---------- who's watching ----------

    private fun showPicker() {
        ++signInGeneration // a sign-in still on the way is left behind
        val profiles = Profiles.all(this)
        // Opened from inside an unlocked profile (Switch profile, Manage profiles): Back returns to it instead of leaving Alder.
        val current = pickerReturnProfile(profiles, originProfileId)
        backTo = current?.let { { enter(it) } }
        nameInput = null
        // Left a sign-in: stop its polling, or approving the abandoned code would still change the profile.
        signingIn = false
        waitingCode = null
        val generation = ++pickerGeneration
        val art = onboardingBackdrop(false).apply { alpha = 0.42f }
        var selected = profiles.firstOrNull { it.id == Profiles.active(this)?.id } ?: profiles.first()
        // Top-aligned, so Add (no "last watched" line) sits level with the portraits; padding above for the 10% lift.
        val tiles = LinearLayout(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP; clipChildren = false; clipToPadding = false
            setPadding(0, dp(LIFT_ROOM), 0, 0)
        }
        fun showArt(p: Profile, item: org.json.JSONObject?) {
            if (generation != pickerGeneration || selected.id != p.id) return
            val url = item?.optString("_id")?.let(Images::backgroundFor) ?: return
            Images.load(url, art, resources.displayMetrics.widthPixels, urgent = true) {
                val bitmap = (art.drawable as? BitmapDrawable)?.bitmap ?: return@load
                background({ Images.frost(bitmap, 160) }) { result ->
                    if (generation == pickerGeneration && selected.id == p.id && art.tag == url)
                        result.getOrNull()?.let { art.setImageBitmap(it); art.alpha = 0.5f }
                }
            }
        }
        val recent = mutableMapOf<String, org.json.JSONObject?>()
        fun focus(p: Profile) {
            selected = p
            if (p.id !in recent) { art.tag = null; art.setImageResource(R.drawable.onboarding_scene); art.alpha = 0.42f }
            else showArt(p, recent[p.id])
        }
        profiles.forEach { p ->
            val signedOut = Profiles.signedOut(this, p.id).takeIf { it }
                ?.let { text(R.string.profiles_sign_in_again, SMALL, color = TUNGSTEN).apply { gravity = Gravity.CENTER } }
            tiles.addView(tile(p, signedOut) { focus(p) }.apply {
                setOnClickListener { enter(p) }
                setOnLongClickListener { showMenu(p); true }
            }, LinearLayout.LayoutParams(dp(124), -2).apply { marginStart = dp(10); marginEnd = dp(10) })
            background({
                val items = Stremio.savedLibrary(p.authKey) ?: Stremio.library(p.authKey)
                Library.continueWatching(items).firstOrNull()
                    ?: items.filter { !it.optJSONObject("state")?.optString("lastWatched").isNullOrBlank() }
                        .maxByOrNull { it.optJSONObject("state")?.optString("lastWatched").orEmpty() }
            }) { result ->
                if (generation != pickerGeneration) return@background
                val item = result.getOrNull()
                recent[p.id] = item
                showArt(p, item)
            }
        }
        if (profiles.size < Profiles.MAX) {
            tiles.addView(tile(null, null) {}.apply { setOnClickListener { showName() } },
                LinearLayout.LayoutParams(dp(124), -2).apply { marginStart = dp(10); marginEnd = dp(10) })
        }
        val content = FrameLayout(this).apply {
            addView(brand(), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
                leftMargin = dp(PAD); topMargin = dp(31)
            })
            addView(TextClock(this@ProfilesActivity).apply {
                format12Hour = "h:mm a"; format24Hour = "HH:mm"; textSize = SMALL; setTextColor(TEXT_2)
            }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
                rightMargin = dp(PAD); topMargin = dp(39)
            })
            addView(text(R.string.profiles_whos_here, 38f, serif = true).onArt().apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(118) })
            addView(tiles, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(190 - LIFT_ROOM) })
            addView(chip(R.string.manage_profiles).apply {
                setOnClickListener {
                    choose(getString(R.string.manage_profiles), profiles.map { it.name }) { i -> showMenu(profiles[i]) }
                }
            }, FrameLayout.LayoutParams(-2, dp(30), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(50) })
            addView(keyHint(getString(R.string.profiles_hold_ok), getString(R.string.profiles_hold_ok_does)),
                FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(20) })
        }
        setWindowed(content, art)
        tiles.getChildAt(profiles.indexOf(selected)).requestFocus()
    }

    private fun tile(profile: Profile?, last: TextView?, focused: () -> Unit): View {
        val add = profile == null
        val face = text(if (add) "+" else profile?.name?.take(1)?.uppercase().orEmpty(), if (add) 42f else 48f,
            serif = !add, color = if (add) TEXT_2 else BASE).apply {
            gravity = Gravity.CENTER
            alpha = 0.6f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(profile?.color ?: GLASS)
                if (add) setStroke(dp(1), GLASS_EDGE, dp(2).toFloat(), dp(3).toFloat())
            }
        }
        val circle = FrameLayout(this).apply {
            clipChildren = false
            addView(face, FrameLayout.LayoutParams(dp(100), dp(100), Gravity.CENTER))
        }
        // No ring: like the top bar, a dot under the name marks the remote's portrait.
        val dot = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(TUNGSTEN) }
            visibility = View.INVISIBLE
        }
        val name = text(if (add) getString(R.string.action_add) else profile?.name.orEmpty().replaceFirstChar { it.titlecase() } + if (profile?.pin != null) "  🔒" else "",
            BODY, color = TEXT_2).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        return column(Gravity.CENTER_HORIZONTAL).apply {
            addView(circle, LinearLayout.LayoutParams(dp(112), dp(112)))
            addView(name, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            if (last != null) addView(last, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
            addView(dot, LinearLayout.LayoutParams(dp(5), dp(5)).apply { topMargin = dp(8); gravity = Gravity.CENTER_HORIZONTAL })
            isFocusable = true
            clipChildren = false
            setOnFocusChangeListener { _, has ->
                dot.visibility = if (has) View.VISIBLE else View.INVISIBLE
                circle.grow(has, 1.1f).start()
                face.alpha = if (has) 1f else 0.6f
                name.setTextColor(if (has) TEXT else TEXT_2)
                if (has) focused()
            }
        }
    }

    // ---------- edit a profile ----------

    private fun showMenu(p: Profile) {
        val items = listOfNotNull(
            getString(R.string.profiles_rename) to { withPin(p) { rename(p) } },
            getString(if (p.pin == null) R.string.profiles_set_pin else R.string.profiles_change_pin) to { withPin(p) { setPin(p) } },
            getString(R.string.profiles_colour) to { withPin(p) {
                choose(getString(R.string.profiles_portrait, p.name), listOf(R.string.colour_tungsten, R.string.colour_clay,
                    R.string.colour_sage, R.string.colour_lavender, R.string.colour_honey).map(::getString),
                    checked = Profiles.COLORS.indexOf(p.color)) { i ->
                    Profiles.update(this, p.id, color = Profiles.COLORS[i]); showPicker()
                }
            } },
            if (p.pin == null) null else getString(R.string.profiles_remove_pin) to {
                withPin(p) { Profiles.update(this, p.id, clearPin = true); showPicker() }
            },
            getString(R.string.profiles_remove) to { withPin(p) { showPicker(); confirmRemove(p) } },
        )
        choose(p.name, items.map { it.first }) { i -> items[i].second() }
    }

    /** Runs [then] straight away, or once the profile's PIN is typed, so a locked profile can't be changed around it. */
    private fun withPin(p: Profile, then: () -> Unit) {
        val pin = p.pin ?: return then()
        askPin(getString(R.string.profiles_enter_pin, p.name), ::showPicker) { (it == pin).also { ok -> if (ok) then() } }
    }

    private fun setPin(p: Profile) {
        askPin(getString(R.string.profiles_choose_pin, p.name), ::showPicker) { first ->
            askPin(getString(R.string.profiles_pin_again), ::showPicker, getString(R.string.profiles_pin_mismatch)) { second ->
                (second == first).also { same ->
                    if (same) {
                        val wasActive = Profiles.active(this)?.id == p.id
                        Profiles.update(this, p.id, pin = first)
                        if (wasActive) clearWatchNextAfterInvalidation()
                        showPicker()
                    }
                }
            }
            true
        }
    }

    private fun rename(p: Profile) {
        ++pickerGeneration
        backTo = ::showPicker
        val previewName = text(p.name, BODY, bold = true).apply { gravity = Gravity.CENTER }
        val avatar = onboardingAvatar(p.name.firstOrNull()?.uppercase().orEmpty(), 100, p.color)
        val error = text("", SMALL, color = TUNGSTEN)
        val (name, keyboard, firstKey) = nameEntry(p.name) { typed ->
            previewName.text = typed
            avatar.text = typed.firstOrNull()?.uppercase().orEmpty()
            error.text = ""
        }
        val save = onboardingButton(getString(R.string.profiles_save))
        val go = {
            name.text.toString().trim().takeIf { it.isNotEmpty() }
                ?.let { Profiles.update(this, p.id, name = it); showPicker() }
                ?: run { error.text = getString(R.string.profiles_name_to_save) }
        }
        name.setOnEditorActionListener { _, _, event -> if (event == null) go(); true }
        save.setOnClickListener { go() }
        val copy = column(Gravity.START,
            text(getString(R.string.profiles_rename_title, p.name), SERIF_TITLE, serif = true),
            text(R.string.profiles_rename_desc, BODY, color = TEXT_2).marginTop(4),
            name.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(38)).apply { topMargin = dp(16) } },
            keyboard.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) } },
            error.marginTop(5),
            save.marginTop(7),
        ).apply { gravity = Gravity.CENTER_VERTICAL }
        val preview = column(Gravity.CENTER, avatar, previewName.marginTop(16)).apply { gravity = Gravity.CENTER }
        setWindowed(onboardingFrame("", 0, 0, copy, View(this), dp(0), 1f, 0f), onboardingBackdrop())
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        firstKey.requestFocus()
    }

    /**
     * Four digit boxes for a TV remote: Up/Down turn the focused digit, Left/Right move between boxes, number keys
     * type and move on. OK (or the fourth number key) hands the PIN to [check]; false shakes the boxes and clears them.
     */
    private fun askPin(title: String, back: () -> Unit, errorMessage: String = getString(R.string.profiles_pin_wrong), check: (String) -> Boolean) {
        backTo = back
        val digits = IntArray(4) { -1 }
        var at = 0
        val boxes = List(4) {
            text("", 34f, bold = true).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(64), dp(76)).apply { marginStart = dp(8); marginEnd = dp(8) }
            }
        }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER; isFocusable = true; boxes.forEach { addView(it) } }
        val error = text("", BODY, color = TEXT)
        fun draw() = boxes.forEachIndexed { i, b ->
            b.text = when {
                digits[i] < 0 -> ""
                i == at -> "${digits[i]}"
                else -> "•"
            }
            b.background = glass(14, i == at)
        }
        fun submit() {
            if (digits.any { it < 0 }) return
            if (check(digits.joinToString("") { "$it" })) return
            digits.fill(-1); at = 0; draw()
            error.text = errorMessage
            row.shake()
        }
        row.setOnKeyListener { _, code, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            error.text = ""
            when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> digits[at] = (digits[at] + 1).mod(10)
                KeyEvent.KEYCODE_DPAD_DOWN -> digits[at] = if (digits[at] <= 0) 9 else digits[at] - 1
                KeyEvent.KEYCODE_DPAD_LEFT -> at = maxOf(0, at - 1)
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (digits[at] >= 0) at = minOf(3, at + 1)
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                    digits[at] = code - KeyEvent.KEYCODE_0
                    if (at < 3) at++ else { draw(); submit(); return@setOnKeyListener true }
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { submit(); return@setOnKeyListener true }
                else -> return@setOnKeyListener false
            }
            draw()
            true
        }
        draw()
        val content = column(Gravity.CENTER_HORIZONTAL,
            text(title, SERIF_TITLE, bold = true, serif = true),
            row.marginTop(36),
            error.marginTop(12),
            text(R.string.profiles_pin_keys, SMALL, color = TEXT_2).marginTop(28),
        ).apply { gravity = Gravity.CENTER }
        setWindowed(content, onboardingBackdrop())
        row.requestFocus()
    }

    private fun confirmRemove(p: Profile) {
        choose(getString(R.string.profiles_remove_title, p.name), listOf(getString(R.string.action_cancel), getString(R.string.action_remove)),
            getString(R.string.profiles_remove_desc, p.name)) { i ->
            if (i == 0) return@choose
            val wasActive = Profiles.active(this)?.id == p.id
            Profiles.remove(this, p.id)
            if (wasActive) clearWatchNextAfterInvalidation()
            if (p.id == originProfileId) originProfileId = null
            background({ Http.forget() }) {}
            // Best effort; the TV forgets the profile either way. A sign-in another profile still uses stays signed in.
            if (Profiles.all(this).none { it.authKey == p.authKey }) {
                ProgressSaves.forget(p.authKey)
                background({ Stremio.logout(p.authKey) }) {}
            }
            if (Profiles.all(this).isEmpty()) showName() else showPicker()
        }
    }

    // ---------- add a profile ----------

    private fun showName() {
        ++pickerGeneration
        ++signInGeneration // a sign-in still on the way is left behind
        backTo = if (Profiles.all(this).isEmpty()) null else ::showPicker
        signingIn = false
        waitingCode = null
        val first = Profiles.all(this).isEmpty()
        val previewName = text(draftName, BODY, bold = true).apply { gravity = Gravity.CENTER }
        val avatar = onboardingAvatar(draftName.firstOrNull()?.uppercase().orEmpty(), 100, draftColor)
        val error = text("", SMALL, color = TUNGSTEN)
        val next = onboardingButton(getString(R.string.profiles_continue))
        val go: () -> Unit = {
            // Captured by nameEntry's onDone key and by next/IME action below.
            var nameText = ""
            (nameInput?.text?.toString() ?: "").trim().takeIf { it.isNotEmpty() }
                ?.replaceFirstChar { it.titlecase() }?.let { draftName = it; nameText = it }
                ?: run { error.text = getString(R.string.profiles_name_to_continue) }
            if (nameText.isNotEmpty()) showSignIn(nameText)
        }
        val (name, keyboard, firstKey) = nameEntry(draftName, onDone = go) { typed ->
            previewName.text = typed
            avatar.text = typed.firstOrNull()?.uppercase().orEmpty()
            error.text = ""
        }
        name.setOnEditorActionListener { _, _, event -> if (event == null) go(); true }
        next.setOnClickListener { go() }
        val swatches = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val marks = mutableListOf<TextView>()
        Profiles.COLORS.forEachIndexed { index, color ->
            val mark = text(if (draftColor == color) "✓" else "", SMALL, bold = true, color = BASE).apply {
                gravity = Gravity.CENTER
                isFocusable = true
                fun face(focused: Boolean) = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(color)
                    if (focused) setStroke(dp(2), TUNGSTEN)
                }
                background = face(false)
                setOnFocusChangeListener { view, focused -> view.background = face(focused) }
                setOnClickListener {
                    draftColor = color
                    avatar.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
                    marks.forEachIndexed { i, view -> view.text = if (i == index) "✓" else "" }
                }
            }
            marks += mark
            swatches.addView(mark, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(8) })
        }
        val copy = column(Gravity.START,
            text(if (first) R.string.profiles_welcome else R.string.profiles_new, SERIF_TITLE, serif = true),
            text(R.string.profiles_name_colour, BODY, color = TEXT_2).marginTop(4),
            name.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(38)).apply { topMargin = dp(16) } },
            keyboard.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) } },
            caps(R.string.profiles_portrait_colour, TUNGSTEN).marginTop(13),
            swatches.marginTop(7),
            error.marginTop(5),
            next.marginTop(7),
        ).apply { gravity = Gravity.CENTER_VERTICAL }
        val preview = column(Gravity.CENTER,
            avatar,
            previewName.marginTop(16),
        ).apply { gravity = Gravity.CENTER }
        val content = onboardingFrame(step(1, if (first) 2 else 3), 1, if (first) 2 else 3, copy, View(this), dp(0), 1f, 0f)
        setWindowed(content, posterWallBackdrop())
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        firstKey.requestFocus()
    }

    /**
     * The name box and its remote keyboard: letters, a one-shot ⇧ (on while the box is empty, so names start with a
     * capital), space, ⌫ and the system keyboard. [changed] gets the text after every edit.
     */
    private fun nameEntry(initial: String, onDone: (() -> Unit)? = null, changed: (String) -> Unit): Triple<EditText, View, View> {
        val name = EditText(this).apply {
            hint = getString(R.string.profiles_your_name)
            textSize = BODY
            setTextColor(TEXT)
            setHintTextColor(TEXT_3)
            setPadding(dp(14), 0, dp(14), 0)
            background = glass(8)
            setOnFocusChangeListener { v, has ->
                v.background = glass(8, has)
                if (has) v.post { val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager; if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) imm.showSoftInput(v, android.view.inputmethod.InputMethodManager.SHOW_FORCED) } else (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
            }
            setSingleLine()
            showSoftInputOnFocus = false
            imeOptions = EditorInfo.IME_ACTION_DONE
            setText(initial)
            setSelection(initial.length)
            setOnClickListener {
                showSoftInputOnFocus = true
                post { requestFocus(); val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager; if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) imm.showSoftInput(this, android.view.inputmethod.InputMethodManager.SHOW_FORCED) }
            }
        }
        nameInput = name
        val keyboard = column(Gravity.START).apply {
            setPadding(dp(8), dp(8), dp(8), dp(8)); background = glass(10)
        }
        val keys = mutableListOf<TextView>()
        fun key(label: String, row: LinearLayout, width: Int = 1, action: () -> Unit) = text(label, SMALL, color = TEXT_2).apply {
            gravity = Gravity.CENTER
            rowFocus(6)
            setOnClickListener { action() }
            row.addView(this, LinearLayout.LayoutParams(0, -1, width.toFloat()).apply {
                if (row.childCount > 0) marginStart = dp(3)
            })
            keys += this
        }
        var upper = false
        val letterKeys = mutableListOf<TextView>()
        fun caps(on: Boolean) {
            upper = on
            letterKeys.forEach { it.text = if (on) it.text.toString().uppercase() else it.text.toString().lowercase() }
        }
        "abcdefghijklmnopqrstuvwxyz".chunked(6).forEach { letters ->
            keyboard.addView(LinearLayout(this).apply {
                letters.forEach { letter -> letterKeys += key(letter.toString(), this) {
                    val typed = if (upper) letter.uppercaseChar() else letter
                    if (upper) caps(false)
                    name.text.append(typed)
                } }
                // "yz" keeps the grid: empty cells fill the row instead of two keys stretched across it.
                repeat(6 - letters.length) { addView(View(context), LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(3) }) }
            }, LinearLayout.LayoutParams(-1, dp(KEY_H)).apply { if (keyboard.childCount > 0) topMargin = dp(3) })
        }
        keyboard.addView(LinearLayout(this).apply {
            key("⇧", this) { caps(!upper) }
            key(getString(R.string.search_space).uppercase(), this, 3) { name.text.append(" ") }
            key("⌫", this) { if (name.length() > 0) name.text.delete(name.length() - 1, name.length()) }
            if (onDone != null) key("✓", this) { onDone() }
        }, LinearLayout.LayoutParams(-1, dp(KEY_H)).apply { topMargin = dp(3) })
        caps(initial.isEmpty())
        name.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (s.isNullOrEmpty()) caps(true)
                changed(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        return Triple(name, keyboard, keys.first())
    }
    private fun numericEntry(onDone: (() -> Unit)? = null, changed: (String) -> Unit): Triple<EditText, View, View> {
        val entry = EditText(this).apply {
            textSize = BODY
            setTextColor(TEXT)
            setHintTextColor(TEXT_3)
            setPadding(dp(14), 0, dp(14), 0)
            background = glass(8)
            setOnFocusChangeListener { v, has ->
                v.background = glass(8, has)
                if (has) v.post { val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager; if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) imm.showSoftInput(v, android.view.inputmethod.InputMethodManager.SHOW_FORCED) } else (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
            }
            setSingleLine()
            showSoftInputOnFocus = false
            imeOptions = EditorInfo.IME_ACTION_DONE
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setOnClickListener {
                showSoftInputOnFocus = true
                post { requestFocus(); val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager; if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) imm.showSoftInput(this, android.view.inputmethod.InputMethodManager.SHOW_FORCED) }
            }
        }
        nameInput = entry
        val keyboard = column(Gravity.START).apply {
            setPadding(dp(8), dp(8), dp(8), dp(8)); background = glass(10)
        }
        val keys = mutableListOf<TextView>()
        fun key(label: String, row: LinearLayout, action: () -> Unit) = text(label, SMALL, color = TEXT_2).apply {
            gravity = Gravity.CENTER
            rowFocus(6)
            setOnClickListener { action() }
            row.addView(this, LinearLayout.LayoutParams(0, -1, 1f).apply {
                if (row.childCount > 0) marginStart = dp(3)
            })
            keys += this
        }
        listOf("123", "456", "789").forEach { digits ->
            keyboard.addView(LinearLayout(this).apply {
                digits.forEach { d -> key(d.toString(), this) { entry.text.append(d) } }
            }, LinearLayout.LayoutParams(-1, dp(KEY_H)).apply { if (keyboard.childCount > 0) topMargin = dp(3) })
        }
        keyboard.addView(LinearLayout(this).apply {
            key("⌫", this) { if (entry.length() > 0) entry.text.delete(entry.length() - 1, entry.length()) }
            key("0", this) { entry.text.append('0') }
            if (onDone != null) key("✓", this) { onDone() }
        }, LinearLayout.LayoutParams(-1, dp(KEY_H)).apply { topMargin = dp(3) })
        entry.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                changed(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        return Triple(entry, keyboard, keys.first())
    }


    /** Sign-in screen: the user enters their 10-character ZenStream access code with the TV remote. */
    private fun showSignIn(name: String, again: Profile? = null) {
        ++pickerGeneration
        nameInput = null
        backTo = if (again != null) ::showPicker else ::showName
        signingIn = true
        val request = ++signInGeneration

        val status = text("", SMALL, color = TUNGSTEN)
        // Mutable ref so the "✓" key (created before attemptSignIn is defined) can call it.
        var doSubmit: (() -> Unit) = {}
        val (codeEntry, keyboard, firstKey) = numericEntry(onDone = { doSubmit() }) { status.text = "" }
        codeEntry.filters = arrayOf(android.text.InputFilter.LengthFilter(10))

        val submit = onboardingButton(getString(R.string.profiles_continue))

        fun attemptSignIn() {
            val code = codeEntry.text.toString().trim()
            if (code.length != 10) {
                status.text = getString(R.string.zenstream_code_invalid)
                return
            }
            status.text = getString(R.string.zenstream_signing_in)
            submit.isEnabled = false
            val req = request
            background({ ZenStream.verifyCode(code) }) { result ->
                if (req != signInGeneration) return@background
                submit.isEnabled = true
                val token = result.getOrNull()
                if (token != null) {
                    ZenStream.authToken = token
                    getSharedPreferences("zenstream_auth", MODE_PRIVATE).edit()
                        .putString("auth_token", token)
                        .putString("rd_key", ZenStream.rdKey ?: "")
                        .putString("sub_end", ZenStream.subEnd ?: "")
                        .apply()
                    signingIn = false
                    signedIn(name, token, again)
                } else {
                    status.text = when (result.exceptionOrNull()) {
                        is ZenStream.CodeDisabledException -> getString(R.string.zenstream_code_disabled)
                        is ZenStream.CodeExpiredException  -> getString(R.string.zenstream_code_expired)
                        else                               -> getString(R.string.zenstream_code_invalid)
                    }
                }
            }
        }

        doSubmit = ::attemptSignIn
        codeEntry.setOnEditorActionListener { _, _, event -> if (event == null) attemptSignIn(); true }
        submit.setOnClickListener { attemptSignIn() }

        val back = chip(R.string.profiles_back)
        back.setOnClickListener { signingIn = false; if (again != null) showPicker() else showName() }

        val avatar = column(Gravity.CENTER,
            onboardingAvatar(name.take(1).uppercase(), 80, again?.color ?: draftColor),
            text(name.replaceFirstChar { it.titlecase() }, BODY, bold = true).marginTop(14),
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(15), dp(20), dp(15), dp(20))
            background = glass(14)
        }

        val steps = column(Gravity.START,
            text(getString(R.string.profiles_connect), 40f, serif = true).onArt(),
            text(getString(R.string.zenstream_enter_code_hint), BODY, color = TEXT_2).onArt().marginTop(10),
            codeEntry.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(38)).apply { topMargin = dp(20) } },
            keyboard.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) } },
            status.marginTop(6),
            submit.marginTop(10),
        ).apply { gravity = Gravity.CENTER_VERTICAL }

        val first = Profiles.all(this).isEmpty()
        val total = if (again != null || first) 2 else 3
        val content = onboardingFrame(
            if (again != null) getString(R.string.profiles_step_sign_in) else step(2, total),
            if (again != null) 1 else 2, total, avatar, steps, dp(55), 0f, 1f, dp(300)
        )
        content.addView(back, FrameLayout.LayoutParams(-2, dp(32), Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = dp(PAD); bottomMargin = dp(40)
        })
        setWindowed(content, posterWallBackdrop())
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        firstKey.requestFocus()
    }

    /** Country selection after sign-in: picks the OmniCatalog to use for content. */
    private fun showCountryPicker(profile: Profile, token: String) {
        ++pickerGeneration
        backTo = { openHome(profile) }

        val status = text(R.string.zenstream_loading_countries, SMALL, color = TEXT_2).apply {
            gravity = Gravity.CENTER
        }
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(PAD), 0, dp(PAD), dp(PAD))
        }
        val scroll = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
            addView(grid)
        }
        val content = FrameLayout(this).apply {
            addView(brand(), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
                leftMargin = dp(PAD); topMargin = dp(31)
            })
            addView(text(R.string.zenstream_pick_country, 38f, serif = true).apply {
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(96) })
            addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
            addView(scroll, FrameLayout.LayoutParams(-1, -1).apply { topMargin = dp(185) })
        }
        setWindowed(content, posterWallBackdrop())

        background({ ZenStream.getCountries(token) }) { result ->
            val countries = result.getOrElse { emptyList() }
            if (countries.isEmpty()) {
                status.text = getString(R.string.zenstream_country_failed)
                return@background
            }
            status.visibility = View.GONE
            countries.chunked(5).forEach { row ->
                val rowLayout = LinearLayout(this).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    clipChildren = false; clipToPadding = false
                }
                row.forEach { country ->
                    val flag = countryFlag(country["code"] ?: "")
                    val name = country["name"] ?: ""
                    val url  = country["omnicatalog_url"] ?: ""
                    rowLayout.addView(countryTile(flag, name) {
                        status.text = getString(R.string.zenstream_loading_catalog)
                        status.visibility = View.VISIBLE
                        scroll.visibility = View.GONE
                        background({
                            val omni      = ZenStream.fetchManifest(url)
                            val cinemeta  = ZenStream.fetchManifest("https://v3-cinemeta.strem.io/manifest.json")
                            val torrentioUrl = if (ZenStream.rdKey != null)
                                "https://torrentio.strem.fun/realdebrid=${ZenStream.rdKey}/manifest.json"
                            else
                                "https://torrentio.strem.fun/manifest.json"
                            val torrentio = ZenStream.fetchManifest(torrentioUrl)
                            Triple(omni, cinemeta, torrentio)
                        }) { addonResult ->
                            val (omni, cinemeta, torrentio) = addonResult.getOrNull()
                                ?: run {
                                    status.text = getString(R.string.zenstream_catalog_failed)
                                    scroll.visibility = View.VISIBLE
                                    Toast.makeText(this, R.string.zenstream_catalog_failed, Toast.LENGTH_SHORT).show()
                                    return@background
                                }
                            if (omni != null) {
                                ZenStream.selectedAddon = omni
                                ZenStream.tmdbRegion = country["tmdb_region"]?.takeIf { it.length == 2 }
                                ZenStream.addons = listOfNotNull(omni, cinemeta, torrentio)
                                openHome(profile)
                            } else {
                                status.text = getString(R.string.zenstream_catalog_failed)
                                scroll.visibility = View.VISIBLE
                                Toast.makeText(this, R.string.zenstream_catalog_failed, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }, LinearLayout.LayoutParams(dp(170), -2).apply {
                        marginEnd = dp(14); bottomMargin = dp(10)
                    })
                }
                grid.addView(rowLayout, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
            }
            scroll.visibility = View.VISIBLE
            (grid.getChildAt(0) as? android.view.ViewGroup)?.getChildAt(0)?.requestFocus()
        }
    }

    private fun countryTile(flag: String, name: String, onClick: () -> Unit): View {
        val face = text(flag, 42f).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = glass(14)
        }
        val label = text(name, SMALL, bold = true, color = TEXT_2).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        return column(Gravity.CENTER_HORIZONTAL, face, label.marginTop(10)).apply {
            isFocusable = true
            clipChildren = false
            setOnClickListener { onClick() }
            setOnFocusChangeListener { _, has ->
                face.background = glass(14, has)
                label.setTextColor(if (has) TEXT else TEXT_2)
                animate().scaleX(if (has) 1.14f else 1f).scaleY(if (has) 1.14f else 1f).setDuration(80).start()
            }
        }
    }

    private fun onboardingBackdrop(useLastFilm: Boolean = true) = ImageView(this).apply {
        setImageResource(R.drawable.onboarding_scene)
        scaleType = ImageView.ScaleType.CENTER_CROP
        // Dim, as the doc asks: the copy and code sit over it. A darkening filter, not alpha: the window has no
        // background, so a see-through backdrop would show the last frame instead of darkening.
        if (useLastFilm) setColorFilter(android.graphics.Color.argb(166, 14, 12, 10), android.graphics.PorterDuff.Mode.SRC_ATOP)
        if (useLastFilm) Profiles.active(this@ProfilesActivity)?.let { profile ->
            background({ Stremio.savedLibrary(profile.authKey)?.let(Library::continueWatching)?.firstOrNull()?.optString("_id") }) { result ->
                result.getOrNull()?.let(Images::backgroundFor)?.let { url -> Images.load(url, this, resources.displayMetrics.widthPixels) }
            }
        }
    }

    /**
     * Full-screen diagonal poster wall used behind the name/sign-in/country screens.
     * RecyclerView with StaggeredGridLayoutManager (4 rows, horizontal scroll) rotated -12°.
     * Falls back to plain black when Cinemeta is unreachable.
     */
    private fun posterWallBackdrop(): View {
        return ImageView(this).apply {
            setImageResource(R.drawable.onboarding_scene)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setColorFilter(android.graphics.Color.argb(166, 14, 12, 10), android.graphics.PorterDuff.Mode.SRC_ATOP)
        }
    }

    /** "step 1 of 3", the words above the dots of a setup. */
    private fun step(current: Int, total: Int) = getString(R.string.profiles_step, current, total)

    private fun onboardingFrame(step: String, current: Int, total: Int, left: View, right: View, gap: Int, leftWeight: Float,
                                rightWeight: Float, leftWidth: Int = 0) =
        android.widget.FrameLayout(this).apply {
            val body = LinearLayout(this@ProfilesActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(PAD), dp(68), dp(PAD), dp(35))
                addView(left, if (leftWidth > 0)
                    LinearLayout.LayoutParams(leftWidth, -2).apply { marginEnd = gap }
                else LinearLayout.LayoutParams(0, -1, leftWeight).apply { marginEnd = gap })
                addView(right, LinearLayout.LayoutParams(0, -1, rightWeight))
            }
            addView(body, android.widget.FrameLayout.LayoutParams(-1, -1))
            addView(LinearLayout(this@ProfilesActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(PAD), dp(31), dp(PAD), 0)
                addView(brand(), LinearLayout.LayoutParams(0, -2, 1f))
                if (step.isEmpty()) return@apply // a profile's own screens (rename) aren't part of a setup
                addView(text(getString(if (total > 2) R.string.profiles_step_new else R.string.profiles_step_welcome, step), SMALL, color = TEXT_2))
                repeat(total) { index -> addView(View(this@ProfilesActivity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(if (index < current) TUNGSTEN else GLASS_EDGE)
                    }
                }, LinearLayout.LayoutParams(dp(5), dp(5)).apply { marginStart = dp(5) }) }
            }, android.widget.FrameLayout.LayoutParams(-1, dp(58), Gravity.TOP))
        }

    private fun onboardingButton(label: String) = pill(label)

    private fun onboardingAvatar(initial: String, size: Int, color: Int = draftColor) = text(initial, if (size > 50) 48f else 19f,
        serif = true, color = BASE).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    private fun poll(name: String, code: String, startedAt: Long, again: Profile?, onStatus: (Failure?) -> Unit) {
        main.postDelayed({
            if (waitingCode != code) return@postDelayed
            background({ Stremio.readLink(code) }) { result ->
                if (waitingCode != code) return@background
                onStatus(result.exceptionOrNull()?.let(::failureOf))
                val key = result.getOrNull()
                when {
                    key != null -> {
                        waitingCode = null
                        signingIn = false
                        approved(name, key, again)
                    }
                    // ponytail: Stremio doesn't say when a code expires (waiting and expired look the same),
                    // so a fresh code every 5 minutes. Read the expiry if their API ever exposes it.
                    SystemClock.elapsedRealtime() - startedAt > 5 * 60_000 -> showSignIn(name, again)
                    else -> poll(name, code, startedAt, again, onStatus)
                }
            }
        }, 3_000)
    }

    /**
     * A code was approved. When that account is already another profile here (approved on a phone still signed in to
     * the other person), say so before going on. Each sign-in has its own key, so the accounts are compared by user id.
     */
    private fun approved(name: String, key: String, again: Profile?) {
        val others = Profiles.all(this).filter { it.id != again?.id }
        val request = signInGeneration
        background({
            others.firstOrNull { it.authKey == key } ?: Stremio.userId(key).let { account ->
                others.firstOrNull { runCatching { Stremio.userId(it.authKey) }.getOrNull() == account }
            }
        }) { result ->
            if (request != signInGeneration) return@background // Back during the check: no profile is made
            val same = result.getOrNull() ?: return@background signedIn(name, key, again) // unknown: don't hold anyone up
            choose(getString(R.string.profiles_same_account, same.name),
                listOf(getString(R.string.profiles_other_account), getString(R.string.profiles_continue_anyway)),
                getString(R.string.profiles_same_account_desc, name, same.name)) { i ->
                if (i == 0) showSignIn(name, again) else signedIn(name, key, again)
            }
        }
    }

    private fun signedIn(name: String, key: String, again: Profile?) {
        if (again != null) {
            Profiles.signIn(this, again.id, key)
            val profile = Profiles.all(this).first { it.id == again.id }
            showCountryPicker(profile, key)
            return
        }
        val profile = Profiles.add(this, name, key, draftColor)
        if (Profiles.all(this).size > 1) clearWatchNextAfterInvalidation()
        draftName = ""
        draftColor = Profiles.COLORS[0]
        showCountryPicker(profile, key)
    }

    // ---------- recommendations ----------

    /** Watchly is per person: the new profile sets up its own, connected to its own Stremio account. */
    private fun showWatchly(profile: Profile, sourceAddons: List<Addon>) {
        backTo = { openHome(profile) }
        val watchly = sourceAddons.firstOrNull { it.name.contains("watchly", ignoreCase = true) }
            ?: return showReady(profile)
        val configure = Uri.parse(watchly.transportUrl).let { "${it.scheme}://${it.authority}/configure" }
        val qr = ImageView(this).apply { setImageBitmap(qrBitmap(configure, dp(220))) }
        val done = onboardingButton(getString(R.string.profiles_continue_to_alder)).apply { setOnClickListener { openHome(profile) } }
        val steps = column(Gravity.START,
            text(getString(R.string.profiles_recommendations, profile.name), SERIF_TITLE, bold = true, serif = true),
            text(getString(R.string.profiles_watchly_steps, profile.name), BODY, color = TEXT_3).marginTop(16),
            done.marginTop(32),
        )
        setWindowed(onboardingFrame(step(3, 3), 3, 3, column(Gravity.CENTER,
            qr.apply { background = rounded(TEXT, 12) },
            text(profile.name, BODY, bold = true).marginTop(12)
        ).apply { gravity = Gravity.CENTER; setPadding(dp(22), dp(22), dp(22), dp(22)); background = glass(14) },
            steps, dp(52), 0.9f, 1.1f), onboardingBackdrop())
        done.requestFocus()
    }

    private fun showReady(profile: Profile) {
        backTo = { openHome(profile) }
        val done = onboardingButton(getString(R.string.profiles_continue_to_alder)).apply { setOnClickListener { openHome(profile) } }
        setWindowed(onboardingFrame(step(3, 3), 3, 3, column(Gravity.CENTER,
            onboardingAvatar(profile.name.take(1).uppercase(), 100, profile.color),
            text(profile.name, SERIF_TITLE, serif = true).marginTop(12)
        ).apply { gravity = Gravity.CENTER }, column(Gravity.START,
            text(R.string.profiles_all_set, 40f, serif = true),
            text(getString(R.string.profiles_ready, profile.name), BODY, color = TEXT_2).marginTop(12),
            done.marginTop(24)
        ).apply { gravity = Gravity.CENTER_VERTICAL }, dp(55), 0.9f, 1.1f), onboardingBackdrop())
        done.requestFocus()
    }

    companion object {
        const val UNLOCK = "unlock"
        const val LIFT_ROOM = 8 // dp above the portraits for the focused one's 10% lift and ring
        const val KEY_H = 25 // dp a key row on the name step, so Continue fits under the colours
    }

}

/**
 * The unlocked profile the picker may return to on Back, or null when no explicit unlocked origin exists.
 * Never falls back to a lone remaining profile or returns a PIN-locked one, so removing or locking the origin
 * (or launching the exported picker externally) cannot bypass a PIN.
 */
internal fun pickerReturnProfile(profiles: List<Profile>, originId: String?): Profile? =
    originId?.let { id -> profiles.firstOrNull { it.id == id && it.pin == null } }

/** True only when the launch intent carries a non-blank String title id for [DetailsActivity]. */
internal fun hasValidTitleId(intent: Intent?): Boolean =
    isValidTitleId { intent?.getStringExtra("id") }

internal fun isValidTitleId(readId: () -> String?): Boolean =
    !runCatching { readId() }.getOrNull().isNullOrBlank()

/** ISO 3166-1 alpha-2 code → flag emoji ("FR" → 🇫🇷). Returns 🌐 for unrecognised codes. */
internal fun countryFlag(code: String): String {
    if (code.length != 2) return "🌐"
    if (code.uppercase() == "WW") return "🌍"
    return code.uppercase().map { String(Character.toChars(0x1F1E6 + (it.code - 'A'.code))) }.joinToString("")
}



