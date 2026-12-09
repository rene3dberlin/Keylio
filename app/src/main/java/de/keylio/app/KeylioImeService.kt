package de.keylio.app

import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SpellCheckerSession.SpellCheckerSessionListener
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import android.widget.*
import java.util.Locale
import kotlin.math.abs

class KeylioImeService : InputMethodService(), SpellCheckerSessionListener {
    private var shifted = false
    private var symbols = false
    private var sensitiveField = false
    private var keyboardRoot: SwipeRoot? = null
    private var spellSession: SpellCheckerSession? = null
    private var suggestionRow: LinearLayout? = null
    private var lastRequestedWord = ""
    private var pendingAutoWord: String? = null
    private var pendingSwipeWord: String? = null
    private val prefs by lazy { getSharedPreferences("keylio_settings", Context.MODE_PRIVATE) }

    private fun settingInt(k: String, d: Int) = prefs.getInt(k, d)
    private fun settingBool(k: String, d: Boolean) = prefs.getBoolean(k, d)
    private fun dark() = prefs.getString("theme", "system") == "dark" ||
        (prefs.getString("theme", "system") == "system" && (resources.configuration.uiMode and 0x30) == 0x20)
    private fun bg() = if (dark()) Color.rgb(27,31,39) else Color.rgb(226,230,237)
    private fun fg() = if (dark()) Color.WHITE else Color.rgb(30,35,43)
    private fun accent(): Int = when (prefs.getString("colorPreset", "blue")) {
        "purple" -> Color.rgb(125,90,190)
        "green" -> Color.rgb(48,135,105)
        "orange" -> Color.rgb(205,116,48)
        "graphite" -> Color.rgb(85,94,108)
        else -> Color.rgb(55,115,190)
    }

    override fun onCreate() {
        super.onCreate()
        createSpellChecker()
    }

    override fun onDestroy() {
        spellSession?.close()
        spellSession = null
        super.onDestroy()
    }

    private fun createSpellChecker() {
        try {
            val language = prefs.getString("language", "auto")
            val locale = when (language) {
                "en" -> Locale.ENGLISH
                "de" -> Locale.GERMAN
                else -> if (Locale.getDefault().language == "en") Locale.ENGLISH else Locale.GERMAN
            }
            val manager = getSystemService(Context.TEXT_SERVICES_MANAGER_SERVICE) as TextServicesManager
            spellSession = manager.newSpellCheckerSession(null, locale, this, true)
        } catch (_: Exception) {
            spellSession = null
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val v = info?.inputType?.and(android.text.InputType.TYPE_MASK_VARIATION) ?: 0
        sensitiveField = v == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            v == android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            v == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            v == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        pendingAutoWord = null
        pendingSwipeWord = null
        lastRequestedWord = ""
        spellSession?.close()
        createSpellChecker()
        rebuildKeyboard()
    }

    override fun onGetSuggestions(results: Array<out SuggestionsInfo>) {
        val info = results.firstOrNull() ?: return
        val suggestions = (0 until info.suggestionsCount).mapNotNull { info.getSuggestionAt(it) }
            .filter { it.isNotBlank() }.distinct().take(4)
        val autoWord = pendingAutoWord
        if (autoWord != null) {
            pendingAutoWord = null
            val replacement = suggestions.firstOrNull()
            if (replacement != null && !replacement.equals(autoWord, true) && settingBool("autoCorrect", false)) {
                val before = currentInputConnection?.getTextBeforeCursor(autoWord.length + 1, 0)?.toString()
                if (before == "$autoWord ") {
                    currentInputConnection?.deleteSurroundingText(autoWord.length + 1, 0)
                    currentInputConnection?.commitText("$replacement ", 1)
                }
            }
        }
        val swipeWord = pendingSwipeWord
        if (swipeWord != null) {
            pendingSwipeWord = null
            val candidate = suggestions.firstOrNull()
            if (candidate != null && !candidate.equals(swipeWord, true)) {
                showSuggestions(listOf(candidate) + suggestions.filterNot { it.equals(candidate, true) })
                return
            }
        }
        showSuggestions(suggestions)
    }

    override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo>) = Unit

    private fun requestSuggestions(word: String) {
        if (sensitiveField || !settingBool("suggestions", true) || word.length < 2) {
            showSuggestions(emptyList()); return
        }
        if (word == lastRequestedWord) return
        lastRequestedWord = word
        try { spellSession?.getSuggestions(arrayOf(TextInfo(word)), 5, true) } catch (_: Exception) {}
    }

    private fun updateSuggestions() {
        if (sensitiveField || !settingBool("suggestions", true)) return
        val before = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        val word = Regex("[\\p{L}]+$").find(before)?.value.orEmpty()
        if (word.isBlank()) { lastRequestedWord = ""; showSuggestions(emptyList()) }
        else requestSuggestions(word)
    }

    private fun showSuggestions(values: List<String>) {
        val row = suggestionRow ?: return
        row.removeAllViews()
        if (sensitiveField || !settingBool("suggestions", true)) { row.visibility = View.GONE; return }
        row.visibility = View.VISIBLE
        val items = values.take(4)
        if (items.isEmpty()) {
            row.addView(TextView(this).apply {
                text = "Keylio · Vorschläge erscheinen hier"
                textSize = 11f; gravity = Gravity.CENTER; setTextColor(fg())
            }, LinearLayout.LayoutParams(-1, dp(30)))
            return
        }
        items.forEach { candidate ->
            row.addView(key(candidate) {
                val before = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
                val word = Regex("[\\p{L}]+$").find(before)?.value
                if (!word.isNullOrEmpty()) {
                    currentInputConnection?.deleteSurroundingText(word.length, 0)
                    currentInputConnection?.commitText(candidate, 1)
                }
                lastRequestedWord = ""
                updateSuggestions()
            }, LinearLayout.LayoutParams(0, dp(34), 1f))
        }
    }

    override fun onCreateInputView(): View = buildKeyboard()

    private fun buildKeyboard(): View {
        val root = SwipeRoot(this)
        keyboardRoot = root
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(4), dp(4), dp(4), dp(4))
        root.setBackgroundColor(bg())
        root.onSwipe = { path ->
            if (!sensitiveField && settingBool("swipeTyping", true) && path.length >= 3) {
                currentInputConnection?.commitText(path, 1)
                pendingSwipeWord = path
                lastRequestedWord = ""
                requestSuggestions(path)
            }
        }
        val mode = prefs.getString("layoutMode", "normal")
        val widthPercent = settingInt("width", 100).coerceIn(70, 100)
        val actualWidth = if (mode == "compact") minOf(widthPercent, 82) else if (mode == "left" || mode == "right") minOf(widthPercent, 88) else widthPercent
        val windowGravity = when (mode) {
            "left" -> Gravity.BOTTOM or Gravity.LEFT
            "right" -> Gravity.BOTTOM or Gravity.RIGHT
            "compact" -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            else -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        root.layoutParams = android.widget.FrameLayout.LayoutParams(
            if (actualWidth >= 100) ViewGroup.LayoutParams.MATCH_PARENT else (resources.displayMetrics.widthPixels * actualWidth / 100),
            ViewGroup.LayoutParams.WRAP_CONTENT, windowGravity
        )

        if (sensitiveField) {
            root.addView(TextView(this).apply {
                text = "Sicheres Eingabefeld · Keylio-Speicher deaktiviert"
                textSize = 12f; gravity = Gravity.CENTER; setTextColor(fg())
                setPadding(0, dp(4), 0, dp(8))
            })
        } else {
            val toolbar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            toolbar.addView(key("Keylio ▤") { openLibrary() }, weight(1f))
            if (settingBool("showSaved", true)) toolbar.addView(key("Texte") { showSavedTexts() }, weight(.8f))
            if (settingBool("clipboardButton", true) && settingBool("clipboardHistory", true))
                toolbar.addView(key("Clipboard") { showClipboardHistory() }, weight(1f))
            toolbar.addView(key("⚙") {
                startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, weight(.5f))
            root.addView(toolbar)
        }

        suggestionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(1), 0, dp(1))
        }
        root.addView(suggestionRow)
        if (sensitiveField) suggestionRow?.visibility = View.GONE
        if (settingBool("numberRow", false) && !symbols) addSymbolRow(root, "1234567890")
        if (!symbols) {
            addLetterRow(root, "qwertzuiopü")
            addLetterRow(root, "asdfghjklöä")
            val third = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            third.addView(key("⇧") { shifted = !shifted; rebuildKeyboard() }, weight(1.15f))
            "yxcvbnm".forEach { third.addView(letterKey(it), weight(1f)) }
            third.addView(key("⌫") { currentInputConnection?.deleteSurroundingText(1, 0); updateSuggestions() }, weight(1.15f))
            root.addView(third)
            val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            bottom.addView(key("?123") { symbols = true; rebuildKeyboard() }, weight(1.1f))
            if (settingBool("umlauts", true)) {
                bottom.addView(key("ä") { commit("ä"); updateSuggestions() }, weight(.85f))
                bottom.addView(key("ö") { commit("ö"); updateSuggestions() }, weight(.85f))
                bottom.addView(key("ü") { commit("ü"); updateSuggestions() }, weight(.85f))
            }
            bottom.addView(spaceKey(), weight(3.2f))
            bottom.addView(key("↵") { commit("\n"); lastRequestedWord = ""; showSuggestions(emptyList()) }, weight(1.05f))
            root.addView(bottom)
        } else {
            addSymbolRow(root, "1234567890ß")
            addSymbolRow(root, "@#€%&-+()")
            addSymbolRow(root, "*/:;!?'\"")
            val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            bottom.addView(key("ABC") { symbols = false; rebuildKeyboard() }, weight(1f))
            bottom.addView(key("⌫") { currentInputConnection?.deleteSurroundingText(1, 0) }, weight(1f))
            bottom.addView(key(",") { commit(",") }, weight(.8f))
            bottom.addView(spaceKey(), weight(3f))
            bottom.addView(key(".") { commit(".") }, weight(.8f))
            bottom.addView(key("↵") { commit("\n") }, weight(1f))
            root.addView(bottom)
        }
        root.minimumHeight = dp((215 * settingInt("height", 100) / 100f).toInt())
        return root
    }

    private fun addLetterRow(root: LinearLayout, chars: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chars.forEach { row.addView(letterKey(it), weight(1f)) }
        root.addView(row)
    }

    private fun addSymbolRow(root: LinearLayout, chars: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chars.forEach { ch -> row.addView(key(ch.toString()) { commit(ch.toString()); updateSuggestions() }, weight(1f)) }
        root.addView(row)
    }

    private fun letterKey(ch: Char): Button {
        val shown = if (shifted) ch.uppercaseChar().toString() else ch.toString()
        val button = key(shown) {
            val wasShifted = shifted
            commit(if (wasShifted) ch.uppercaseChar().toString() else ch.toString())
            shifted = false
            if (wasShifted) rebuildKeyboard() else updateSuggestions()
        }
        button.tag = "keylio-letter:${ch.lowercaseChar()}"
        button.setOnLongClickListener {
            if (sensitiveField || !settingBool("longPressChars", true)) return@setOnLongClickListener true
            val options = specialChars(ch)
            if (options.size > 1) AlertDialog.Builder(this).setTitle("Sonderzeichen")
                .setItems(options) { _, which ->
                    val value = if (shifted) options[which].uppercase() else options[which]
                    currentInputConnection?.commitText(value, 1)
                    updateSuggestions()
                }.show()
            true
        }
        return button
    }

    private fun specialChars(ch: Char): Array<String> = when (ch.lowercaseChar()) {
        'a' -> arrayOf("ä","á","à","â","ã","å")
        'e' -> arrayOf("é","è","ê","ë")
        'i' -> arrayOf("í","ì","î","ï")
        'o' -> arrayOf("ö","ó","ò","ô","õ")
        'u' -> arrayOf("ü","ú","ù","û")
        's' -> arrayOf("ß","ś","š")
        'c' -> arrayOf("ç","ć","č")
        'n' -> arrayOf("ñ")
        else -> arrayOf(ch.toString())
    }

    private fun spaceKey(): Button {
        var downX = 0f
        var moved = false
        var lastStep = 0
        return key("Leer") { commitSpace() }.apply {
            setOnTouchListener { view, event ->
                if (!settingBool("cursorSwipe", true)) return@setOnTouchListener false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> { downX = event.x; moved = false; lastStep = 0; true }
                    MotionEvent.ACTION_MOVE -> {
                        val step = ((event.x - downX) / dp(12)).toInt()
                        if (abs(step) >= 1) {
                            moved = true
                            val delta = step - lastStep
                            if (delta != 0) moveCursor(delta)
                            lastStep = step
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) view.performClick()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> true
                    else -> true
                }
            }
        }
    }

    private fun commitSpace() {
        val before = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        val word = Regex("[\\p{L}]+$").find(before)?.value
        commit(" ")
        if (settingBool("autoCorrect", false) && !word.isNullOrBlank() && word.length >= 3 && !sensitiveField) {
            pendingAutoWord = word
            try { spellSession?.getSuggestions(arrayOf(TextInfo(word)), 5, true) } catch (_: Exception) { pendingAutoWord = null }
        }
        lastRequestedWord = ""
        updateSuggestions()
    }

    private fun moveCursor(delta: Int) {
        try {
            val extracted = currentInputConnection?.getExtractedText(ExtractedTextRequest(), 0) ?: return
            val start = (extracted.selectionStart + delta).coerceIn(0, extracted.text?.length ?: 0)
            val end = (extracted.selectionEnd + delta).coerceIn(0, extracted.text?.length ?: 0)
            currentInputConnection?.setSelection(start, end)
        } catch (_: Exception) {}
    }

    private fun rebuildKeyboard() {
        val old = keyboardRoot ?: return
        val parent = old.parent as? ViewGroup ?: return
        val index = parent.indexOfChild(old)
        val fresh = buildKeyboard()
        parent.removeViewAt(index)
        parent.addView(fresh, index)
    }

    private fun showSavedTexts() {
        if (sensitiveField) return
        val root = keyboardRoot ?: return
        root.removeAllViews()
        val header = panelHeader("Gespeicherte Texte") { rebuildKeyboard() }
        root.addView(header)
        val entries = runCatching { VaultDatabase(this).list().let { all ->
            val last = prefs.getLong("lastEntry", -1L)
            var sorted = all
            if (settingBool("recentFirst", true)) sorted = sorted.sortedByDescending { it.id == last }
            if (settingBool("pinnedFirst", true)) sorted = sorted.sortedWith(compareByDescending<Entry> { it.pinned }.thenByDescending { it.id == last })
            sorted
        } }.getOrElse { emptyList() }
        if (entries.isEmpty()) { addEmpty(root, "Noch keine gespeicherten Texte."); return }
        val scroll = ScrollView(this)
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        entries.forEach { entry ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply {
                text = (if (entry.pinned) "★ " else "") + entry.title
                textSize = 13f; setTextColor(fg()); setPadding(dp(8), dp(7), dp(4), dp(7))
            }, LinearLayout.LayoutParams(0, dp(44), 1f))
            row.addView(key("Einfügen") {
                runCatching { currentInputConnection?.commitText(VaultDatabase(this).text(entry), 1) }
                prefs.edit().putLong("lastEntry", entry.id).apply()
                rebuildKeyboard()
            }, LinearLayout.LayoutParams(dp(88), dp(40)))
            rows.addView(row)
        }
        scroll.addView(rows); root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun showClipboardHistory() {
        if (sensitiveField) return
        val root = keyboardRoot ?: return
        root.removeAllViews()
        root.addView(panelHeader("Zwischenablage-Verlauf") { rebuildKeyboard() })
        root.addView(key("＋ Aktuellen Inhalt sichern") { captureClipboard() })
        val limit = settingInt("clipboardLimit", 100)
        val entries = runCatching { VaultDatabase(this).clipboardHistory(limit) }.getOrElse { emptyList() }
        if (entries.isEmpty()) { addEmpty(root, "Noch keine Einträge. Speichere den aktuellen Inhalt über die Schaltfläche."); return }
        val scroll = ScrollView(this)
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        entries.forEach { entry ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(4), dp(5), dp(4)) }
            val preview = runCatching { VaultDatabase(this).text(entry) }.getOrDefault("")
            row.addView(TextView(this).apply {
                text = (if (entry.pinned) "★ " else "") + entry.title + "\n" + preview.take(110).replace("\n", " ")
                textSize = 12f; setTextColor(fg())
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(key("Einfügen") { currentInputConnection?.commitText(preview, 1); rebuildKeyboard() }, weight(1f))
            actions.addView(key(if (entry.pinned) "Lösen" else "Anheften") {
                VaultDatabase(this).setPinned(entry, !entry.pinned); showClipboardHistory()
            }, weight(1f))
            actions.addView(key("Löschen") { VaultDatabase(this).delete(entry); showClipboardHistory() }, weight(1f))
            row.addView(actions); rows.addView(row)
        }
        scroll.addView(rows); root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun captureClipboard() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val value = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (value.isNullOrBlank()) {
            Toast.makeText(this, "Zwischenablage ist leer oder nicht zugänglich", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            VaultDatabase(this).saveClipboard(value, settingInt("clipboardLimit", 100))
            Toast.makeText(this, "Lokal und verschlüsselt gespeichert", Toast.LENGTH_SHORT).show()
            showClipboardHistory()
        } catch (e: Exception) {
            Toast.makeText(this, "Speichern fehlgeschlagen: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun panelHeader(title: String, back: () -> Unit): LinearLayout {
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = title; textSize = 16f; setTextColor(fg()); setPadding(dp(8), dp(7), 0, dp(7))
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        header.addView(key("Zurück", back), LinearLayout.LayoutParams(dp(82), dp(40)))
        return header
    }

    private fun addEmpty(root: LinearLayout, message: String) {
        root.addView(TextView(this).apply { text = message; setTextColor(fg()); setPadding(dp(12), dp(16), dp(12), dp(16)) })
    }

    private fun saveClipboardText() = captureClipboard()
    private fun openLibrary() { startActivity(Intent(this, LibraryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    private fun commit(value: String) { currentInputConnection?.commitText(value, 1) }

    private fun key(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = settingInt("font", 14).toFloat()
        setTextColor(fg()); setPadding(0, 0, 0, 0)
        val outlined = prefs.getString("keyStyle", "filled") == "outlined"
        background = GradientDrawable().apply {
            val opacity = (settingInt("keyOpacity", 100) * 255 / 100).coerceIn(0, 255)
            val base = if (outlined) bg() else if (dark()) Color.rgb(62,70,83) else Color.WHITE
            setColor(Color.argb(opacity, Color.red(base), Color.green(base), Color.blue(base)))
            cornerRadius = dp(if (prefs.getString("shape", "round") == "round") 10 else 2).toFloat()
            if (outlined) setStroke(dp(1), accent())
        }
        minHeight = dp((42 * settingInt("keyScale", 100) / 100f).toInt().coerceAtLeast(30))
        setOnClickListener {
            if (settingBool("vibration", true)) performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            if (settingBool("sound", false)) playSoundEffect(android.view.SoundEffectConstants.CLICK)
            action()
        }
    }

    private fun weight(value: Float) = LinearLayout.LayoutParams(
        0, dp((46 * settingInt("keyScale", 100) / 100f).toInt().coerceAtLeast(34)), value
    ).apply {
        val margin = settingInt("spacing", 2)
        setMargins(dp(margin), dp(margin), dp(margin), dp(margin))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private inner class SwipeRoot(context: Context) : LinearLayout(context) {
        var onSwipe: ((String) -> Unit)? = null
        private var startX = 0f
        private var startY = 0f
        private var path = StringBuilder()
        private var swiping = false

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (!settingBool("swipeTyping", true) || sensitiveField) return super.dispatchTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX; startY = event.rawY
                    path = StringBuilder()
                    appendLetterAt(event.rawX, event.rawY)
                    swiping = false
                }
                MotionEvent.ACTION_MOVE -> {
                    appendLetterAt(event.rawX, event.rawY)
                    if (path.length >= 3 && (abs(event.rawX - startX) > dp(34) || abs(event.rawY - startY) > dp(28))) swiping = true
                    if (swiping) return true
                }
                MotionEvent.ACTION_UP -> {
                    appendLetterAt(event.rawX, event.rawY)
                    if (swiping && path.length >= 3) {
                        onSwipe?.invoke(path.toString())
                        path.clear()
                        swiping = false
                        return true
                    }
                    path.clear()
                    swiping = false
                }
                MotionEvent.ACTION_CANCEL -> { path.clear(); swiping = false }
            }
            return super.dispatchTouchEvent(event)
        }

        private fun appendLetterAt(x: Float, y: Float) {
            val found = findLetter(this, x, y) ?: return
            if (path.isEmpty() || path.last() != found) path.append(found)
        }

        private fun findLetter(group: ViewGroup, x: Float, y: Float): Char? {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child is ViewGroup) {
                    val nested = findLetter(child, x, y)
                    if (nested != null) return nested
                }
                val tag = child.tag as? String ?: continue
                if (!tag.startsWith("keylio-letter:")) continue
                val location = IntArray(2)
                child.getLocationOnScreen(location)
                if (x >= location[0] && x <= location[0] + child.width && y >= location[1] && y <= location[1] + child.height)
                    return tag.substringAfter(":").firstOrNull()
            }
            return null
        }
    }
}
