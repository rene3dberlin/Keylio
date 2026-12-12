package de.keylio.app

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*

class SettingsActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("keylio_settings", MODE_PRIVATE) }
    private lateinit var root: LinearLayout
    private lateinit var activeSection: LinearLayout
    private var dark = false
    private val bgColor get() = if (dark) Color.rgb(15, 20, 31) else Color.rgb(244, 247, 252)
    private val cardColor get() = if (dark) Color.rgb(27, 35, 49) else Color.WHITE
    private val fgColor get() = if (dark) Color.rgb(242, 246, 255) else Color.rgb(25, 34, 50)
    private val mutedColor get() = if (dark) Color.rgb(164, 177, 197) else Color.rgb(111, 124, 145)
    private val accent get() = when (prefs.getString("colorPreset", "blue")) {
        "purple" -> Color.rgb(139, 103, 238)
        "green" -> Color.rgb(28, 173, 132)
        "orange" -> Color.rgb(239, 145, 63)
        "graphite" -> Color.rgb(105, 121, 143)
        else -> Color.rgb(35, 164, 208)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dark = prefs.getString("theme", "system") == "dark"
        val scroll = ScrollView(this).apply { setBackgroundColor(bgColor); clipToPadding = false }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(30))
        }
        scroll.addView(root)
        setContentView(scroll)

        root.addView(topBar())
        root.addView(heroCard())
        sectionCard("⌨", "Intelligentes Tippen", "So passt sich Keylio deiner Eingabe an.") {
            choice("Wörterbuch", "language", listOf("Automatisch","Deutsch","English"), listOf("auto","de","en"))
            toggle("Wort- & Satzvorschläge", "Drei passende Wörter wie bei SwiftKey anzeigen", "suggestions", true)
            toggle("Vorhersage mit Leertaste", "Mittleren Wortvorschlag durch erneutes Tippen auf die Leertaste übernehmen", "spacebarPrediction", true)
            toggle("Lokal aus Eingaben lernen", "Keylio merkt sich Wortkombinationen verschlüsselt nur auf diesem Gerät", "learnPredictions", true)
            toggle("Automatische Korrektur", "Häufige Tippfehler nach Leerzeichen automatisch korrigieren", "autoCorrect", true)
            toggle("Automatische Großschreibung", "Satzanfänge und den ersten Buchstaben automatisch großschreiben", "autoCapitalize", true)
            toggle("Zahlenreihe", "Ziffern direkt über der Buchstabenreihe", "numberRow", true)
            toggle("Sonderzeichen per langem Druck", "Zusätzliche Zeichen direkt erreichen", "longPressChars", true)
            toggle("Umlaute", "Ä, Ö und Ü direkt verfügbar", "umlauts", true)
        }
        sectionCard("▤", "Zwischenablage & Bibliothek", "Deine Texte bleiben lokal und verschlüsselt.") {
            toggle("Zwischenablage-Verlauf", "Gespeicherte Kopien in der Tastatur anzeigen", "clipboardHistory", true)
            slider("Maximale Verlaufseinträge", "clipboardLimit", 20, 200, 100, "")
            toggle("Angeheftete Einträge zuerst", "Wichtige Texte oben halten", "pinnedFirst", true)
            toggle("Zuletzt verwendete Texte bevorzugen", "Schneller Zugriff auf aktuelle Inhalte", "recentFirst", true)
            toggle("Gespeicherte Texte anzeigen", "Bibliothek direkt in der Tastatur", "showSaved", true)
            toggle("Clipboard-Schaltfläche", "Schnellzugriff auf den Verlauf", "clipboardButton", true)
        }
        sectionCard("✦", "Tastatur & Erscheinungsbild", "Passe Keylio an deinen Bildschirm an.") {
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
            toggle("Tastenvorschau", "Taste beim Drücken vergrößert anzeigen", "preview", true)
        }
        sectionCard("◉", "Bedienung", "Rückmeldung und Komfort beim Schreiben.") {
            toggle("Vibration", "Leichtes Feedback bei Tastendruck", "vibration", true)
            toggle("Tastenton", "Ton beim Tippen abspielen", "sound", false)
        }
        root.addView(actionButton("Auf Standard zurücksetzen", false) {
            prefs.edit().clear().apply()
            recreate()
        })
        root.addView(actionButton("Fertig", true) { finish() })
        root.addView(TextView(this).apply {
            text = "KEYLIO  •  PRIVAT & OFFLINE"
            textSize = 10f; letterSpacing = .16f; gravity = Gravity.CENTER
            setTextColor(mutedColor); setPadding(0, dp(18), 0, 0)
        })
    }

    private fun topBar(): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        val back = TextView(this@SettingsActivity).apply {
            text = "‹"; textSize = 34f; setTextColor(fgColor); gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }
        addView(back, LinearLayout.LayoutParams(dp(42), dp(48)))
        addView(TextView(this@SettingsActivity).apply {
            text = "Einstellungen"; textSize = 21f; setTypeface(null, Typeface.BOLD); setTextColor(fgColor)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(TextView(this@SettingsActivity).apply {
            text = "K"; textSize = 22f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
            setTextColor(Color.WHITE); background = shape(accent, 15); 
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
    }

    private fun heroCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = shape(if (dark) Color.rgb(32, 63, 86) else Color.rgb(222, 243, 250), 22)
        setPadding(dp(20), dp(20), dp(20), dp(20))
        val eyebrow = TextView(this@SettingsActivity).apply {
            text = "DEIN KEYBOARD. DEIN STIL."; textSize = 10f; letterSpacing = .14f
            setTextColor(if (dark) Color.rgb(129, 224, 232) else Color.rgb(16, 125, 160))
        }
        addView(eyebrow)
        addView(TextView(this@SettingsActivity).apply {
            text = "Keylio fühlt sich an wie deins."; textSize = 25f
            setTypeface(null, Typeface.BOLD); setTextColor(if (dark) Color.WHITE else Color.rgb(20, 48, 65))
            setPadding(0, dp(8), 0, dp(5))
        })
        addView(TextView(this@SettingsActivity).apply {
            text = "Alles an einem Ort – von der Tippweise bis zum letzten Detail."
            textSize = 13f; setTextColor(if (dark) Color.rgb(207, 226, 238) else Color.rgb(65, 98, 116))
        })
    }.also { it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16); topMargin = dp(12) } }

    private fun sectionCard(symbol: String, title: String, subtitle: String, content: LinearLayout.() -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = shape(cardColor, 20)
            setPadding(dp(16), dp(15), dp(16), dp(12))
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = symbol; textSize = 19f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); background = shape(accent, 13)
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        texts.addView(TextView(this).apply { text = title; textSize = 17f; setTypeface(null, Typeface.BOLD); setTextColor(fgColor) })
        texts.addView(TextView(this).apply { text = subtitle; textSize = 11f; setTextColor(mutedColor); setPadding(0, dp(2), 0, 0) })
        header.addView(texts)
        card.addView(header)
        activeSection = card
        card.content()
        root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
    }

    private fun toggle(title: String, detail: String, key: String, def: Boolean) {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(8)) }
        val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        copy.addView(TextView(this@SettingsActivity).apply { text = title; textSize = 14f; setTextColor(fgColor) })
        copy.addView(TextView(this@SettingsActivity).apply { text = detail; textSize = 11f; setTextColor(mutedColor); setPadding(0, dp(3), 0, 0) })
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Switch(this@SettingsActivity).apply {
            isChecked = prefs.getBoolean(key, def)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
        })
        activeSection.addView(row)
        activeSection.addView(View(this@SettingsActivity).apply { setBackgroundColor(if (dark) 0x22FFFFFF else 0x11000000) }, LinearLayout.LayoutParams(-1, dp(1)))
    }

    private fun slider(title: String, key: String, min: Int, max: Int, def: Int, suffix: String) {
        val block = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(11), 0, dp(8)) }
        val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val value = TextView(this@SettingsActivity).apply { textSize = 13f; setTextColor(fgColor); setTypeface(null, Typeface.BOLD) }
        line.addView(TextView(this@SettingsActivity).apply { text = title; textSize = 13f; setTextColor(fgColor) }, LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(value)
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = (prefs.getInt(key, def) - min).coerceIn(0, this.max)
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        fun update(v: Int, save: Boolean) { value.text = "$v$suffix"; if (save) prefs.edit().putInt(key, v).apply() }
        update(bar.progress + min, false)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) = update(p + min, user)
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        block.addView(line); block.addView(bar); activeSection.addView(block)
    }

    private fun choice(title: String, key: String, labels: List<String>, values: List<String>) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, dp(8)) }
        row.addView(TextView(this@SettingsActivity).apply { text = title; textSize = 13f; setTextColor(fgColor) })
        val spinner = Spinner(this@SettingsActivity)
        spinner.adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, labels)
        spinner.setSelection(values.indexOf(prefs.getString(key, values[0])).coerceAtLeast(0))
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val changed = prefs.getString(key, values[0]) != values[position]
                prefs.edit().putString(key, values[position]).apply()
                if (key == "theme" && changed) {
                    dark = values[position] == "dark"
                    root.setBackgroundColor(bgColor)
                    recreate()
                }
            }
        }
        row.addView(spinner); activeSection.addView(row)
    }

    private fun actionButton(label: String, primary: Boolean, action: () -> Unit) = TextView(this).apply {
        text = label; textSize = 14f; gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD)
        setTextColor(if (primary) Color.WHITE else fgColor)
        background = shape(if (primary) accent else cardColor, 16)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
