package de.keylio.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

class VaultDatabase(context: Context) : SQLiteOpenHelper(context, "keylio_vault.db", null, 1) {
    private val crypto = CryptoStore(context.filesDir.resolve("vault"))

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE entries (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title TEXT NOT NULL,
            category TEXT NOT NULL DEFAULT '',
            pinned INTEGER NOT NULL DEFAULT 0,
            updated_at INTEGER NOT NULL,
            file_name TEXT NOT NULL UNIQUE
        )""")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized fun save(title: String, category: String, text: String, id: Long? = null): Long {
        require(title.isNotBlank()) { "Bitte einen Titel eingeben." }
        val db = writableDatabase
        val fileName = if (id == null) "${UUID.randomUUID()}.kdat" else
            readableDatabase.rawQuery("SELECT file_name FROM entries WHERE id=?", arrayOf(id.toString())).use {
                if (it.moveToFirst()) it.getString(0) else throw IllegalArgumentException("Eintrag nicht gefunden")
            }
        crypto.write(fileName, text)
        val values = ContentValues().apply {
            put("title", title); put("category", category); put("updated_at", System.currentTimeMillis())
            put("file_name", fileName)
        }
        return if (id == null) db.insertOrThrow("entries", null, values) else {
            db.update("entries", values, "id=?", arrayOf(id.toString()))
            id
        }
    }

    @Synchronized fun list(query: String = ""): List<Entry> {
        val result = mutableListOf<Entry>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id,title,category,pinned,updated_at,file_name FROM entries WHERE title LIKE ? OR category LIKE ? ORDER BY pinned DESC, updated_at DESC",
            arrayOf("%$query%", "%$query%")
        )
        cursor.use { while (it.moveToNext()) result += Entry(it.getLong(0), it.getString(1), it.getString(2),
            it.getInt(3) != 0, it.getLong(4), it.getString(5)) }
        return result
    }

    @Synchronized fun text(entry: Entry): String = crypto.read(entry.fileName)

    @Synchronized fun delete(entry: Entry) {
        writableDatabase.delete("entries", "id=?", arrayOf(entry.id.toString()))
        crypto.delete(entry.fileName)
    }

    @Synchronized fun setPinned(entry: Entry, pinned: Boolean) {
        writableDatabase.execSQL("UPDATE entries SET pinned=? WHERE id=?", arrayOf(if (pinned) 1 else 0, entry.id))
    }
}
