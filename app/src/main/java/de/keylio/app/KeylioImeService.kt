package de.keylio.app

import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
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
    private var keyboardRoot: LinearLayout? = null
    private var spellSession: SpellCheckerSession? = null
    private var suggestionRow: LinearLayout? = null
    private var lastRequestedWord = ""
    private var pendingAutoWord: String? = null
    private var pendingAutoSequence = -1
    private var lastSuggestionSequence = -1
    private var spellSequence = 0
    private var nextWordMode = false
    private var currentSuggestions: List<String> = emptyList()
    private val learnedNextWords = mutableMapOf<String, MutableMap<String, Int>>()
    private val learningStore by lazy { CryptoStore(filesDir.resolve("prediction")) }
    private val learningHandler = Handler(Looper.getMainLooper())
    private val persistLearningRunnable = Runnable { persistLearnedWords() }
    private val prefs by lazy { getSharedPreferences("keylio_settings", Context.MODE_PRIVATE) }

    private fun settingInt(k: String, d: Int) = prefs.getInt(k, d)
    private fun settingBool(k: String, d: Boolean) = prefs.getBoolean(k, d)
    private fun isGermanInput(): Boolean = when (prefs.getString("language", "auto")) {
        "de" -> true
        "en" -> false
        else -> Locale.getDefault().language != "en"
    }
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
        // Keep the IME window inside the system-bar safe area. On Android 15+
        // edge-to-edge can otherwise move the keyboard underneath gesture/3-button nav.
        window?.window?.let { imeWindow ->
            if (Build.VERSION.SDK_INT >= 30) imeWindow.setDecorFitsSystemWindows(true)
            imeWindow.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            imeWindow.navigationBarColor = bg()
            if (Build.VERSION.SDK_INT >= 29) imeWindow.isNavigationBarContrastEnforced = false
        }
        createSpellChecker()
        loadLearnedWords()
        GermanPredictionModel.preload(this) {
            if (keyboardRoot != null && !sensitiveField) updateSuggestions()
        }
    }

    override fun onDestroy() {
        learningHandler.removeCallbacks(persistLearningRunnable)
        persistLearnedWords()
        spellSession?.close()
        spellSession = null
        super.onDestroy()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        Handler(Looper.getMainLooper()).post {
            if (keyboardRoot != null) {
                rebuildKeyboard()
                updateSuggestions()
            }
        }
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
        // Re-apply after the target app changes focus; some Android builds reset IME insets.
        window?.window?.let { imeWindow ->
            if (Build.VERSION.SDK_INT >= 30) imeWindow.setDecorFitsSystemWindows(true)
            imeWindow.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            imeWindow.navigationBarColor = bg()
        }
        val v = info?.inputType?.and(android.text.InputType.TYPE_MASK_VARIATION) ?: 0
        sensitiveField = v == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            v == android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            v == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            v == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        pendingAutoWord = null
        pendingAutoSequence = -1
        lastSuggestionSequence = -1
        lastRequestedWord = ""
        nextWordMode = false
        currentSuggestions = emptyList()
        shifted = settingBool("autoCapitalize", true) && shouldCapitalizeNext()
        spellSession?.close()
        createSpellChecker()
        rebuildKeyboard()
        Handler(Looper.getMainLooper()).postDelayed({ updateSuggestions() }, 100)
    }

    override fun onGetSuggestions(results: Array<out SuggestionsInfo>) {
        val info = results.firstOrNull() ?: return
        val suggestions = (0 until info.suggestionsCount).mapNotNull { info.getSuggestionAt(it) }
            .filter { it.isNotBlank() }.distinct().take(4)

        // Separate sequence IDs prevent a late spell-check response from correcting
        // a different word typed afterwards.
        if (info.cookie == 2 && info.sequence == pendingAutoSequence) {
            val autoWord = pendingAutoWord
            pendingAutoWord = null
            pendingAutoSequence = -1
            if (autoWord != null) {
                val attributes = info.suggestionsAttributes
                val isMisspelled = (attributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO) != 0 ||
                    (attributes and SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY) == 0
                val replacement = suggestions.firstOrNull()
                if (isMisspelled && replacement != null && !replacement.equals(autoWord, true) &&
                    settingBool("autoCorrect", true) && !sensitiveField) {
                    val before = currentInputConnection?.getTextBeforeCursor(autoWord.length + 1, 0)?.toString()
                    if (before == "$autoWord ") {
                        currentInputConnection?.beginBatchEdit()
                        currentInputConnection?.deleteSurroundingText(autoWord.length + 1, 0)
                        currentInputConnection?.commitText("$replacement ", 1)
                        currentInputConnection?.endBatchEdit()
                    }
                }
            }
            updateSuggestions()
            return
        }

        if (info.cookie != 1 || info.sequence != lastSuggestionSequence) return
        val activeWord = Regex("[\\p{L}]+$").find(
            currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        )?.value.orEmpty()
        if (activeWord != lastRequestedWord) return
        nextWordMode = false
        showSuggestions(suggestions)
    }

    override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo>) = Unit

    private fun requestSuggestions(word: String) {
        if (sensitiveField || !settingBool("suggestions", true) || word.length < 2) {
            showSuggestions(emptyList()); return
        }
        if (word == lastRequestedWord) return
        lastRequestedWord = word
        // Sofort lokale Vorschläge anzeigen; der System-Spellchecker darf sie anschließend ergänzen.
        showSuggestions(offlineWordSuggestions(word))
        val session = spellSession ?: return
        val sequence = ++spellSequence
        lastSuggestionSequence = sequence
        try { session.getSuggestions(arrayOf(TextInfo(word, 1, sequence)), 5, true) }
        catch (_: Exception) { showSuggestions(offlineWordSuggestions(word)) }
    }

    private fun updateSuggestions() {
        if (sensitiveField || !settingBool("suggestions", true)) {
            showSuggestions(emptyList())
            return
        }
        val before = currentInputConnection?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        val atWordBoundary = before.isNotEmpty() &&
            (before.last().isWhitespace() || before.last() in ".!?,;:")
        val word = if (atWordBoundary) "" else Regex("[\\p{L}]+$").find(before)?.value.orEmpty()
        if (word.isBlank()) {
            lastRequestedWord = ""
            lastSuggestionSequence = -1
            val previous = Regex("[\\p{L}]+$").find(before.trimEnd { it.isWhitespace() || it in ".!?,;:" })?.value.orEmpty()
            val predictions = predictNextWords(previous)
            nextWordMode = predictions.isNotEmpty()
            showSuggestions(predictions)
        } else {
            nextWordMode = false
            requestSuggestions(word)
        }
    }

    private fun offlineWordSuggestions(word: String): List<String> {
        if (!isGermanInput()) return emptyList()
        val known = listOf("aber","alle","also","andere","auch","auf","aus","bei","bin","bitte","das","dass","dein","dem","den","der","des","die","dir","doch","du","ein","eine","einen","er","es","euch","für","ganz","geben","geht","gerne","gibt","gut","haben","hallo","hat","heute","hier","ich","ihm","ihn","im","immer","in","ist","ja","jetzt","kein","kann","kannst","man","mehr","mich","mir","mit","morgen","muss","nach","nicht","noch","nur","oder","schon","sehr","sein","sind","so","über","und","uns","vom","von","vor","war","warum","was","weil","weiter","welche","wenn","wer","wie","wieder","wir","wird","wissen","zu","zum","zur")
        return (GermanPredictionModel.complete(word) + known.filter {
            it.startsWith(word.lowercase(Locale.GERMAN)) && it != word.lowercase(Locale.GERMAN)
        }).distinct().take(3)
    }

    private fun offlineCorrection(word: String): String? {
        val corrections = mapOf("isch" to "ich","ihc" to "ich","nciht" to "nicht","nichtt" to "nicht","dsa" to "das","daas" to "das","udn" to "und","uund" to "und","wiel" to "weil","wnen" to "wenn","dnan" to "dann","aslo" to "also","alos" to "also","teh" to "the","hte" to "the","adn" to "and","taht" to "that","thier" to "their","freind" to "friend")
        return corrections[word.lowercase(Locale.GERMAN)]
    }

    private fun applyOfflineCorrection(word: String) {
        val replacement = offlineCorrection(word) ?: return
        val before = currentInputConnection?.getTextBeforeCursor(word.length + 1, 0)?.toString()
        if (before == "$word ") {
            currentInputConnection?.beginBatchEdit()
            currentInputConnection?.deleteSurroundingText(word.length + 1, 0)
            currentInputConnection?.commitText("$replacement ", 1)
            currentInputConnection?.endBatchEdit()
        }
    }

    private fun predictNextWords(previous: String): List<String> {
        if (previous.isBlank() || !isGermanInput()) return emptyList()
        val seeds = mapOf(
            "ich" to listOf("bin", "habe", "möchte", "kann", "werde"),
            "du" to listOf("bist", "hast", "kannst", "möchtest", "wirst"),
            "er" to listOf("ist", "hat", "kann", "wird"),
            "sie" to listOf("ist", "hat", "kann", "sind"),
            "wir" to listOf("sind", "haben", "können", "werden"),
            "ihr" to listOf("seid", "habt", "könnt", "werdet"),
            "das" to listOf("ist", "war", "kann", "wird"),
            "es" to listOf("ist", "gibt", "war", "geht"),
            "man" to listOf("kann", "muss", "hat", "sollte"),
            "heute" to listOf("ist", "habe", "geht", "wird"),
            "morgen" to listOf("ist", "habe", "geht", "wird"),
            "bitte" to listOf("schön", "sehr", "nicht", "sag"),
            "danke" to listOf("dir", "schön", "für", "vielmals"),
            "hallo" to listOf("🙂", "zusammen", "wie", "guten"),
            "guten morgen" to listOf("😊", "zusammen", "wie", "ich"),
            "guten abend" to listOf("😊", "zusammen", "ich", "wie"),
            "vielen dank" to listOf("für", "dir", "🙂", "das"),
            "wie geht" to listOf("es", "das", "dir", "euch"),
            "ich bin" to listOf("heute", "gerade", "gleich", "schon"),
            "ich habe" to listOf("das", "eine", "noch", "heute"),
            "ich möchte" to listOf("gerne", "bitte", "das", "einen"),
            "ich kann" to listOf("dir", "das", "heute", "morgen"),
            "ich werde" to listOf("mich", "das", "dir", "heute"),
            "du bist" to listOf("der", "die", "das", "wirklich"),
            "du hast" to listOf("recht", "das", "eine", "heute"),
            "kannst du" to listOf("mir", "bitte", "das", "mal"),
            "können wir" to listOf("das", "uns", "heute", "morgen"),
            "ich brauche" to listOf("eine", "das", "deine", "noch"),
            "ich denke" to listOf("das", "wir", "du", "es"),
            "ich hoffe" to listOf("das", "es", "wir", "du"),
            "es gibt" to listOf("ein", "eine", "auch", "noch"),
            "das ist" to listOf("ein", "eine", "sehr", "nicht"),
            "das war" to listOf("ein", "sehr", "wirklich", "nicht"),
            "mach das" to listOf("bitte", "so", "noch", "fertig"),
            "bis später" to listOf("🙂", "dann", "und", "heute")
        )
        val context = currentInputConnection?.getTextBeforeCursor(160, 0)?.toString().orEmpty()
            .lowercase(Locale.getDefault())
        val tokens = Regex("[\\p{L}]+").findAll(context).map { it.value }.toList()
        val twoWordKey = if (tokens.size >= 2) "${tokens[tokens.lastIndex - 1]} ${tokens.last()}" else ""
        val oneWordKey = tokens.lastOrNull() ?: previous.lowercase(Locale.getDefault())
        val learned = if (settingBool("learnPredictions", true)) {
            (learnedNextWords[twoWordKey]?.entries ?: learnedNextWords[oneWordKey]?.entries)
                ?.sortedByDescending { it.value }?.map { it.key }.orEmpty()
        } else emptyList()
        val corpus = GermanPredictionModel.nextWords(oneWordKey, 3)
        val builtIn = (seeds[twoWordKey] ?: seeds[oneWordKey]).orEmpty()
        return (learned + builtIn + corpus).distinct().take(3)
    }

    private fun learnWordPair(beforeSpace: String) {
        if (sensitiveField || !settingBool("learnPredictions", true)) return
        val words = Regex("[\\p{L}]+").findAll(beforeSpace.lowercase(Locale.getDefault()))
            .map { it.value }.toList()
        if (words.size < 2) return
        val target = words.last()
        val context = if (words.size >= 3) "${words[words.lastIndex - 2]} ${words[words.lastIndex - 1]}"
            else words[words.lastIndex - 1]
        val counts = learnedNextWords.getOrPut(context) { mutableMapOf() }
        counts[target] = ((counts[target] ?: 0) + 1).coerceAtMost(9999)
        while (learnedNextWords.size > 2000) learnedNextWords.remove(learnedNextWords.keys.first())
        counts.entries.sortedByDescending { it.value }.drop(12).forEach { counts.remove(it.key) }
        learningHandler.removeCallbacks(persistLearningRunnable)
        learningHandler.postDelayed(persistLearningRunnable, 900)
    }

    private fun loadLearnedWords() {
        if (!settingBool("learnPredictions", true)) return
        val file = java.io.File(filesDir.resolve("prediction"), "learned_pairs.kdat")
        if (!file.exists()) return
        runCatching { learningStore.read("learned_pairs.kdat") }.getOrNull()?.lineSequence()?.forEach { line ->
            val parts = line.split('\t')
            if (parts.size == 3 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                val count = parts[2].toIntOrNull()?.coerceIn(1, 9999) ?: 0
                if (count > 0) learnedNextWords.getOrPut(parts[0]) { mutableMapOf() }[parts[1]] = count
            }
        }
    }

    private fun persistLearnedWords() {
        if (learnedNextWords.isEmpty()) return
        val serialized = learnedNextWords.entries.flatMap { (context, candidates) ->
            candidates.map { (word, count) -> "$context\t$word\t$count" }
        }.joinToString("\n")
        runCatching { learningStore.write("learned_pairs.kdat", serialized) }
    }

    private fun showSuggestions(values: List<String>) {
        val row = suggestionRow ?: return
        row.removeAllViews()
        currentSuggestions = values.take(3)
        if (sensitiveField || !settingBool("suggestions", true)) { row.visibility = View.GONE; currentSuggestions = emptyList(); return }
        row.visibility = View.VISIBLE
        val items = currentSuggestions
        if (items.isEmpty()) {
            row.addView(TextView(this).apply {
                text = "Keylio · Vorschläge erscheinen hier"
                textSize = 13f; gravity = Gravity.CENTER; setTextColor(fg())
            }, LinearLayout.LayoutParams(-1, dp(30)))
            return
        }
        items.forEach { candidate ->
            row.addView(key(candidate) {
                if (nextWordMode) {
                    val before = currentInputConnection?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
                    learnWordPair(before.trimEnd() + " " + candidate.trim())
                    currentInputConnection?.commitText(candidate.trim() + " ", 1)
                } else {
                    val before = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
                    val word = Regex("[\\p{L}]+$").find(before)?.value
                    if (!word.isNullOrEmpty()) {
                        currentInputConnection?.deleteSurroundingText(word.length, 0)
                        currentInputConnection?.commitText(candidate, 1)
                    }
                }
                nextWordMode = false
                lastRequestedWord = ""
                updateSuggestions()
            }, LinearLayout.LayoutParams(0, dp(34), 1f))
        }
    }

    override fun onCreateInputView(): View = buildKeyboard()

    private fun buildKeyboard(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(10))
            setBackgroundColor(bg())
            setOnApplyWindowInsetsListener { view, insets ->
                val bottomInset = if (Build.VERSION.SDK_INT >= 30) {
                    insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                } else {
                    @Suppress("DEPRECATION")
                    insets.systemWindowInsetBottom
                }
                // IME-Inset ist auf manchen Geräten 0, obwohl die Navigationsfläche sichtbar ist.
                view.setPadding(dp(4), dp(4), dp(4), maxOf(bottomInset, dp(28)) + dp(8))
                insets
            }
        }
        keyboardRoot = root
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
            val toolbar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(1), 0, dp(3))
            }
            if (settingBool("clipboardButton", true) && settingBool("clipboardHistory", true))
                toolbar.addView(toolbarKey("▤", "Zwischenablage") { showClipboardHistory() }, weight(1f))
            if (settingBool("showSaved", true))
                toolbar.addView(toolbarKey("Aa", "Gespeicherte Texte") { showSavedTexts() }, weight(1f))
            toolbar.addView(toolbarKey("K", "Keylio-Bibliothek") { openLibrary() }, weight(1f))
            toolbar.addView(toolbarKey("⚙", "Einstellungen") {
                startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, weight(1f))
            root.addView(toolbar)
        }

        suggestionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(1), 0, dp(1))
        }
        root.addView(suggestionRow)
        if (sensitiveField) suggestionRow?.visibility = View.GONE
        if (settingBool("numberRow", true) && !symbols) addSymbolRow(root, "1234567890")
        if (!symbols) {
            addLetterRow(root, "qwertzuiopü")
            addLetterRow(root, "asdfghjklöä")
            val third = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            third.addView(key("⇧") { shifted = !shifted; rebuildKeyboard() }, weight(1.15f))
            "yxcvbnm".forEach { third.addView(letterKey(it), weight(1f)) }
            third.addView(key("⌫") { currentInputConnection?.deleteSurroundingText(1, 0); updateSuggestions() }, weight(1.15f))
            root.addView(third)
            val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            bottom.addView(key("?123") { symbols = true; rebuildKeyboard() }, weight(1.05f))
            bottom.addView(key(",") { commit(","); updateSuggestions() }, weight(.75f))
            bottom.addView(spaceKey(), weight(3.8f))
            bottom.addView(key(".") { commit("."); updateSuggestions() }, weight(.75f))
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
        root.minimumHeight = dp((235 * settingInt("height", 100) / 100f).toInt())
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
            val autoUpper = settingBool("autoCapitalize", true) && shouldCapitalizeNext()
            commit(if (wasShifted || autoUpper) ch.uppercaseChar().toString() else ch.toString())
            shifted = false
            if (wasShifted) rebuildKeyboard() else updateSuggestions()
        }
        button.textSize = maxOf(settingInt("font", 18), 21).toFloat()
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

    private fun spaceKey(): Button = key("Keylio") { commitSpace() }

    private fun shouldCapitalizeNext(): Boolean {
        val before = currentInputConnection?.getTextBeforeCursor(8, 0)?.toString().orEmpty()
        return before.isBlank() || before.endsWith("\n") || Regex("[.!?]\\s*$").containsMatchIn(before)
    }

    private fun commitSpace() {
        val before = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        val word = Regex("[\\p{L}]+$").find(before)?.value
        if (nextWordMode && settingBool("spacebarPrediction", true) && currentSuggestions.isNotEmpty() && !sensitiveField) {
            // Wie bei SwiftKey übernimmt die Leertaste den mittleren der drei Vorschläge.
            val candidate = currentSuggestions.getOrElse(1) { currentSuggestions.first() }
            learnWordPair("$before$candidate")
            commit(candidate + " ")
        } else {
            if (!word.isNullOrBlank()) learnWordPair(before)
            commit(" ")
        }
        if (settingBool("autoCorrect", true) && !word.isNullOrBlank() && word.length >= 2 && !sensitiveField) {
            pendingAutoWord = word
            val sequence = ++spellSequence
            pendingAutoSequence = sequence
            val session = spellSession
            if (session != null) {
                try { session.getSuggestions(arrayOf(TextInfo(word, 2, sequence)), 5, true) }
                catch (_: Exception) {
                    if (pendingAutoSequence == sequence) {
                        pendingAutoWord = null
                        pendingAutoSequence = -1
                        applyOfflineCorrection(word)
                    }
                }
            } else {
                pendingAutoWord = null
                pendingAutoSequence = -1
                applyOfflineCorrection(word)
            }
            // Fallback nur für genau diese Anfrage, nie für ein späteres gleiches Wort.
            Handler(Looper.getMainLooper()).postDelayed({
                if (pendingAutoSequence == sequence && pendingAutoWord == word) {
                    pendingAutoWord = null
                    pendingAutoSequence = -1
                    applyOfflineCorrection(word)
                }
            }, 450)
        }
        lastRequestedWord = ""
        Handler(Looper.getMainLooper()).postDelayed({ updateSuggestions() }, 80)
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
        text = label; isAllCaps = false; textSize = maxOf(settingInt("font", 18), 18).toFloat()
        setTextColor(fg()); setPadding(0, 0, 0, 0)
        val outlined = prefs.getString("keyStyle", "filled") == "outlined"
        val primaryAction = label == "↵"
        val functionKey = label in setOf("?123", "ABC", "⇧", "⌫", ",", ".")
        val base = when {
            primaryAction -> accent()
            functionKey -> if (dark()) Color.rgb(75, 85, 101) else Color.rgb(232, 237, 245)
            outlined -> bg()
            dark() -> Color.rgb(62, 70, 83)
            else -> Color.WHITE
        }
        setTextColor(if (primaryAction) Color.WHITE else fg())
        background = GradientDrawable().apply {
            val opacity = (settingInt("keyOpacity", 100) * 255 / 100).coerceIn(0, 255)
            setColor(Color.argb(opacity, Color.red(base), Color.green(base), Color.blue(base)))
            cornerRadius = dp(if (prefs.getString("shape", "round") == "round") 12 else 3).toFloat()
            if (outlined) setStroke(dp(1), accent())
        }
        elevation = dp(1).toFloat()
        minHeight = dp((48 * settingInt("keyScale", 100) / 100f).toInt().coerceAtLeast(34))
        setOnClickListener {
            if (settingBool("vibration", true)) performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            if (settingBool("sound", false)) playSoundEffect(android.view.SoundEffectConstants.CLICK)
            action()
        }
    }

    private fun toolbarKey(label: String, description: String, action: () -> Unit): Button =
        key(label, action).apply {
            contentDescription = description
            textSize = 19f
            minHeight = dp(39)
            background = GradientDrawable().apply {
                setColor(if (dark()) Color.rgb(43, 51, 64) else Color.WHITE)
                cornerRadius = dp(13).toFloat()
            }
            elevation = dp(1).toFloat()
        }

    private fun weight(value: Float) = LinearLayout.LayoutParams(
        0, dp((46 * settingInt("keyScale", 100) / 100f).toInt().coerceAtLeast(34)), value
    ).apply {
        val margin = settingInt("spacing", 2)
        setMargins(dp(margin), dp(margin), dp(margin), dp(margin))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

}
