package com.workofaditya.scinet

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

internal data class ChatMessage(
    val id: String,
    val peerId: String,
    val peerName: String,
    val outgoing: Boolean,
    val kind: String,
    val text: String,
    val attachmentName: String,
    val attachmentUri: String?,
    val transferId: String?,
    val status: String,
    val createdAt: Long
)

internal data class PeerConnectionInfo(
    val id: String,
    val name: String,
    val ipAddress: String,
    val latencyMs: Long
) {
    val linkQuality: String
        get() = when {
            latencyMs < 0L -> "Measuring"
            latencyMs <= 100L -> "Good"
            latencyMs <= 250L -> "Fair"
            else -> "Poor"
        }
}

/**
 * Small local conversation store. The network remains the source of delivery;
 * SQLite keeps the conversation readable across activity and process restarts.
 */
internal object ChatStore {
    const val BROADCAST_CONVERSATION_ID = "scinet-broadcast"
    private const val DATABASE_NAME = "scinet-conversations.db"
    @Volatile private var helper: ChatDatabase? = null

    private fun database(context: Context): ChatDatabase =
        helper ?: synchronized(this) {
            helper ?: ChatDatabase(context.applicationContext).also { helper = it }
        }

    fun messages(context: Context, peerId: String): List<ChatMessage> {
        if (peerId.isBlank()) return emptyList()
        return queryMessages(context, "peer_id = ?", arrayOf(peerId))
    }

    fun broadcastMessages(context: Context): List<ChatMessage> =
        queryMessages(
            context,
            "peer_id = ? OR (outgoing = 0 AND peer_name LIKE ?)",
            arrayOf(BROADCAST_CONVERSATION_ID, "Broadcast · %")
        )

    fun unreadMessages(context: Context): List<ChatMessage> =
        queryMessages(context, "outgoing = 0 AND is_read = 0", emptyArray())

    fun markConversationRead(context: Context, peerId: String) {
        if (peerId.isBlank()) return
        val values = ContentValues().apply { put("is_read", 1) }
        val selection = if (peerId == BROADCAST_CONVERSATION_ID) {
            "outgoing = 0 AND peer_name LIKE ? AND is_read = 0"
        } else {
            "peer_id = ? AND outgoing = 0 AND is_read = 0"
        }
        val arguments = if (peerId == BROADCAST_CONVERSATION_ID) {
            arrayOf("Broadcast · %")
        } else {
            arrayOf(peerId)
        }
        database(context).writableDatabase.update("messages", values, selection, arguments)
    }

    private fun queryMessages(
        context: Context,
        selection: String,
        selectionArgs: Array<String>
    ): List<ChatMessage> {
        val result = ArrayList<ChatMessage>()
        database(context).readableDatabase.query(
            "messages",
            arrayOf(
                "id", "peer_id", "peer_name", "outgoing", "kind", "text",
                "attachment_name", "attachment_uri", "transfer_id", "status", "created_at"
            ),
            selection,
            selectionArgs,
            null,
            null,
            "created_at ASC, id ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += ChatMessage(
                    id = cursor.getString(0),
                    peerId = cursor.getString(1),
                    peerName = cursor.getString(2),
                    outgoing = cursor.getInt(3) != 0,
                    kind = cursor.getString(4),
                    text = cursor.getString(5),
                    attachmentName = cursor.getString(6),
                    attachmentUri = cursor.getString(7),
                    transferId = cursor.getString(8),
                    status = cursor.getString(9),
                    createdAt = cursor.getLong(10)
                )
            }
        }
        return result
    }

    fun addText(
        context: Context,
        id: String,
        peerId: String,
        peerName: String,
        outgoing: Boolean,
        text: String,
        createdAt: Long = System.currentTimeMillis()
    ) {
        if (id.isBlank() || peerId.isBlank() || text.isBlank()) return
        val values = ContentValues().apply {
            put("id", id)
            put("peer_id", peerId)
            put("peer_name", peerName)
            put("outgoing", if (outgoing) 1 else 0)
            put("kind", "text")
            put("text", text)
            put("attachment_name", "")
            putNull("attachment_uri")
            putNull("transfer_id")
            put("status", if (outgoing) "sent" else "received")
            put("is_read", if (outgoing) 1 else 0)
            put("created_at", createdAt)
        }
        database(context).writableDatabase.insertWithOnConflict(
            "messages", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
        trimConversation(context, peerId)
    }

    fun addAttachment(
        context: Context,
        transferId: String,
        peerId: String,
        peerName: String,
        outgoing: Boolean,
        kind: String,
        fileName: String,
        uri: String?,
        status: String
    ) {
        if (transferId.isBlank() || peerId.isBlank()) return
        val values = ContentValues().apply {
            put("id", transferId)
            put("peer_id", peerId)
            put("peer_name", peerName)
            put("outgoing", if (outgoing) 1 else 0)
            put("kind", when (kind) { "voice" -> "voice"; "folder" -> "folder"; else -> "file" })
            put("text", "")
            put("attachment_name", fileName)
            if (uri == null) putNull("attachment_uri") else put("attachment_uri", uri)
            put("transfer_id", transferId)
            put("status", status)
            put("is_read", if (outgoing) 1 else 0)
            put("created_at", System.currentTimeMillis())
        }
        database(context).writableDatabase.insertWithOnConflict(
            "messages", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
        trimConversation(context, peerId)
    }

    fun updateAttachment(
        context: Context,
        transferId: String,
        status: String,
        uri: String? = null
    ) {
        if (transferId.isBlank()) return
        val values = ContentValues().apply {
            put("status", status)
            if (uri != null) put("attachment_uri", uri)
        }
        database(context).writableDatabase.update(
            "messages", values, "transfer_id = ?", arrayOf(transferId)
        )
    }

    private fun trimConversation(context: Context, peerId: String) {
        database(context).writableDatabase.execSQL(
            """
            DELETE FROM messages
            WHERE peer_id = ?
              AND id NOT IN (
                SELECT id FROM messages
                WHERE peer_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 400
              )
            """.trimIndent(),
            arrayOf(peerId, peerId)
        )
    }

    private class ChatDatabase(context: Context) :
        SQLiteOpenHelper(context, DATABASE_NAME, null, 2) {

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE messages (
                    id TEXT PRIMARY KEY NOT NULL,
                    peer_id TEXT NOT NULL,
                    peer_name TEXT NOT NULL,
                    outgoing INTEGER NOT NULL,
                    kind TEXT NOT NULL,
                    text TEXT NOT NULL DEFAULT '',
                    attachment_name TEXT NOT NULL DEFAULT '',
                    attachment_uri TEXT,
                    transfer_id TEXT,
                    status TEXT NOT NULL,
                    is_read INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX messages_peer_time ON messages(peer_id, created_at)")
            db.execSQL("CREATE UNIQUE INDEX messages_transfer ON messages(transfer_id) WHERE transfer_id IS NOT NULL")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE messages ADD COLUMN is_read INTEGER NOT NULL DEFAULT 1")
            }
        }
    }
}
