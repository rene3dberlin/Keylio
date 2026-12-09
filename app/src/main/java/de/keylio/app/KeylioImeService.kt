package de.keylio.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class KeylioImeService : InputMethodService() {
    private var shifted = false
    private var symbols = false
    private var keyboardRoot: LinearLayout? = null

    override fun onCreateInputView(): View = buildKeyboard()

    private fun buildKeyboard(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(5), dp(4), dp(5))
            setBackgroundColor(Color.rgb(226, 230, 237))
        }
        keyboardRoot = root
        val toolbar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        toolbar.addView(key("Keylio ▤") { openLibrary() }, weight(1f))
        toolbar.addView(key("Gespeichert") { showSavedTexts() }, weight(1.25f))
        toolbar.addView(key("Clipboard +") { saveClipboardText() }, weight(1f))
        root.addView(toolbar)
        if (!symbols) {
            addLetterRow(root, "qwertzuiop")
            addLetterRow(root, "asdfghjkl")
            val third = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            third.addView(key("⇧") { shifted = !shifted; rebuildKeyboard() }, weight(1.15f))
            "yxcvbnm".forEach { ch -> third.addView(letterKey(ch), weight(1f)) }
            third.addView(key("⌫") { currentInputConnection?.deleteSurroundingText(1, 0) }, weight(1.15f))
            root.addView(third)
            val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            bottom.addView(key("?123") { symbols = true; rebuildKeyboard() }, weight(1.1f))
            bottom.addView(key("ä") { commit("ä") }, weight(0.85f))
            bottom.addView(key("ö") { commit("ö") }, weight(0.85f))
            bottom.addView(key("ü") { commit("ü") }, weight(0.85f))
            bottom.addView(key("Leer") { commit(" ") }, weight(3.2f))
            bottom.addView(key("↵") { commit("\n") }, weight(1.05f))
            root.addView(bottom)
        } else {
            addSymbolRow(root, "1234567890")
            addSymbolRow(root, "@#€%&-+()")
            addSymbolRow(root, "*/:;!?'\"")
            val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            bottom.addView(key("ABC") { symbols = false; rebuildKeyboard() }, weight(1f))
            bottom.addView(key("⌫") { currentInputConnection?.deleteSurroundingText(1, 0) }, weight(1f))
            bottom.addView(key(",") { commit(",") }, weight(0.8f))
            bottom.addView(key("Leer") { commit(" ") }, weight(3f))
            bottom.addView(key(".") { commit(".") }, weight(0.8f))
            bottom.addView(key("↵") { commit("\n") }, weight(1f))
            root.addView(bottom)
        }
        return root
    }

    private fun addLetterRow(root: LinearLayout, chars: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chars.forEach { ch -> row.addView(letterKey(ch), weight(1f)) }
        root.addView(row)
    }

    private fun addSymbolRow(root: LinearLayout, chars: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chars.forEach { ch -> row.addView(key(ch.toString()) { commit(ch.toString()) }, weight(1f)) }
        root.addView(row)
    }

    private fun letterKey(ch: Char) = key(if (shifted) ch.uppercaseChar().toString() else ch.toString()) {
        commit(if (shifted) ch.uppercaseChar().toString() else ch.toString())
        shifted = false
        if (keyboardRoot != null) rebuildKeyboard()
    }

    private fun rebuildKeyboard() {
        val old = keyboardRoot ?: return
        val fresh = buildKeyboard()
        (old.parent as? android.view.ViewGroup)?.let { parent ->
            val index = parent.indexOfChild(old)
            parent.removeViewAt(index)
            parent.addView(fresh, index)
        }
    }

    private fun showSavedTexts() {
        val entries = try { VaultDatabase(this).list() } catch (_: Exception) { emptyList() }
        if (entries.isEmpty()) {
            Toast.makeText(this, "Noch keine Texte gespeichert", Toast.LENGTH_SHORT).show()
            return
        }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8)) }
        val scroll = ScrollView(this)
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        entries.forEach { entry ->
            val item = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            item.addView(TextView(this).apply {
                text = (if (entry.pinned) "📌 " else "") + entry.title + if (entry.category.isNotBlank()) " · ${entry.category}" else ""
                textSize = 15f
                setPadding(dp(6), dp(12), dp(6), dp(12))
            }, weight(1f))
            item.addView(key("Einfügen") {
                try {
                    val value = VaultDatabase(this).text(entry)
                    currentInputConnection?.commitText(value, 1)
                    Toast.makeText(this, "Text eingefügt", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Text konnte nicht geladen werden: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }, weight(0.8f))
            rows.addView(item)
        }
        scroll.addView(rows)
        panel.addView(scroll, LinearLayout.LayoutParams(-1, dp(300)))
        AlertDialog.Builder(this).setTitle("Keylio – gespeicherte Texte")
            .setView(panel).setNegativeButton("Schließen", null)
            .setNeutralButton("Bibliothek öffnen") { _, _ -> openLibrary() }.show()
    }

    private fun saveClipboardText() {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val value = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (value.isNullOrEmpty()) {
            Toast.makeText(this, "Zwischenablage ist leer oder nicht zugänglich", Toast.LENGTH_SHORT).show()
            return
        }
        val title = android.widget.EditText(this).apply {
            hint = "Titel für den gespeicherten Text"
            setText("Clipboard ${java.text.SimpleDateFormat("dd.MM. HH:mm", java.util.Locale.GERMANY).format(java.util.Date())}")
        }
        AlertDialog.Builder(this).setTitle("In Keylio speichern").setMessage("${value.length} Zeichen werden lokal gespeichert.")
            .setView(title).setNegativeButton("Abbrechen", null)
            .setPositiveButton("Speichern") { _, _ ->
                try {
                    VaultDatabase(this).save(title.text.toString(), "Clipboard", value)
                    Toast.makeText(this, "Dauerhaft in Keylio gespeichert", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Speichern fehlgeschlagen: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    private fun openLibrary() {
        startActivity(Intent(this, LibraryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun commit(value: String) { currentInputConnection?.commitText(value, 1) }

    private fun key(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setPadding(0, 0, 0, 0)
        minHeight = dp(44)
        setOnClickListener { action() }
    }

    private fun weight(value: Float) = LinearLayout.LayoutParams(0, dp(46), value).apply {
        setMargins(dp(2), dp(2), dp(2), dp(2))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}