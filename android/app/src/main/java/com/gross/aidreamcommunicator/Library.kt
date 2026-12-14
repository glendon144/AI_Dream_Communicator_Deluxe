package com.gross.aidreamcommunicator

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.text.Html
import com.gross.aidreamcommunicator.data.ArchivePage

data class Doc(val id: Long = 0, val title: String = "", val body: String = "", val parent: Long = 0)

class Library private constructor(context: Context): SQLiteOpenHelper(context,"sidecars.db",null,1) {
    companion object {
        @Volatile private var instance: Library? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Library(context.applicationContext).also { instance = it }
        }
    }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE docs(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT,body TEXT,parent INTEGER,updated INTEGER,capture INTEGER UNIQUE)")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit
    fun remove(id: Long) {
        require(id>0)
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("UPDATE docs SET parent=0 WHERE parent=?",arrayOf(id))
            db.delete("docs","id=?",arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun save(doc: Doc, capture: Long? = null): Long {
        require(doc.body.toByteArray().size <= 900000) { "Document exceeds 900 KB" }
        val values = ContentValues().apply {
            put("title",doc.title.take(250).ifBlank { "Untitled" })
            put("body",doc.body)
            put("parent",doc.parent)
            put("updated",System.currentTimeMillis())
            if (capture != null) put("capture",capture)
        }
        if (doc.id == 0L) return writableDatabase.insertOrThrow("docs",null,values)
        check(writableDatabase.update("docs",values,"id=?",arrayOf(doc.id.toString())) == 1)
        return doc.id
    }
    @Synchronized fun capture(page: ArchivePage): Long {
        readableDatabase.rawQuery("SELECT id FROM docs WHERE capture=?",arrayOf(page.id.toString())).use {
            if (it.moveToFirst()) return it.getLong(0)
        }
        val text = page.selectionText ?: Html.fromHtml(page.cleanHtml,Html.FROM_HTML_MODE_COMPACT).toString()
        return save(Doc(title=page.title,body=page.url+"\n\n"+text.take(220000)),page.id)
    }
    fun read(id: Long) = readableDatabase.rawQuery("SELECT * FROM docs WHERE id=?",arrayOf(id.toString())).use {
        check(it.moveToFirst())
        Doc(it.getLong(0),it.getString(1),it.getString(2),it.getLong(3))
    }
    fun list(query: String = "", parent: Long? = null): List<Pair<Long,String>> {
        val sql = if (parent != null) "parent=?" else "(title LIKE ? OR body LIKE ?)"
        val args = if (parent != null) arrayOf(parent.toString()) else arrayOf("%$query%","%$query%")
        return readableDatabase.rawQuery("SELECT id,title FROM docs WHERE $sql ORDER BY updated DESC",args).use {
            buildList { while(it.moveToNext()) add(it.getLong(0) to it.getString(1)) }
        }
    }
}
