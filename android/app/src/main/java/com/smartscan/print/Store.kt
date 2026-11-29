package com.smartscan.print

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

val PAPER_NAMES = listOf("A4", "A3", "A5", "Letter", "Custom")

/** Settings, kept on the device only. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("smartscan", Context.MODE_PRIVATE)

    var paper: Int
        get() = sp.getInt("paper", 0)
        set(v) = sp.edit().putInt("paper", v).apply()
    var quality: Int // 0 small, 1 balanced, 2 high
        get() = sp.getInt("quality", 1)
        set(v) = sp.edit().putInt("quality", v).apply()
    var marginMm: Int
        get() = sp.getInt("margin", 5)
        set(v) = sp.edit().putInt("margin", v).apply()
    var customW: Int
        get() = sp.getInt("cw", 210)
        set(v) = sp.edit().putInt("cw", v.coerceIn(50, 1200)).apply()
    var customH: Int
        get() = sp.getInt("ch", 297)
        set(v) = sp.edit().putInt("ch", v.coerceIn(50, 1200)).apply()
    var autoCrop: Boolean
        get() = sp.getBoolean("crop", true)
        set(v) = sp.edit().putBoolean("crop", v).apply()

    /** Portrait paper size in PDF points. */
    fun paperPt(): Pair<Double, Double> = when (paper) {
        0 -> 595.276 to 841.89
        1 -> 841.89 to 1190.551
        2 -> 419.528 to 595.276
        3 -> 612.0 to 792.0
        else -> customW * 72.0 / 25.4 to customH * 72.0 / 25.4
    }

    fun jpegQuality(): Int = intArrayOf(70, 85, 95)[quality.coerceIn(0, 2)]
    fun marginPt(): Double = marginMm * 72.0 / 25.4
}

data class DocEntry(val id: Long, val name: String, val pdf: String, val pages: Int, val mode: Int, val created: Long)

/** Local document history (SQLite). Never leaves the device. */
class History(private val ctx: Context) : SQLiteOpenHelper(ctx, "history.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE docs(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, pdf TEXT NOT NULL, " +
                "pages INTEGER NOT NULL, mode INTEGER NOT NULL, created INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun upsert(id: Long, name: String, pdf: String, pages: Int, mode: Int): Long {
        val v = ContentValues().apply {
            put("name", name); put("pdf", pdf); put("pages", pages); put("mode", mode)
        }
        if (id >= 0) {
            writableDatabase.update("docs", v, "id=?", arrayOf(id.toString()))
            return id
        }
        v.put("created", System.currentTimeMillis())
        return writableDatabase.insert("docs", null, v)
    }

    fun list(): List<DocEntry> {
        val out = ArrayList<DocEntry>()
        readableDatabase.rawQuery("SELECT id,name,pdf,pages,mode,created FROM docs ORDER BY created DESC LIMIT 200", null).use { c ->
            while (c.moveToNext()) out += DocEntry(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getInt(4), c.getLong(5))
        }
        return out
    }

    fun rename(id: Long, name: String, pdf: String) {
        val v = ContentValues().apply { put("name", name); put("pdf", pdf) }
        writableDatabase.update("docs", v, "id=?", arrayOf(id.toString()))
    }

    fun delete(e: DocEntry) {
        File(e.pdf).delete()
        writableDatabase.delete("docs", "id=?", arrayOf(e.id.toString()))
    }

    /** Deletes history rows, generated PDFs and stored copies of the originals. */
    fun clearEverything() {
        writableDatabase.delete("docs", null, null)
        File(ctx.filesDir, "docs").deleteRecursively()
        File(ctx.filesDir, "originals").deleteRecursively()
        File(ctx.cacheDir, "camera").deleteRecursively()
    }
}
