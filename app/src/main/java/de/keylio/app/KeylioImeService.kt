package de.keylio.app

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast

class KeylioImeService : InputMethodService() {
    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 6, 4, 6)
            setBackgroundColor(Color.rgb(225, 229, 235))
        }
        val toolbar = LinearLayout(this)
        toolbar.addView(Button(this).apply { text = "Keylio • Texte"; setOnClickListener {
            try {
                val intent = Intent(this@KeylioImeService, LibraryActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } catch (_: Exception) { Toast.makeText(this@KeylioImeService, "Bibliothek konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show() }
        } })
        root.addView(toolbar)
        val rows = listOf("qwertzuiop", "asdfghjkl", "yxcvbnm")
        rows.forEach { chars ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chars.forEach { char ->
                row.addView(key(char.toString()) { currentInputConnection?.commitText(char.toString(), 1) },
                    LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(2, 2, 2, 2) })
            }
            root.addView(row)
        }
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bottom.addView(key("?123") { Toast.makeText(this@KeylioImeService, "Sonderzeichen folgen im nächsten Ausbauschritt", Toast.LENGTH_SHORT).show() },
            LinearLayout.LayoutParams(0, dp(48), 1f))
        bottom.addView(key("☻") { openLibrary() }, LinearLayout.LayoutParams(0, dp(48), 0.8f))
        bottom.addView(key("Leer") { currentInputConnection?.commitText(" ", 1) },
            LinearLayout.LayoutParams(0, dp(48), 3f))
        bottom.addView(key("↵") { currentInputConnection?.commitText("\n", 1) },
            LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(bottom)
        return root
    }

    private fun openLibrary() {
        startActivity(Intent(this, LibraryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    private fun key(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 16f; setPadding(0, 0, 0, 0)
        setOnClickListener { action() }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
