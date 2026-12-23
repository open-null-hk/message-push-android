package hk.nullmessage.push

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class MessageDatabase(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {
    override fun onCreate(database: SQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE messages (
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                server_id INTEGER,
                content TEXT NOT NULL,
                received_at INTEGER NOT NULL,
                is_read INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        database.execSQL("CREATE INDEX messages_received_at ON messages(received_at DESC)")
    }

    override fun onUpgrade(database: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun insert(content: String, serverId: Long?): Long {
        val values = ContentValues().apply {
            if (serverId == null) putNull("server_id") else put("server_id", serverId)
            put("content", content)
            put("received_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("messages", null, values)
    }

    fun get(id: Long): StoredMessage? = readableDatabase.query(
        "messages",
        arrayOf("_id", "content", "received_at"),
        "_id = ?",
        arrayOf(id.toString()),
        null,
        null,
        null
    ).use { cursor ->
        if (!cursor.moveToFirst()) return null
        StoredMessage(cursor.getLong(0), cursor.getString(1), cursor.getLong(2))
    }

    fun latest(): StoredMessage? = readableDatabase.query(
        "messages",
        arrayOf("_id", "content", "received_at"),
        null,
        null,
        null,
        null,
        "received_at DESC",
        "1"
    ).use { cursor ->
        if (!cursor.moveToFirst()) return null
        StoredMessage(cursor.getLong(0), cursor.getString(1), cursor.getLong(2))
    }

    fun recent(limit: Int = 100): List<StoredMessage> {
        val messages = mutableListOf<StoredMessage>()
        readableDatabase.query(
            "messages",
            arrayOf("_id", "content", "received_at"),
            null,
            null,
            null,
            null,
            "received_at DESC",
            limit.toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                messages.add(StoredMessage(cursor.getLong(0), cursor.getString(1), cursor.getLong(2)))
            }
        }
        return messages.reversed()
    }

    fun markRead(id: Long) {
        writableDatabase.update(
            "messages",
            ContentValues().apply { put("is_read", 1) },
            "_id = ?",
            arrayOf(id.toString())
        )
    }

    companion object {
        private const val DATABASE_NAME = "messages.db"
        private const val DATABASE_VERSION = 1
    }
}

data class StoredMessage(val id: Long, val content: String, val receivedAt: Long)
