package com.okson.ytdownloader

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri

data class Song(val uri: String, val title: String)

class MusicStore private constructor(context: Context) :
    SQLiteOpenHelper(context, "music.db", null, 1) {
    companion object {
        private var instance: MusicStore? = null

        @Synchronized
        fun get(context: Context): MusicStore =
            instance ?: MusicStore(context.applicationContext).also { instance = it }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE songs(uri TEXT PRIMARY KEY, title TEXT NOT NULL, folder TEXT)")
        db.execSQL("CREATE TABLE entries(name TEXT, position INTEGER, uri TEXT, PRIMARY KEY(name, position))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun record(song: Song, folder: Uri?) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO songs VALUES(?,?,?)",
            arrayOf(song.uri, song.title, folder?.toString()))
    }

    fun usesFolder(folder: Uri): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM songs WHERE folder=? LIMIT 1", arrayOf(folder.toString()))
            .use { it.moveToFirst() }

    fun songs(name: String?): List<Song> {
        val cursor = if (name == null) {
            readableDatabase.rawQuery("SELECT uri,title FROM songs ORDER BY rowid DESC", null)
        } else {
            readableDatabase.rawQuery(
                "SELECT uri,title FROM entries JOIN songs USING(uri) WHERE name=? ORDER BY position",
                arrayOf(name)
            )
        }
        return cursor.use { buildList { while (it.moveToNext()) add(Song(it.getString(0), it.getString(1))) } }
    }

    fun names(): List<String> =
        readableDatabase.rawQuery("SELECT name FROM entries GROUP BY name ORDER BY max(rowid) DESC", null)
            .use { buildList { while (it.moveToNext()) add(it.getString(0)) } }

    fun create(name: String, songs: List<Song>) {
        require(name.isNotBlank() && songs.isNotEmpty())
        val db = writableDatabase
        db.beginTransaction()
        try {
            songs.forEachIndexed { index, song ->
                db.execSQL("INSERT OR IGNORE INTO songs(uri,title) VALUES(?,?)", arrayOf(song.uri, song.title))
                db.execSQL("INSERT INTO entries VALUES(?,?,?)", arrayOf(name, index, song.uri))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun delete(name: String) {
        writableDatabase.delete("entries", "name=?", arrayOf(name))
    }
}
