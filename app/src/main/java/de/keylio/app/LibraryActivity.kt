package de.keylio.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

class LibraryActivity : Activity() {
    private lateinit var vault: VaultDatabase
    private lateinit var list: LinearLayout
    private lateinit var search: EditText
    private var backupPassword: CharArray? = null
    private val searchExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var searchGeneration = 0

    companion object {
        private const val REQUEST_EXPORT = 4101
        private const val REQUEST_IMPORT = 4102
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = VaultDatabase(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(12)); setBackgroundColor(Color.rgb(244,247,252)) }
        root.addView(TextView(this).apply { text = "Keylio"; textSize = 30f; setTypeface(null, Typeface.BOLD); setTextColor(Color.rgb(25,34,50)); setPadding(dp(2), dp(4), 0, 0) })
        root.addView(TextView(this).apply { text = "Deine lokale Text- und Codebibliothek"; textSize = 13f; setTextColor(Color.rgb(111,124,145)); setPadding(dp(2), 0, 0, dp(14)) })
        search = EditText(this).apply { hint = "⌕  Texte durchsuchen"; setSingleLine(true); inputType = InputType.TYPE_CLASS_TEXT; textSize = 14f; setPadding(dp(14), dp(10), dp(14), dp(10)); background = panelShape(Color.WHITE, 14) }
        root.addView(styledButton().apply { text = "⚙ Tastatur & Design einstellen"; setOnClickListener { startActivity(Intent(this@LibraryActivity, SettingsActivity::class.java)) } })
        root.addView(search)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply { text = "＋ Neuer Text"; setOnClickListener { editEntry(null) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(Button(this).apply { text = "Tastatur aktivieren"; setOnClickListener {
            startActivity(Intent("android.settings.INPUT_METHOD_SETTINGS"))
        } }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(actions)
        root.addView(Button(this).apply {
            text = "Keylio als Standard-Tastatur wählen"
            setOnClickListener {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.showInputMethodPicker()
            }
        })
        val backupActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        backupActions.addView(Button(this).apply { text = "Backup erstellen"; setOnClickListener { askBackupPassword(true) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        backupActions.addView(Button(this).apply { text = "Backup importieren"; setOnClickListener { askBackupPassword(false) } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(backupActions)
        root.addView(TextView(this).apply {
            text = "Privat & offline · Backup ist passwortverschlüsselt und auf anderen Geräten wiederherstellbar."
            textSize = 11f
        })
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, dp(18)) }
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

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) {
            backupPassword?.fill('\u0000')
            backupPassword = null
            return
        }
        val uri = data.data ?: return
        val password = backupPassword ?: return
        backupPassword = null
        try {
            when (requestCode) {
                REQUEST_EXPORT -> {
                    contentResolver.openOutputStream(uri)?.use { PortableBackup.export(vault, password, it) }
                        ?: error("Datei konnte nicht geschrieben werden.")
                    Toast.makeText(this, "Verschlüsseltes Keylio-Backup erstellt.", Toast.LENGTH_LONG).show()
                }
                REQUEST_IMPORT -> {
                    val count = contentResolver.openInputStream(uri)?.use { PortableBackup.import(it, vault, password) }
                        ?: error("Datei konnte nicht gelesen werden.")
                    refresh()
                    Toast.makeText(this, "$count Einträge wiederhergestellt.", Toast.LENGTH_LONG).show()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Backup-Fehler: ${e.message}", Toast.LENGTH_LONG).show()
        } finally {
            password.fill('\u0000')
        }
    }

    private fun askBackupPassword(export: Boolean) {
        val passwordField = EditText(this).apply {
            hint = "Backup-Passwort (mindestens 8 Zeichen)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle(if (export) "Backup verschlüsseln" else "Backup entsperren")
            .setMessage(if (export) "Dieses Passwort wird zum Wiederherstellen auf einem neuen Handy benötigt. Bewahre es sicher auf." else "Gib das Passwort ein, das beim Erstellen des Backups verwendet wurde.")
            .setView(passwordField).setNegativeButton("Abbrechen", null)
            .setPositiveButton("Weiter") { _, _ ->
                val entered = passwordField.text.toString()
                if (entered.length < 8) {
                    Toast.makeText(this, "Mindestens 8 Zeichen verwenden.", Toast.LENGTH_LONG).show()
                } else if (export) {
                    confirmBackupPassword(entered)
                } else {
                    backupPassword = entered.toCharArray()
                    chooseBackupFile(false)
                }
            }.show()
    }

    private fun confirmBackupPassword(first: String) {
        val confirm = EditText(this).apply {
            hint = "Passwort wiederholen"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle("Passwort bestätigen").setView(confirm)
            .setNegativeButton("Abbrechen", null)
            .setPositiveButton("Backup-Datei wählen") { _, _ ->
                if (confirm.text.toString() != first) {
                    Toast.makeText(this, "Die Passwörter stimmen nicht überein.", Toast.LENGTH_LONG).show()
                } else {
                    backupPassword = first.toCharArray()
                    chooseBackupFile(true)
                }
            }.show()
    }

    private fun chooseBackupFile(export: Boolean) {
        val intent = if (export) Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, "Keylio-Backup.klyo")
        } else Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
        }
        startActivityForResult(intent, if (export) REQUEST_EXPORT else REQUEST_IMPORT)
    }

    private fun refresh() {
        if (!::list.isInitialized) return
        val generation = ++searchGeneration
        val query = search.text?.toString().orEmpty()
        list.removeAllViews()
        list.addView(TextView(this).apply { text = "Suche …"; setPadding(12, 16, 12, 16) })
        searchExecutor.execute {
            val result = runCatching { vault.list(query) }
            runOnUiThread {
                if (generation != searchGeneration || isFinishing || isDestroyed) return@runOnUiThread
                list.removeAllViews()
                val entries = result.getOrElse {
                    list.addView(TextView(this).apply {
                        text = "Fehler beim Laden: ${it.message}"
                        setPadding(12, 16, 12, 16)
                    })
                    return@runOnUiThread
                }
                entries.forEach { entry ->
                    val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(14), dp(14), dp(12)); background = panelShape(Color.WHITE, 17) }
                    row.addView(TextView(this).apply {
                        text = (if (entry.pinned) "📌 " else "") + entry.title
                        textSize = 16f
                        setTextColor(Color.rgb(25,34,50))
                        setTypeface(null, Typeface.BOLD)
                    })
                    row.addView(TextView(this).apply { text = entry.category.ifBlank { "Allgemein" }; textSize = 11f; setTextColor(Color.rgb(111,124,145)); setPadding(0, dp(3), 0, dp(8)) })
                    val buttons = LinearLayout(this)
                    buttons.addView(Button(this).apply { text = "Öffnen"; setOnClickListener { showText(entry) } })
                    buttons.addView(Button(this).apply { text = "Bearbeiten"; setOnClickListener { editEntry(entry) } })
                    buttons.addView(Button(this).apply {
                        text = if (entry.pinned) "Lösen" else "Anheften"
                        setOnClickListener { vault.setPinned(entry, !entry.pinned); refresh() }
                    })
                    buttons.addView(Button(this).apply { text = "Löschen"; setOnClickListener {
                        AlertDialog.Builder(this@LibraryActivity).setMessage("Eintrag wirklich löschen?")
                            .setNegativeButton("Abbrechen", null)
                            .setPositiveButton("Löschen") { _, _ -> vault.delete(entry); refresh() }.show()
                    } })
                    row.addView(buttons)
                    list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
                }
                if (list.childCount == 0) list.addView(TextView(this).apply {
                    text = "Noch keine gespeicherten Texte. Tippe auf „Neuer Text“."
                    setPadding(12, 24, 12, 24)
                })
            }
        }
    }

    override fun onDestroy() {
        searchGeneration++
        searchExecutor.shutdownNow()
        super.onDestroy()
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
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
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


    private fun styledButton() = Button(this).apply {
        textSize = 12f
        isAllCaps = false
        setTextColor(Color.rgb(35, 91, 125))
        background = panelShape(Color.rgb(225, 241, 248), 13)
        setPadding(dp(10), dp(5), dp(10), dp(5))
        minHeight = dp(42)
        stateListAnimator = null
    }

    private fun panelShape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}