package tm.yakyn.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Everything two phones say to each other. */
@Serializable
sealed interface Wire {
    /** The first thing after the handshake. [now] lets the other side correct for a wrong clock. */
    @Serializable @SerialName("hello")
    data class Hello(val token: Long, val now: Long, val profile: ProfileCard) : Wire

    @Serializable @SerialName("token")
    data class Token(val token: Long) : Wire

    @Serializable @SerialName("ping")
    data class Ping(val at: Long) : Wire

    @Serializable @SerialName("pong")
    data class Pong(val at: Long) : Wire

    @Serializable @SerialName("profile")
    data class Profile(val profile: ProfileCard) : Wire

    /** [group] is null in a private chat. */
    @Serializable @SerialName("typing")
    data class Typing(val group: String? = null, val activity: Activity) : Wire

    /** Something that has to arrive. It is repeated until the other side answers [Got] or [Refused]. */
    @Serializable @SerialName("post")
    data class Post(val id: String, val item: Item) : Wire

    @Serializable @SerialName("got")
    data class Got(val id: String) : Wire

    @Serializable @SerialName("refused")
    data class Refused(val id: String) : Wire

    @Serializable @SerialName("group")
    data class Group(val event: SignedEvent) : Wire

    /** "This is what I have of the group": the other side sends whatever is missing. */
    @Serializable @SerialName("have")
    data class GroupHave(val group: String, val rev: Long, val events: List<String>) : Wire

    @Serializable @SerialName("fetch")
    data class BlobGet(val transfer: Int, val hash: String, val offset: Long) : Wire

    @Serializable @SerialName("nofile")
    data class BlobMissing(val transfer: Int) : Wire

    @Serializable @SerialName("stop")
    data class BlobStop(val transfer: Int) : Wire

    @Serializable @SerialName("call")
    data class Call(val call: String, val signal: Signal) : Wire

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
            explicitNulls = false
            classDiscriminator = "t"
        }

        fun decode(text: String): Wire? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

@Serializable
enum class Activity { None, Typing, Recording }

@Serializable
data class ProfileCard(
    val name: String,
    val title: String = "",
    val about: String = "",
    val place: String = "",
    val phone: String = "",
    val email: String = "",
    val link: String = "",
    /** Hashes of the pictures; whoever wants to see them fetches them. */
    val avatar: String? = null,
    val cover: String? = null,
    val accent: Int = 0,
    val rev: Long = 0,
)

/** What a [Wire.Post] can carry. */
@Serializable
sealed interface Item {
    @Serializable @SerialName("message")
    data class Message(val body: MessageBody) : Item

    @Serializable @SerialName("edit")
    data class Edit(val message: String, val text: String, val at: Long) : Item

    @Serializable @SerialName("delete")
    data class Delete(val messages: List<String>, val at: Long) : Item

    /** A null [emoji] takes the reaction back. */
    @Serializable @SerialName("react")
    data class React(val message: String, val emoji: String? = null, val at: Long) : Item

    @Serializable @SerialName("read")
    data class Read(val messages: List<String>, val at: Long) : Item

    /** Tells the author of a group message that it was received, or [read]. */
    @Serializable @SerialName("receipt")
    data class Receipt(val group: String, val messages: List<String>, val read: Boolean, val at: Long) : Item

    @Serializable @SerialName("state")
    data class Group(val state: SignedGroup) : Item

    @Serializable @SerialName("left")
    data class Left(val at: Long) : Item
}

@Serializable
enum class MessageKind { Text, Image, Video, Voice, File, Call, Notice }

@Serializable
data class MessageBody(
    val id: String,
    val at: Long,
    val kind: MessageKind = MessageKind.Text,
    val text: String = "",
    val reply: ReplyRef? = null,
    val file: FileRef? = null,
    val forwarded: Boolean = false,
)

@Serializable
data class ReplyRef(val id: String, val author: PeerId, val kind: MessageKind, val preview: String)

@Serializable
data class FileRef(
    val hash: String,
    val name: String,
    val mime: String,
    val size: Long,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    /** Loudness over time of a voice message, one base64 byte per bar. */
    val wave: String? = null,
    /** A tiny JPEG to show, blurred, until the real thing has arrived. */
    val thumb: String? = null,
)

/**
 * Group events carry their author's signature. That way any member can pass them on to somebody
 * who was away, without anybody having to trust the messenger.
 */
@Serializable
data class SignedEvent(val raw: String, val signature: String) {
    fun open(): GroupEvent? = runCatching { Wire.json.decodeFromString(GroupEvent.serializer(), raw) }.getOrNull()
}

@Serializable
data class GroupEvent(
    val id: String,
    val group: String,
    val author: PeerId,
    val at: Long,
    /** Who may have it: the members of that moment, without the ones the author has blocked. */
    val to: List<PeerId>,
    val item: Item,
)

@Serializable
data class SignedGroup(val raw: String, val by: PeerId, val signature: String) {
    fun open(): GroupInfo? = runCatching { Wire.json.decodeFromString(GroupInfo.serializer(), raw) }.getOrNull()
}

@Serializable
data class GroupInfo(
    val id: String,
    val name: String,
    val about: String = "",
    val avatar: String? = null,
    val accent: Int = 0,
    val members: List<GroupMember>,
    val rev: Long,
    val createdAt: Long,
)

@Serializable
data class GroupMember(val id: PeerId, val key: String, val name: String, val admin: Boolean = false)

/** Call signalling. The media itself goes directly between the phones over WebRTC. */
@Serializable
sealed interface Signal {
    @Serializable @SerialName("invite")
    data class Invite(val video: Boolean, val group: String? = null, val members: List<PeerId>) : Signal

    @Serializable @SerialName("ringing")
    data object Ringing : Signal

    /** "I am in the call." Sent to everybody else when joining. */
    @Serializable @SerialName("join")
    data object Join : Signal

    /** The answer of somebody who already is in the call and waits for an offer. */
    @Serializable @SerialName("here")
    data object Here : Signal

    @Serializable @SerialName("decline")
    data class Decline(val busy: Boolean = false) : Signal

    @Serializable @SerialName("leave")
    data object Leave : Signal

    @Serializable @SerialName("sdp")
    data class Sdp(val offer: Boolean, val sdp: String) : Signal

    @Serializable @SerialName("ice")
    data class Ice(val mid: String, val line: Int, val candidate: String) : Signal

    @Serializable @SerialName("media")
    data class Media(val microphone: Boolean, val camera: Boolean) : Signal
}
