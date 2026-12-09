package de.keylio.app

import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import android.content.Context
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.widget.PopupWindow

class KeylioImeService : InputMethodService() {
    private var shifted=false
    private var symbols=false
    private var sensitiveField=false
    private var keyboardRoot:LinearLayout?=null
    private val prefs by lazy { getSharedPreferences("keylio_settings", Context.MODE_PRIVATE) }
    private fun settingInt(k:String,d:Int)=prefs.getInt(k,d)
    private fun settingBool(k:String,d:Boolean)=prefs.getBoolean(k,d)
    private fun dark()=prefs.getString("theme","system")=="dark" || (prefs.getString("theme","system")=="system" && (resources.configuration.uiMode and 0x30)==0x20)
    private fun bg()=if(dark()) Color.rgb(27,31,39) else Color.rgb(226,230,237)
    private fun fg()=if(dark()) Color.WHITE else Color.rgb(30,35,43)
    private fun accent():Int = when(prefs.getString("colorPreset","blue")) {
        "purple" -> Color.rgb(125,90,190)
        "green" -> Color.rgb(48,135,105)
        "orange" -> Color.rgb(205,116,48)
        "graphite" -> Color.rgb(85,94,108)
        else -> Color.rgb(55,115,190)
    }
    private fun specialChars(ch:Char):Array<String> = when(ch.lowercaseChar()) {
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
    private fun showKeyPreview(anchor:View,label:String) {
        if(!settingBool("preview",true)) return
        val popupText=TextView(this).apply {
            text=label; textSize=26f; gravity=Gravity.CENTER; setTextColor(fg())
            setPadding(dp(18),dp(10),dp(18),dp(10))
            background=GradientDrawable().apply { setColor(bg()); cornerRadius=dp(12).toFloat(); setStroke(dp(1),accent()) }
        }
        val popup=PopupWindow(popupText,dp(58),dp(58),false)
        try { popup.showAsDropDown(anchor,0,-anchor.height-dp(62)); Handler(Looper.getMainLooper()).postDelayed({ if(popup.isShowing) popup.dismiss() },220) } catch (_:Exception) {}
    }

    override fun onCreateInputView():View=buildKeyboard()
    override fun onStartInputView(info:EditorInfo?,restarting:Boolean) {
        super.onStartInputView(info,restarting)
        val v=info?.inputType?.and(android.text.InputType.TYPE_MASK_VARIATION)?:0
        sensitiveField=v==android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD || v==android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v==android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v==android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        rebuildKeyboard()
    }
    private fun buildKeyboard():View {
        val scale=settingInt("height",100)/100f
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(4),dp(5),dp(4),dp(5)); setBackgroundColor(bg()) }
        keyboardRoot=root
        if(sensitiveField) root.addView(TextView(this).apply { text="Sicheres Eingabefeld · Keylio-Speicher deaktiviert"; textSize=12f; gravity=Gravity.CENTER; setTextColor(fg()); setPadding(0,dp(4),0,dp(8)) })
        else {
            val toolbar=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            toolbar.addView(key("Keylio ▤"){openLibrary()},weight(1f))
            if(settingBool("showSaved",true)) toolbar.addView(key("Gespeichert"){showSavedTexts()},weight(1.15f))
            if(settingBool("clipboardButton",true)) toolbar.addView(key("Clipboard +"){saveClipboardText()},weight(1f))
            toolbar.addView(key("⚙"){startActivity(Intent(this,SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))},weight(.55f))
            root.addView(toolbar)
        }
        if(settingBool("numberRow",false) && !symbols) addSymbolRow(root,"1234567890")
        if(!symbols) {
            addLetterRow(root,"qwertzuiopü"); addLetterRow(root,"asdfghjklöä")
            val third=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            third.addView(key("⇧"){shifted=!shifted;rebuildKeyboard()},weight(1.15f))
            "yxcvbnm".forEach { third.addView(letterKey(it),weight(1f)) }
            third.addView(key("⌫"){currentInputConnection?.deleteSurroundingText(1,0)},weight(1.15f)); root.addView(third)
            val bottom=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            bottom.addView(key("?123"){symbols=true;rebuildKeyboard()},weight(1.1f))
            if(settingBool("umlauts",true)) { bottom.addView(key("ä"){commit("ä")},weight(.85f)); bottom.addView(key("ö"){commit("ö")},weight(.85f)); bottom.addView(key("ü"){commit("ü")},weight(.85f)) }
            bottom.addView(key("Leer"){commit(" ")},weight(3.2f))
            bottom.addView(key("↵"){commit("\n")},weight(1.05f)); root.addView(bottom)
        } else {
            addSymbolRow(root,"1234567890ß"); addSymbolRow(root,"@#€%&-+()"); addSymbolRow(root,"*/:;!?'\"")
            val bottom=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            bottom.addView(key("ABC"){symbols=false;rebuildKeyboard()},weight(1f))
            bottom.addView(key("⌫"){currentInputConnection?.deleteSurroundingText(1,0)},weight(1f))
            bottom.addView(key(","){commit(",")},weight(.8f)); bottom.addView(key("Leer"){commit(" ")},weight(3f))
            bottom.addView(key("."){commit(".")},weight(.8f)); bottom.addView(key("↵"){commit("\n")},weight(1f)); root.addView(bottom)
        }
        root.minimumHeight=dp((205*scale).toInt())
        return root
    }
    private fun addLetterRow(root:LinearLayout,chars:String) { val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}; chars.forEach{row.addView(letterKey(it),weight(1f))}; root.addView(row) }
    private fun addSymbolRow(root:LinearLayout,chars:String) { val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}; chars.forEach{row.addView(key(it.toString()){commit(it.toString())},weight(1f))}; root.addView(row) }
    private fun letterKey(ch:Char):Button {
        val shown=if(shifted) ch.uppercaseChar().toString() else ch.toString()
        lateinit var button:Button
        button=key(shown) {
            val s=shifted
            commit(if(s) ch.uppercaseChar().toString() else ch.toString())
            shifted=false
            if(s) rebuildKeyboard()
        }
        button.setOnLongClickListener {
            if(sensitiveField) return@setOnLongClickListener true
            val options=specialChars(ch)
            if(options.size>1) AlertDialog.Builder(this).setTitle("Sonderzeichen").setItems(options) { _,which ->
                val value=if(shifted) options[which].uppercase() else options[which]
                currentInputConnection?.commitText(value,1)
            }.show()
            true
        }
        return button
    }
    private fun rebuildKeyboard() { val old=keyboardRoot?:return; val parent=old.parent as? ViewGroup?:return; val i=parent.indexOfChild(old); val fresh=buildKeyboard(); parent.removeViewAt(i); parent.addView(fresh,i) }
    private fun showSavedTexts() {
        if(sensitiveField)return
        val root=keyboardRoot?:return; root.removeAllViews()
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        header.addView(TextView(this).apply{text="Gespeicherte Texte";textSize=17f;setTextColor(fg());setPadding(dp(8),dp(8),0,dp(8))},LinearLayout.LayoutParams(0,dp(48),1f))
        header.addView(key("Zurück"){rebuildKeyboard()},LinearLayout.LayoutParams(dp(88),dp(44))); root.addView(header)
        var entries=try{VaultDatabase(this).list()}catch(e:Exception){Toast.makeText(this,"Bibliothek konnte nicht geladen werden: ${e.message}",Toast.LENGTH_LONG).show();emptyList()}
        if(settingBool("recentFirst",true)) { val last=prefs.getLong("lastEntry",-1L); entries=entries.sortedByDescending{it.id==last} }; if(settingBool("pinnedFirst",true)) entries=entries.sortedWith(compareByDescending<Entry>{it.pinned}.thenByDescending{it.id==prefs.getLong("lastEntry",-1L)})
        if(entries.isEmpty()){root.addView(TextView(this).apply{text="Noch keine gespeicherten Texte.";setTextColor(fg());setPadding(dp(12),dp(16),dp(12),dp(16))});return}
        val scroll=ScrollView(this); val rows=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        entries.forEach{entry->
            val item=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
            item.addView(TextView(this).apply{text=(if(entry.pinned)"★ " else "")+entry.title;textSize=14f;setTextColor(fg());setPadding(dp(8),dp(10),dp(4),dp(10))},LinearLayout.LayoutParams(0,dp(48),1f))
            item.addView(key("Einfügen"){
                try { val value=VaultDatabase(this).text(entry); currentInputConnection?.commitText(value,1); prefs.edit().putLong("lastEntry",entry.id).apply(); rebuildKeyboard() }
                catch(e:Exception){Toast.makeText(this,"Text konnte nicht geladen werden: ${e.message}",Toast.LENGTH_LONG).show()}
            },LinearLayout.LayoutParams(dp(104),dp(44))); rows.addView(item)
        }
        scroll.addView(rows); root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
    }
    private fun saveClipboardText() {
        if(sensitiveField)return
        val cm=getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val value=cm.primaryClip?.takeIf{it.itemCount>0}?.getItemAt(0)?.coerceToText(this)?.toString()
        if(value.isNullOrEmpty()){Toast.makeText(this,"Zwischenablage ist leer oder nicht zugänglich",Toast.LENGTH_SHORT).show();return}
        val root=keyboardRoot?:return;root.removeAllViews()
        val title=EditText(this).apply{hint="Titel für den gespeicherten Text";setSingleLine(true);setText("Clipboard ${java.text.SimpleDateFormat("dd.MM. HH:mm",java.util.Locale.GERMANY).format(java.util.Date())}")}
        root.addView(TextView(this).apply{text="Der aktuelle Zwischenablageinhalt wird lokal gespeichert. Zeichen: ${value.length}";textSize=14f;setTextColor(fg());setPadding(dp(8),dp(8),dp(8),dp(8))});root.addView(title)
        val buttons=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        buttons.addView(key("Abbrechen"){rebuildKeyboard()},weight(1f))
        buttons.addView(key("Speichern"){try{VaultDatabase(this).save(title.text.toString(),"Clipboard",value);Toast.makeText(this,"Dauerhaft in Keylio gespeichert",Toast.LENGTH_SHORT).show();rebuildKeyboard()}catch(e:Exception){Toast.makeText(this,"Speichern fehlgeschlagen: ${e.message}",Toast.LENGTH_LONG).show()}},weight(1f));root.addView(buttons)
    }
    private fun openLibrary(){startActivity(Intent(this,LibraryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
    private fun commit(value:String){currentInputConnection?.commitText(value,1)}
    private fun key(label:String,action:()->Unit)=Button(this).apply {
        text=label;isAllCaps=false;textSize=settingInt("font",14).toFloat();setTextColor(fg());setPadding(0,0,0,0)
        val outlined=prefs.getString("keyStyle","filled")=="outlined"
        background=GradientDrawable().apply{
            val opacity=(settingInt("keyOpacity",100)*255/100).coerceIn(0,255)
            val base=if(outlined) bg() else if(dark()) Color.rgb(62,70,83) else Color.WHITE
            setColor(Color.argb(opacity,Color.red(base),Color.green(base),Color.blue(base)))
            cornerRadius=dp(if(prefs.getString("shape","round")=="round")10 else 2).toFloat()
            if(outlined)setStroke(dp(1),accent())
        }
        minHeight=dp((42*settingInt("keyScale",100)/100f).toInt().coerceAtLeast(30))
        setOnClickListener{
            if(settingBool("vibration",true))performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            if(settingBool("sound",false))playSoundEffect(android.view.SoundEffectConstants.CLICK)
            showKeyPreview(this,label)
            action()
        }
    }
    private fun weight(v:Float)=LinearLayout.LayoutParams(0,dp((46*settingInt("keyScale",100)/100f).toInt().coerceAtLeast(34)),v).apply{val m=settingInt("spacing",2);setMargins(dp(m),dp(m),dp(m),dp(m))}
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}