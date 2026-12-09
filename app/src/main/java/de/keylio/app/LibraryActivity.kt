package de.keylio.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

class LibraryActivity : Activity() {
    private lateinit var vault: VaultDatabase
    private lateinit var list: LinearLayout
    private lateinit var search: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = VaultDatabase(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 24, 20, 12) }
        root.addView(TextView(this).apply { text = "Keylio"; textSize = 30f; setTypeface(null, Typeface.BOLD) })
        root.addView(TextView(this).apply { text = "Deine lokale Text- und Codebibliothek"; textSize = 14f })
        search = EditText(this).apply { hint = "Texte durchsuchen"; setSingleLine(true); inputType = InputType.TYPE_CLASS_TEXT }
        root.addView(search)
        val actions = LinearLayout(this)
        actions.addView(Button(this).apply { text = "＋ Neuer Text"; setOnClickListener { editEntry(null) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(Button(this).apply { text = "Tastatur aktivieren"; setOnClickListener {
            startActivity(Intent("android.settings.INPUT_METHOD_SETTINGS"))
        } }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(actions)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = refresh()
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        refresh()
    }

    override fun onResume() { super.onResume(); if (::list.isInitialized) refresh() }

    private fun refresh() {
        list.removeAllViews()
        vault.list(search.text?.toString().orEmpty()).forEach { entry ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(8, 12, 8, 12) }
            row.addView(TextView(this).apply { text = (if (entry.pinned) "📌 " else "") + entry.title; textSize = 18f; setTypeface(null, Typeface.BOLD) })
            row.addView(TextView(this).apply { text = entry.category; textSize = 12f })
            val buttons = LinearLayout(this)
            buttons.addView(Button(this).apply { text = "Öffnen"; setOnClickListener { showText(entry) } })
            buttons.addView(Button(this).apply { text = "Bearbeiten"; setOnClickListener { editEntry(entry) } })
            buttons.addView(Button(this).apply { text = if (entry.pinned) "Lösen" else "Anheften"; setOnClickListener {
                vault.setPinned(entry, !entry.pinned); refresh()
            } })
            buttons.addView(Button(this).apply { text = "Löschen"; setOnClickListener {
                AlertDialog.Builder(this@LibraryActivity).setMessage("Eintrag wirklich löschen?")
                    .setNegativeButton("Abbrechen", null).setPositiveButton("Löschen") { _, _ -> vault.delete(entry); refresh() }.show()
            } })
            row.addView(buttons)
            list.addView(row)
            list.addView(android.view.View(this).apply { setBackgroundColor(0x22000000) },
                LinearLayout.LayoutParams(-1, 1))
        }
        if (list.childCount == 0) list.addView(TextView(this).apply {
            text = "Noch keine gespeicherten Texte. Tippe auf „Neuer Text“."
            setPadding(12, 24, 12, 24)
        })
    }

    private fun showText(entry: Entry) {
        val content = try { vault.text(entry) } catch (e: Exception) { "Fehler beim Lesen: ${e.message}" }
        val view = TextView(this).apply {
            text = content
            textSize = 15f
            setTextIsSelectable(true)
            setPadding(16, 12, 16, 12)
        }
        AlertDialog.Builder(this).setTitle(entry.title).setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton("Schließen", null)
            .setNeutralButton("Kopieren") { _, _ ->
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText(entry.title, content))
                Toast.makeText(this, "In Zwischenablage kopiert", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun editEntry(entry: Entry?) {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16, 8, 16, 8) }
        val title = EditText(this).apply { hint = "Titel"; setText(entry?.title.orEmpty()) }
        val category = EditText(this).apply { hint = "Kategorie"; setText(entry?.category.orEmpty()) }
        val body = EditText(this).apply {
            hint = "Text oder vollständigen Code einfügen"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            gravity = Gravity.TOP
            minLines = 10
            setText(entry?.let { vault.text(it) }.orEmpty())
        }
        panel.addView(title); panel.addView(category); panel.addView(body,
            LinearLayout.LayoutParams(-1, dp(280)))
        AlertDialog.Builder(this).setTitle(if (entry == null) "Neuer Eintrag" else "Eintrag bearbeiten")
            .setView(panel).setNegativeButton("Abbrechen", null)
            .setPositiveButton("Speichern") { _, _ ->
                try {
                    vault.save(title.text.toString(), category.text.toString(), body.text.toString(), entry?.id)
                    refresh()
                } catch (e: Exception) { Toast.makeText(this, e.message, Toast.LENGTH_LONG).show() }
            }.show()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}