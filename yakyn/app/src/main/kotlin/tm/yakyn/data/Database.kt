package tm.yakyn.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import tm.yakyn.core.FileRef
import tm.yakyn.core.MessageKind
import tm.yakyn.core.PeerId
import tm.yakyn.core.ProfileCard

@Entity(tableName = "peers")
data class Peer(
    @PrimaryKey val id: PeerId,
    val publicKey: ByteArray,
    val name: String,
    val title: String = "",
    val about: String = "",
    val place: String = "",
    val phone: String = "",
    val email: String = "",
    val link: String = "",
    val avatar: String? = null,
    val cover: String? = null,
    val accent: Int = 0,
    val rev: Long = 0,
    val lastSeen: Long = 0,
    val address: String? = null,
    /** We wrote to or called them, so they may see us in the "only people I chat with" mode. */
    val contact: Boolean = false,
    val blocked: Boolean = false,
    val blockedAt: Long = 0,
    val unblockedAt: Long = 0,
) {
    fun with(card: ProfileCard) = copy(
        name = card.name.trim().take(60).ifEmpty { id.take(6) },
        title = card.title.take(80),
        about = card.about.take(600),
        place = card.place.take(80),
        phone = card.phone.take(40),
        email = card.email.take(80),
        link = card.link.take(200),
        avatar = card.avatar,
        cover = card.cover,
        accent = card.accent,
        rev = card.rev,
    )

    override fun equals(other: Any?) = other is Peer && other.toString() == toString() && other.publicKey.contentEquals(publicKey)

    override fun hashCode() = id.hashCode()
}

@Entity(tableName = "chats")
data class Chat(
    /** The other person's id, or the group's. */
    @PrimaryKey val id: String,
    val isGroup: Boolean = false,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val draft: String = "",
    val updatedAt: Long = 0,
    /** False after the user deleted the chat, until something new happens in it. */
    val listed: Boolean = true,
    /** The user has said that this stranger is fine. */
    val accepted: Boolean = false,
)

@Entity(tableName = "groups")
data class GroupRow(
    @PrimaryKey val id: String,
    val name: String,
    val about: String,
    val avatar: String?,
    val accent: Int,
    val rev: Long,
    val editor: PeerId,
    val createdAt: Long,
    /** The signed state, kept so it can be passed on. */
    val signed: String,
    /** False when we left or were removed. */
    val member: Boolean = true,
)

@Entity(tableName = "members", primaryKeys = ["groupId", "peer"], indices = [Index("peer")])
data class Member(
    val groupId: String,
    val peer: PeerId,
    val name: String,
    val publicKey: ByteArray,
    val admin: Boolean,
    val position: Int,
) {
    override fun equals(other: Any?) =
        other is Member && groupId == other.groupId && peer == other.peer && name == other.name && admin == other.admin

    override fun hashCode() = peer.hashCode()
}

enum class CallResult { Answered, Missed, Declined, Unanswered, Busy, Failed }

@Entity(tableName = "messages", indices = [Index("chat", "at"), Index("fileHash")])
data class Message(
    @PrimaryKey val id: String,
    val chat: String,
    val author: PeerId,
    val mine: Boolean,
    val at: Long,
    val kind: MessageKind = MessageKind.Text,
    val text: String = "",
    val replyId: String? = null,
    val replyAuthor: PeerId? = null,
    val replyKind: MessageKind? = null,
    val replyPreview: String? = null,
    val fileHash: String? = null,
    val fileName: String? = null,
    val mime: String? = null,
    val size: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    val wave: String? = null,
    val thumb: String? = null,
    val forwarded: Boolean = false,
    val editedAt: Long = 0,
    val deleted: Boolean = false,
    /** Incoming: whether we have looked at it. */
    val read: Boolean = false,
    val failed: Boolean = false,
    /** Outgoing: how many people it is for, and how many of them have received and read it. */
    val recipients: Int = 0,
    val delivered: Int = 0,
    val seen: Int = 0,
    val callVideo: Boolean = false,
    val callResult: CallResult? = null,
) {
    val file: FileRef?
        get() = fileHash?.let { FileRef(it, fileName.orEmpty(), mime.orEmpty(), size, width, height, durationMs, wave, thumb) }
}

@Entity(tableName = "receipts", primaryKeys = ["message", "peer"])
data class Receipt(val message: String, val peer: PeerId, val deliveredAt: Long = 0, val readAt: Long = 0)

@Entity(tableName = "reactions", primaryKeys = ["message", "peer"])
data class Reaction(val message: String, val peer: PeerId, val emoji: String, val at: Long)

/** Things that have to reach somebody and have not been confirmed yet. */
@Entity(tableName = "outbox", indices = [Index("peer")])
data class Outgoing(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val id: String,
    val peer: PeerId,
    val item: String,
    val message: String? = null,
)

/** Signed group events, kept for two weeks so that members who were away can catch up. */
@Entity(tableName = "events", indices = [Index("groupId", "at")])
data class EventRow(
    @PrimaryKey val id: String,
    val groupId: String,
    val author: PeerId,
    val at: Long,
    val raw: String,
    val signature: String,
)

/** One line of the chat list. */
data class ChatRow(
    @Embedded val chat: Chat,
    val name: String?,
    val avatar: String?,
    val accent: Int,
    val blocked: Boolean,
    val unread: Int,
    @Embedded(prefix = "last_") val last: Message?,
    val lastAuthor: String?,
)

data class CallRow(@Embedded val message: Message, val name: String?, val avatar: String?, val accent: Int, val isGroup: Boolean)

data class FoundMessage(@Embedded val message: Message, val name: String?, val avatar: String?, val accent: Int, val isGroup: Boolean)

data class MemberRow(
    @Embedded val member: Member,
    val avatar: String?,
    val accent: Int?,
    val title: String?,
    val currentName: String?,
    val blocked: Boolean?,
)

@Dao
interface PeerDao {
    @Query("SELECT * FROM peers") fun watchAll(): Flow<List<Peer>>

    @Query("SELECT * FROM peers") suspend fun all(): List<Peer>

    @Query("SELECT * FROM peers WHERE id = :id") fun watch(id: PeerId): Flow<Peer?>

    @Query("SELECT * FROM peers WHERE id = :id") suspend fun get(id: PeerId): Peer?

    @Query("SELECT * FROM peers WHERE blocked = 1 ORDER BY blockedAt DESC") fun watchBlocked(): Flow<List<Peer>>

    @Upsert suspend fun save(peer: Peer)

    @Query("UPDATE peers SET contact = 1 WHERE id = :id") suspend fun befriend(id: PeerId)

    @Query("UPDATE peers SET lastSeen = :at WHERE id = :id") suspend fun seen(id: PeerId, at: Long)

    @Query("UPDATE peers SET blocked = 1, blockedAt = :at WHERE id = :id") suspend fun block(id: PeerId, at: Long)

    @Query("UPDATE peers SET blocked = 0, unblockedAt = :at WHERE id = :id") suspend fun unblock(id: PeerId, at: Long)
}

@Dao
interface ChatDao {
    @Query(
        """
        SELECT c.*, COALESCE(g.name, p.name) AS name, CASE WHEN c.isGroup THEN g.avatar ELSE p.avatar END AS avatar,
            COALESCE(g.accent, p.accent, 0) AS accent, COALESCE(p.blocked, 0) AS blocked,
            (SELECT COUNT(*) FROM messages u WHERE u.chat = c.id AND u.mine = 0 AND u.read = 0) AS unread,
            m.id AS last_id, m.chat AS last_chat, m.author AS last_author, m.mine AS last_mine, m.at AS last_at,
            m.kind AS last_kind, m.text AS last_text, m.fileName AS last_fileName, m.size AS last_size,
            m.width AS last_width, m.height AS last_height, m.durationMs AS last_durationMs,
            m.forwarded AS last_forwarded, m.editedAt AS last_editedAt, m.deleted AS last_deleted,
            m.read AS last_read, m.failed AS last_failed, m.recipients AS last_recipients,
            m.delivered AS last_delivered, m.seen AS last_seen, m.callVideo AS last_callVideo,
            m.callResult AS last_callResult, a.name AS lastAuthor
        FROM chats c
        LEFT JOIN peers p ON p.id = c.id
        LEFT JOIN groups g ON g.id = c.id
        LEFT JOIN messages m ON m.id =
            (SELECT x.id FROM messages x WHERE x.chat = c.id ORDER BY x.at DESC, x.rowid DESC LIMIT 1)
        LEFT JOIN peers a ON a.id = m.author
        WHERE c.listed = 1
        ORDER BY c.pinned DESC, c.updatedAt DESC
        """,
    )
    @androidx.room.RewriteQueriesToDropUnusedColumns
    fun watchList(): Flow<List<ChatRow>>

    @Query("SELECT * FROM chats WHERE id = :id") fun watch(id: String): Flow<Chat?>

    @Query("SELECT * FROM chats WHERE id = :id") suspend fun get(id: String): Chat?

    @Upsert suspend fun save(chat: Chat)

    @Query("UPDATE chats SET updatedAt = MAX(updatedAt, :at), listed = 1 WHERE id = :id") suspend fun touch(id: String, at: Long)

    @Query("UPDATE chats SET pinned = :pinned WHERE id = :id") suspend fun pin(id: String, pinned: Boolean)

    @Query("UPDATE chats SET muted = :muted WHERE id = :id") suspend fun mute(id: String, muted: Boolean)

    @Query("UPDATE chats SET draft = :draft WHERE id = :id") suspend fun draft(id: String, draft: String)

    @Query("UPDATE chats SET accepted = 1 WHERE id = :id") suspend fun accept(id: String)

    @Query("UPDATE chats SET listed = 0, pinned = 0, draft = '' WHERE id = :id") suspend fun unlist(id: String)
}

@Dao
interface GroupDao {
    @Query("SELECT * FROM groups WHERE id = :id") fun watch(id: String): Flow<GroupRow?>

    @Query("SELECT * FROM groups WHERE id = :id") suspend fun get(id: String): GroupRow?

    @Query("SELECT * FROM groups WHERE member = 1") suspend fun active(): List<GroupRow>

    @Query(
        """
        SELECT m.*, p.avatar AS avatar, p.accent AS accent, p.title AS title, p.name AS currentName, p.blocked AS blocked
        FROM members m LEFT JOIN peers p ON p.id = m.peer WHERE m.groupId = :id ORDER BY m.position
        """,
    )
    fun watchMembers(id: String): Flow<List<MemberRow>>

    @Query("SELECT * FROM members WHERE groupId = :id ORDER BY position") suspend fun members(id: String): List<Member>

    @Query(
        "SELECT DISTINCT m.* FROM members m JOIN groups g ON g.id = m.groupId WHERE g.member = 1 GROUP BY m.peer",
    )
    suspend fun companions(): List<Member>

    @Query(
        "SELECT g.* FROM groups g JOIN members m ON m.groupId = g.id WHERE m.peer = :peer AND g.member = 1 ORDER BY g.name",
    )
    fun watchShared(peer: PeerId): Flow<List<GroupRow>>

    @Query(
        "SELECT g.* FROM groups g JOIN members m ON m.groupId = g.id WHERE m.peer = :peer AND g.member = 1",
    )
    suspend fun shared(peer: PeerId): List<GroupRow>

    @Upsert suspend fun save(group: GroupRow)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveMembers(members: List<Member>)

    @Query("DELETE FROM members WHERE groupId = :id") suspend fun clearMembers(id: String)

    @Query("UPDATE groups SET member = 0 WHERE id = :id") suspend fun leave(id: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun saveEvent(event: EventRow): Long

    @Query("SELECT id FROM events WHERE groupId = :group AND at > :since ORDER BY at DESC LIMIT 1500")
    suspend fun eventIds(group: String, since: Long): List<String>

    @Query("SELECT * FROM events WHERE groupId = :group AND at > :since ORDER BY at LIMIT 1500")
    suspend fun events(group: String, since: Long): List<EventRow>

    @Query("DELETE FROM events WHERE at < :before") suspend fun forgetEvents(before: Long)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE chat = :chat ORDER BY at DESC, rowid DESC LIMIT :limit")
    fun watch(chat: String, limit: Int): Flow<List<Message>>

    @Query("SELECT r.* FROM reactions r JOIN messages m ON m.id = r.message WHERE m.chat = :chat ORDER BY r.at")
    fun watchReactions(chat: String): Flow<List<Reaction>>

    @Query("SELECT * FROM messages WHERE id = :id") suspend fun get(id: String): Message?

    @Query("SELECT * FROM messages WHERE id = :id") fun watchOne(id: String): Flow<Message?>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(message: Message): Long

    @Update suspend fun update(message: Message)

    @Query("SELECT id FROM messages WHERE chat = :chat AND mine = 0 AND read = 0") suspend fun unread(chat: String): List<String>

    @Query("SELECT * FROM messages WHERE id IN (:ids)") suspend fun getAll(ids: List<String>): List<Message>

    @Query("UPDATE messages SET read = 1 WHERE chat = :chat AND mine = 0 AND read = 0") suspend fun markRead(chat: String)

    @Query("SELECT COUNT(*) FROM messages m JOIN chats c ON c.id = m.chat WHERE m.mine = 0 AND m.read = 0 AND c.listed = 1")
    fun watchUnread(): Flow<Int>

    @Query("SELECT * FROM messages WHERE chat = :chat AND mine = 0 AND read = 0 AND kind != 'Call' ORDER BY at DESC LIMIT 8")
    suspend fun latestUnread(chat: String): List<Message>

    @Query("UPDATE messages SET failed = :failed WHERE id = :id") suspend fun fail(id: String, failed: Boolean)

    @Query("DELETE FROM messages WHERE id IN (:ids)") suspend fun remove(ids: List<String>)

    @Query("DELETE FROM messages WHERE chat = :chat") suspend fun clear(chat: String)

    @Query("SELECT DISTINCT fileHash FROM messages WHERE chat = :chat AND fileHash IS NOT NULL") suspend fun files(chat: String): List<String>

    @Query("SELECT COUNT(*) FROM messages WHERE fileHash = :hash") suspend fun uses(hash: String): Int

    @Query("SELECT * FROM messages WHERE mine = 0 AND deleted = 0 AND fileHash IS NOT NULL ORDER BY at DESC LIMIT 400")
    suspend fun withFiles(): List<Message>

    @Query(
        "SELECT * FROM messages WHERE chat = :chat AND deleted = 0 AND kind IN ('Image', 'Video') ORDER BY at DESC LIMIT 200",
    )
    fun watchGallery(chat: String): Flow<List<Message>>

    @Query(
        "SELECT * FROM messages WHERE chat = :chat AND deleted = 0 AND kind = 'File' ORDER BY at DESC LIMIT 100",
    )
    fun watchFiles(chat: String): Flow<List<Message>>

    @Query(
        """
        SELECT m.*, COALESCE(g.name, p.name) AS name, CASE WHEN c.isGroup THEN g.avatar ELSE p.avatar END AS avatar,
            COALESCE(g.accent, p.accent, 0) AS accent, c.isGroup AS isGroup
        FROM messages m JOIN chats c ON c.id = m.chat
        LEFT JOIN peers p ON p.id = c.id LEFT JOIN groups g ON g.id = c.id
        WHERE m.kind = 'Call' ORDER BY m.at DESC LIMIT 200
        """,
    )
    fun watchCalls(): Flow<List<CallRow>>

    @Query(
        """
        SELECT m.*, COALESCE(g.name, p.name) AS name, CASE WHEN c.isGroup THEN g.avatar ELSE p.avatar END AS avatar,
            COALESCE(g.accent, p.accent, 0) AS accent, c.isGroup AS isGroup
        FROM messages m JOIN chats c ON c.id = m.chat
        LEFT JOIN peers p ON p.id = c.id LEFT JOIN groups g ON g.id = c.id
        WHERE m.deleted = 0 AND m.kind NOT IN ('Call', 'Notice') AND (m.text LIKE '%' || :text || '%' ESCAPE '\'
            OR m.fileName LIKE '%' || :text || '%' ESCAPE '\')
        ORDER BY m.at DESC LIMIT 60
        """,
    )
    suspend fun search(text: String): List<FoundMessage>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addReceipts(receipts: List<Receipt>)

    @Query("UPDATE receipts SET deliveredAt = :at WHERE message IN (:messages) AND peer = :peer AND deliveredAt = 0")
    suspend fun markDelivered(messages: List<String>, peer: PeerId, at: Long)

    @Query("UPDATE receipts SET readAt = :at WHERE message IN (:messages) AND peer = :peer AND readAt = 0")
    suspend fun markSeen(messages: List<String>, peer: PeerId, at: Long)

    @Query(
        """
        UPDATE messages SET
            delivered = (SELECT COUNT(*) FROM receipts r WHERE r.message = messages.id AND r.deliveredAt > 0),
            seen = (SELECT COUNT(*) FROM receipts r WHERE r.message = messages.id AND r.readAt > 0)
        WHERE id IN (:messages)
        """,
    )
    suspend fun countReceipts(messages: List<String>)

    @Query("SELECT * FROM receipts WHERE message = :message") fun watchReceipts(message: String): Flow<List<Receipt>>

    @Upsert suspend fun react(reaction: Reaction)

    @Query("DELETE FROM reactions WHERE message = :message AND peer = :peer") suspend fun unreact(message: String, peer: PeerId)

    @Query("DELETE FROM reactions WHERE message IN (:messages)") suspend fun clearReactions(messages: List<String>)

    @Insert suspend fun queue(item: Outgoing)

    @Query("SELECT * FROM outbox WHERE peer = :peer ORDER BY seq") suspend fun queued(peer: PeerId): List<Outgoing>

    @Query("SELECT * FROM outbox WHERE id = :id AND peer = :peer") suspend fun queuedItem(id: String, peer: PeerId): Outgoing?

    @Query("DELETE FROM outbox WHERE id = :id AND peer = :peer") suspend fun unqueue(id: String, peer: PeerId)

    @Query("DELETE FROM outbox WHERE message IN (:messages)") suspend fun unqueueMessages(messages: List<String>)

    @Query("DELETE FROM outbox WHERE peer = :peer") suspend fun unqueueAll(peer: PeerId)
}

@Database(
    entities = [
        Peer::class, Chat::class, GroupRow::class, Member::class, Message::class, Receipt::class, Reaction::class,
        Outgoing::class, EventRow::class,
    ],
    version = 1,
)
abstract class YakynDatabase : RoomDatabase() {
    abstract fun peers(): PeerDao

    abstract fun chats(): ChatDao

    abstract fun groups(): GroupDao

    abstract fun messages(): MessageDao

    companion object {
        fun open(context: Context): YakynDatabase =
            Room.databaseBuilder(context, YakynDatabase::class.java, "yakyn.db").build()
    }
}
