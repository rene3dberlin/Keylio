package de.keylio.app

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.*

class SettingsActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("keylio_settings", MODE_PRIVATE) }
    private lateinit var root: LinearLayout
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),dp(18),dp(18),dp(18)); setBackgroundColor(bg()) }
        root.addView(TextView(this).apply { text="Keylio Einstellungen"; textSize=26f; setTextColor(fg()); setPadding(0,0,0,dp(8)) })
        root.addView(TextView(this).apply { text="Tastaturgröße"; textSize=18f; setTextColor(fg()) })
        slider("Tastaturhöhe", "height", 80, 140, 100, "%")
        slider("Tastengröße", "keyScale", 80, 130, 100, "%")
        slider("Tastenabstand", "spacing", 0, 8, 2, " dp")
        slider("Schriftgröße", "font", 11, 22, 14, " sp")
        section("Design")
        choice("Farbschema", "theme", listOf("Hell","Dunkel","Automatisch"), listOf("light","dark","system"))
        choice("Tastenform", "shape", listOf("Abgerundet","Eckig"), listOf("round","square"))
        choice("Tastenstil", "keyStyle", listOf("Gefüllt","Umrandet"), listOf("filled","outlined"))
        choice("Farbakzent", "colorPreset", listOf("Blau","Violett","Grün","Orange","Graphit"), listOf("blue","purple","green","orange","graphite"))
        slider("Tastentransparenz", "keyOpacity", 60, 100, 100, "%")
        section("Bedienung")
        toggle("Vibration beim Tippen", "vibration", true)
        toggle("Tastenton", "sound", false)
        toggle("Tastenvorschau", "preview", true)
        toggle("Zahlenreihe anzeigen", "numberRow", false)
        toggle("Umlaute in der unteren Reihe", "umlauts", true)
        section("Zwischenablage & Texte")
        toggle("Gespeicherte Texte in Tastatur anzeigen", "showSaved", true)
        toggle("Zuletzt verwendete Texte bevorzugen", "recentFirst", true)
        toggle("Angeheftete Einträge zuerst", "pinnedFirst", true)
        toggle("Clipboard-Schaltfläche anzeigen", "clipboardButton", true)
        root.addView(Button(this).apply { text="Auf Standard zurücksetzen"; setOnClickListener { prefs.edit().clear().apply(); recreate() } })
        root.addView(Button(this).apply { text="Fertig"; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(root) })
    }
    private fun section(s:String) { root.addView(TextView(this).apply { text=s; textSize=18f; setTextColor(fg()); setPadding(0,dp(18),0,dp(4)) }) }
    private fun slider(label:String,key:String,min:Int,max:Int,def:Int,suffix:String) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(0,dp(6),0,dp(6)) }
        val value=TextView(this).apply { setTextColor(fg()) }
        val bar=SeekBar(this).apply { this.max=max-min; progress=(prefs.getInt(key,def)-min).coerceIn(0,this.max) }
        fun update(v:Int) { value.text="$label: $v$suffix"; prefs.edit().putInt(key,v).apply() }
        update(bar.progress+min)
        bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean) { update(p+min) }
            override fun onStartTrackingTouch(s:SeekBar?) {}
            override fun onStopTrackingTouch(s:SeekBar?) {}
        })
        box.addView(value); box.addView(bar); root.addView(box)
    }
    private fun toggle(label:String,key:String,def:Boolean) {
        root.addView(Switch(this).apply { text=label; setTextColor(fg()); isChecked=prefs.getBoolean(key,def); setOnCheckedChangeListener { _,v -> prefs.edit().putBoolean(key,v).apply() } })
    }
    private fun choice(label:String,key:String,labels:List<String>,values:List<String>) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        box.addView(TextView(this).apply { text=label; setTextColor(fg()) })
        val spinner=Spinner(this)
        spinner.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,labels)
        val current=values.indexOf(prefs.getString(key,values[0])).coerceAtLeast(0)
        spinner.setSelection(current)
        spinner.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(p:android.widget.AdapterView<*>?) {}
            override fun onItemSelected(p:android.widget.AdapterView<*>?,v:android.view.View?,pos:Int,id:Long) { prefs.edit().putString(key,values[pos]).apply(); root.setBackgroundColor(bg()) }
        }
        box.addView(spinner); root.addView(box)
    }
    private fun bg():Int = if(prefs.getString("theme","system")=="dark") Color.rgb(25,29,37) else Color.rgb(245,247,250)
    private fun fg():Int = if(prefs.getString("theme","system")=="dark") Color.WHITE else Color.rgb(28,32,40)
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}