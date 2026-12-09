package de.keylio.app

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.*

class SettingsActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("keylio_settings", MODE_PRIVATE) }
    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(bg())
        }
        root.addView(TextView(this).apply {
            text = "Keylio Einstellungen"
            textSize = 26f
            setTextColor(fg())
            setPadding(0, 0, 0, dp(12))
        })
        section("1 · Intelligentes Tippen")
        choice("Wörterbuch", "language", listOf("Automatisch","Deutsch","English"), listOf("auto","de","en"))
        toggle("Wortvorschläge anzeigen", "suggestions", true)
        toggle("Automatische Korrektur", "autoCorrect", false)
        toggle("Wisch-Eingabe aktivieren", "swipeTyping", true)
        toggle("Cursor mit Wisch auf Leertaste bewegen", "cursorSwipe", true)
        toggle("Zahlenreihe anzeigen", "numberRow", false)
        toggle("Sonderzeichen durch langes Drücken", "longPressChars", true)
        toggle("Umlaute in der unteren Reihe", "umlauts", true)

        section("2 · Zwischenablage & Textbibliothek")
        toggle("Zwischenablage-Verlauf in Tastatur", "clipboardHistory", true)
        slider("Maximale Verlaufseinträge", "clipboardLimit", 20, 200, 100, "")
        toggle("Angeheftete Einträge zuerst", "pinnedFirst", true)
        toggle("Zuletzt verwendete Texte bevorzugen", "recentFirst", true)
        toggle("Gespeicherte Texte in Tastatur anzeigen", "showSaved", true)
        toggle("Clipboard-Schaltfläche anzeigen", "clipboardButton", true)

        section("3 · Tastaturgröße & Design")
        slider("Tastaturhöhe", "height", 80, 150, 100, "%")
        slider("Tastaturbreite", "width", 70, 100, 100, "%")
        slider("Tastengröße", "keyScale", 80, 140, 100, "%")
        slider("Tastenabstand", "spacing", 0, 8, 2, " dp")
        slider("Schriftgröße", "font", 11, 24, 14, " sp")
        slider("Tastentransparenz", "keyOpacity", 60, 100, 100, "%")
        choice("Farbschema", "theme", listOf("Hell","Dunkel","Automatisch"), listOf("light","dark","system"))
        choice("Farbakzent", "colorPreset", listOf("Blau","Violett","Grün","Orange","Graphit"), listOf("blue","purple","green","orange","graphite"))
        choice("Tastenform", "shape", listOf("Abgerundet","Eckig"), listOf("round","square"))
        choice("Tastenstil", "keyStyle", listOf("Gefüllt","Umrandet"), listOf("filled","outlined"))
        choice("Tastaturposition", "layoutMode", listOf("Normal","Einhand links","Einhand rechts","Kompakt mittig"), listOf("normal","left","right","compact"))
        toggle("Tastenvorschau", "preview", true)
        toggle("Vibration beim Tippen", "vibration", true)
        toggle("Tastenton", "sound", false)

        root.addView(Button(this).apply {
            text = "Auf Standard zurücksetzen"
            setOnClickListener { prefs.edit().clear().apply(); recreate() }
        })
        root.addView(Button(this).apply { text = "Fertig"; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun section(value: String) {
        root.addView(TextView(this).apply {
            text = value
            textSize = 18f
            setTextColor(fg())
            setPadding(0, dp(20), 0, dp(5))
        })
    }

    private fun slider(label: String, key: String, min: Int, max: Int, def: Int, suffix: String) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(5), 0, dp(5)) }
        val value = TextView(this).apply { setTextColor(fg()) }
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = (prefs.getInt(key, def) - min).coerceIn(0, this.max)
        }
        fun update(v: Int) { value.text = "$label: $v$suffix"; prefs.edit().putInt(key, v).apply() }
        update(bar.progress + min)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { update(p + min) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(value); box.addView(bar); root.addView(box)
    }

    private fun toggle(label: String, key: String, def: Boolean) {
        root.addView(Switch(this).apply {
            text = label
            setTextColor(fg())
            isChecked = prefs.getBoolean(key, def)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
        })
    }

    private fun choice(label: String, key: String, labels: List<String>, values: List<String>) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
        box.addView(TextView(this).apply { text = label; setTextColor(fg()) })
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        spinner.setSelection(values.indexOf(prefs.getString(key, values[0])).coerceAtLeast(0))
        spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.edit().putString(key, values[position]).apply()
                root.setBackgroundColor(bg())
            }
        }
        box.addView(spinner); root.addView(box)
    }

    private fun bg(): Int = if (prefs.getString("theme", "system") == "dark") Color.rgb(25,29,37) else Color.rgb(245,247,250)
    private fun fg(): Int = if (prefs.getString("theme", "system") == "dark") Color.WHITE else Color.rgb(28,32,40)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
