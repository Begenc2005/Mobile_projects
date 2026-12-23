package tm.yakyn.chat

import android.util.Base64
import androidx.room.withTransaction
import java.net.InetAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tm.yakyn.core.Activity
import tm.yakyn.core.Crypto
import tm.yakyn.core.FileRef
import tm.yakyn.core.GroupEvent
import tm.yakyn.core.GroupInfo
import tm.yakyn.core.GroupMember
import tm.yakyn.core.Identity
import tm.yakyn.core.Item
import tm.yakyn.core.KnownPeer
import tm.yakyn.core.Lan
import tm.yakyn.core.Link
import tm.yakyn.core.Mesh
import tm.yakyn.core.MeshListener
import tm.yakyn.core.MessageBody
import tm.yakyn.core.MessageKind
import tm.yakyn.core.PeerId
import tm.yakyn.core.Policy
import tm.yakyn.core.ProfileCard
import tm.yakyn.core.ReplyRef
import tm.yakyn.core.Signal
import tm.yakyn.core.SignedEvent
import tm.yakyn.core.SignedGroup
import tm.yakyn.core.Wire
import tm.yakyn.data.Blobs
import tm.yakyn.data.CallResult
import tm.yakyn.data.Chat
import tm.yakyn.data.EventRow
import tm.yakyn.data.GroupRow
import tm.yakyn.data.Member
import tm.yakyn.data.Message
import tm.yakyn.data.Outgoing
import tm.yakyn.data.Peer
import tm.yakyn.data.Reaction
import tm.yakyn.data.Receipt
import tm.yakyn.data.Settings
import tm.yakyn.data.Visibility
import tm.yakyn.data.YakynDatabase

/**
 * Everything about chats that is not drawing: what is stored, what is sent to whom, and what
 * happens with the things others send.
 *
 * There is no server that keeps messages for people who are away. A message waits on the phone of
 * its author until the other person is around. In groups any member can hand it on.
 */
class Messenger(
    private val identity: Identity,
    private val database: YakynDatabase,
    private val settings: Settings,
    private val blobs: Blobs,
    private val scope: CoroutineScope,
    lan: Lan,
    discoveryPort: Int = Mesh.DISCOVERY_PORT,
    private val clock: () -> Long = System::currentTimeMillis,
) : MeshListener, Policy {
    private val peers = database.peers()
    private val chats = database.chats()
    private val groups = database.groups()
    private val messages = database.messages()

    val me: PeerId get() = identity.id

    // ---- Who may see us: a snapshot in memory, because the network asks all the time ----

    private class Circle(
        val everyone: Boolean,
        val blocked: Map<PeerId, KnownPeer>,
        val contacts: Map<PeerId, KnownPeer>,
        val known: Map<PeerId, KnownPeer>,
        val doors: List<InetAddress>,
    )

    @Volatile private var circle = Circle(false, emptyMap(), emptyMap(), emptyMap(), emptyList())

    override val visibleToEveryone get() = circle.everyone
    override fun isBlocked(peer: PeerId) = circle.blocked.containsKey(peer)
    override fun isContact(peer: PeerId) = circle.contacts.containsKey(peer)
    override fun blocked() = circle.blocked.values.toList()
    override fun contacts() = circle.contacts.values.toList()
    override fun known() = circle.known.values.toList()

    val mesh = Mesh(
        identity = identity,
        policy = this,
        lan = lan,
        listener = this,
        profile = { settings.current.profile ?: ProfileCard(name = me.take(6)) },
        lastAddresses = { circle.doors },
        discoveryPort = discoveryPort,
    )
    val transfers = Transfers(blobs, scope, mesh::link)

    /** Incoming messages worth a notification. */
    private val _arrivals = MutableSharedFlow<Message>(extraBufferCapacity = 64)

    /** Received in the current transaction. Others only learn about them once they are really stored. */
    private val fresh = ArrayList<Message>()
    val arrivals: SharedFlow<Message> = _arrivals

    /** Chats whose messages were read or removed, so their notifications can go. */
    private val _settled = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val settled: SharedFlow<String> = _settled

    /** Who is typing or recording, by chat. */
    private val _activity = MutableStateFlow<Map<String, Map<PeerId, Activity>>>(emptyMap())
    val activity: StateFlow<Map<String, Map<PeerId, Activity>>> = _activity
    private val activityEnds = HashMap<Pair<String, PeerId>, Job>()

    /** The chat on the screen right now. Its messages count as read when they arrive. */
    @Volatile var openChat: String? = null

    var onSignal: (Link, String, Signal) -> Unit = { _, _, _ -> }
    var onPeerGone: (PeerId) -> Unit = {}

    /** One thing after the other, so that nothing overtakes in the database. */
    private val turn = Mutex()

    suspend fun start() {
        refreshCircle(announce = false)
        groups.forgetEvents(clock() - EVENT_LIFETIME)
        mesh.start()
        for (message in messages.withFiles()) fetchFile(message)
    }

    fun stop() = mesh.stop()

    private suspend fun refreshCircle(announce: Boolean = true) {
        val all = peers.all()
        val before = circle
        val blocked = all.filter { it.blocked }.associate { it.id to KnownPeer(it.id, it.publicKey) }
        val companions = groups.companions().associate { it.peer to KnownPeer(it.peer, it.publicKey) }
        val contacts = (companions + all.filter { it.contact }.associate { it.id to KnownPeer(it.id, it.publicKey) })
            .filterKeys { it !in blocked && it != me }
        val known = (companions + all.associate { it.id to KnownPeer(it.id, it.publicKey) })
            .filterKeys { it !in blocked && it != me }
        val doors = (all.filter { !it.blocked }.sortedByDescending { it.lastSeen }.take(24).mapNotNull { it.address } +
            settings.current.doors).distinct().mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
        val now = Circle(settings.current.visibility == Visibility.Everyone, blocked, contacts, known, doors)
        circle = now
        val stricter = before.everyone != now.everyone || before.blocked.keys != now.blocked.keys ||
            !now.contacts.keys.containsAll(before.contacts.keys)
        if (announce && stricter) mesh.policyChanged()
        if (announce && !now.everyone) (now.contacts.keys - before.contacts.keys).forEach(mesh::reach)
    }

    // ---- Settings with consequences ----

    suspend fun setVisibility(visibility: Visibility) {
        settings.update { it.copy(visibility = visibility) }
        refreshCircle()
    }

    suspend fun setProfile(card: ProfileCard) {
        settings.update { it.copy(profile = card.copy(rev = maxOf(clock(), (it.profile?.rev ?: 0) + 1))) }
        mesh.profileChanged()
    }

    suspend fun block(peer: PeerId) {
        turn.withLock {
            database.withTransaction {
                peers.block(peer, clock())
                messages.unqueueAll(peer)
            }
            refreshCircle()
        }
        onPeerGone(peer)
        _settled.emit(peer)
    }

    suspend fun unblock(peer: PeerId) = turn.withLock {
        peers.unblock(peer, clock())
        refreshCircle()
    }

    /** Adds an address to knock on, for networks where the phones cannot find each other. */
    suspend fun knock(address: InetAddress) {
        settings.update { it.copy(doors = (listOf(address.hostAddress.orEmpty()) + it.doors).distinct().take(8)) }
        refreshCircle(announce = false)
        mesh.knock(address)
    }

    // ---- Sending ----

    /** Lets somebody see us whom we have only looked at so far, because we want something from them. */
    suspend fun introduce(peer: PeerId): Boolean {
        if (mesh.link(peer) != null) return true
        if (isBlocked(peer) || peer !in mesh.present.value) return false
        turn.withLock { befriend(peer) }
        repeat(50) {
            if (mesh.link(peer) != null) return true
            delay(100)
        }
        return false
    }

    private suspend fun befriend(peer: PeerId) {
        if (circle.contacts.containsKey(peer)) return
        peers.befriend(peer)
        refreshCircle()
    }

    private suspend fun ensureChat(id: String, group: Boolean, at: Long, accepted: Boolean = false) {
        val chat = chats.get(id)
        if (chat == null) {
            chats.save(Chat(id, isGroup = group, updatedAt = at, accepted = accepted || group))
        } else {
            chats.touch(id, at)
            if (accepted && !chat.accepted) chats.accept(id)
        }
    }

    suspend fun send(
        chat: String,
        text: String = "",
        kind: MessageKind = MessageKind.Text,
        file: FileRef? = null,
        reply: Message? = null,
        forwarded: Boolean = false,
    ): String = turn.withLock {
        val body = MessageBody(
            id = Crypto.newId(),
            at = clock(),
            kind = kind,
            text = text,
            reply = reply?.let { ReplyRef(it.id, it.author, it.kind, (it.text.ifEmpty { it.fileName.orEmpty() }).take(160)) },
            file = file,
            forwarded = forwarded,
        )
        val group = groups.get(chat)
        if (group != null) {
            if (group.member) sendToGroup(group.id, Item.Message(body), body)
        } else if (!isBlocked(chat)) {
            database.withTransaction {
                messages.add(body.toMessage(chat, me, body.at).copy(recipients = 1))
                messages.addReceipts(listOf(Receipt(body.id, chat)))
                ensureChat(chat, group = false, at = body.at, accepted = true)
                chats.draft(chat, "")
            }
            befriend(chat)
            post(chat, Item.Message(body), body.id)
        }
        body.id
    }

    private fun MessageBody.toMessage(chat: String, author: PeerId, at: Long) = Message(
        id = id,
        chat = chat,
        author = author,
        mine = author == me,
        at = at,
        kind = if (kind == MessageKind.Call || kind == MessageKind.Notice) MessageKind.Text else kind,
        text = text.take(MAX_TEXT),
        replyId = reply?.id,
        replyAuthor = reply?.author,
        replyKind = reply?.kind,
        replyPreview = reply?.preview?.take(200),
        fileHash = file?.hash?.takeIf(blobs::valid),
        fileName = file?.name?.substringAfterLast('/')?.take(160),
        mime = file?.mime,
        size = file?.size ?: 0,
        width = file?.width ?: 0,
        height = file?.height ?: 0,
        durationMs = file?.durationMs ?: 0,
        wave = file?.wave?.take(400),
        thumb = file?.thumb?.take(12_000),
        forwarded = forwarded,
    )

    /** Stores [item] until [peer] has confirmed it, and sends it right away if they are here. */
    private suspend fun post(peer: PeerId, item: Item, message: String? = null) {
        val id = Crypto.newId()
        messages.queue(Outgoing(id = id, peer = peer, item = Wire.json.encodeToString(Item.serializer(), item), message = message))
        mesh.send(peer, Wire.Post(id, item))
    }

    private suspend fun flush(link: Link) {
        for (row in messages.queued(link.id)) {
            val item = runCatching { Wire.json.decodeFromString(Item.serializer(), row.item) }.getOrNull()
            if (item == null) messages.unqueue(row.id, row.peer) else link.send(Wire.Post(row.id, item))
        }
    }

    suspend fun edit(message: Message, text: String) = turn.withLock {
        if (!message.mine || message.deleted) return@withLock
        val item = Item.Edit(message.id, text, clock())
        if (groups.get(message.chat) != null) {
            sendToGroup(message.chat, item)
        } else {
            messages.get(message.id)?.let { messages.update(it.copy(text = text, editedAt = item.at)) }
            post(message.chat, item)
        }
    }

    suspend fun deleteForEveryone(chat: String, ids: List<String>) = turn.withLock {
        val own = messages.getAll(ids).filter { it.mine && !it.deleted }.map { it.id }
        if (own.isEmpty()) return@withLock
        val item = Item.Delete(own, clock())
        messages.unqueueMessages(own)
        if (groups.get(chat) != null) {
            sendToGroup(chat, item)
        } else {
            applyDelete(chat, me, own)
            post(chat, item)
        }
    }

    suspend fun deleteForMe(ids: List<String>) = turn.withLock {
        val files = messages.getAll(ids).mapNotNull { it.fileHash }
        messages.remove(ids)
        messages.clearReactions(ids)
        dropUnused(files)
    }

    suspend fun react(message: Message, emoji: String?) = turn.withLock {
        val item = Item.React(message.id, emoji, clock())
        if (groups.get(message.chat) != null) {
            sendToGroup(message.chat, item)
        } else {
            applyReaction(message.chat, me, item, item.at)
            post(message.chat, item)
        }
    }

    suspend fun markRead(chat: String) {
        val unread = turn.withLock {
            val ids = messages.unread(chat)
            if (ids.isEmpty()) return
            messages.markRead(chat)
            messages.getAll(ids.take(500)).filter { it.kind != MessageKind.Notice && it.kind != MessageKind.Call }
        }
        _settled.emit(chat)
        if (!settings.current.readReceipts || unread.isEmpty()) return
        turn.withLock {
            if (groups.get(chat) != null) {
                for ((author, own) in unread.groupBy { it.author }) {
                    if (author != me && !isBlocked(author)) post(author, Item.Receipt(chat, own.map { it.id }, read = true, at = clock()))
                }
            } else if (!isBlocked(chat)) {
                post(chat, Item.Read(unread.map { it.id }, clock()))
            }
        }
    }

    private val lastActivity = HashMap<String, Pair<Activity, Long>>()

    suspend fun setActivity(chat: String, activity: Activity) {
        if (!settings.current.typing) return
        val now = clock()
        val (previous, at) = lastActivity[chat] ?: (Activity.None to 0L)
        if (previous == activity && (activity == Activity.None || now - at < 3_000)) return
        lastActivity[chat] = activity to now
        val group = groups.get(chat)
        if (group == null) {
            mesh.send(chat, Wire.Typing(null, activity))
        } else {
            for (member in groups.members(chat)) mesh.send(member.peer, Wire.Typing(chat, activity))
        }
    }

    suspend fun setDraft(chat: String, draft: String) {
        if (chats.get(chat) == null) {
            if (draft.isBlank()) return
            chats.save(Chat(chat, listed = false))
        }
        chats.draft(chat, draft)
    }

    suspend fun pin(chat: String, pinned: Boolean) = chats.pin(chat, pinned)

    suspend fun mute(chat: String, muted: Boolean) {
        if (chats.get(chat) == null) chats.save(Chat(chat, listed = false))
        chats.mute(chat, muted)
    }

    suspend fun accept(chat: String) = chats.accept(chat)

    suspend fun clear(chat: String) = turn.withLock {
        val files = messages.files(chat)
        messages.clear(chat)
        _settled.emit(chat)
        dropUnused(files)
    }

    suspend fun deleteChat(chat: String) {
        clear(chat)
        chats.unlist(chat)
    }

    private suspend fun dropUnused(files: List<String>) {
        for (hash in files.distinct()) if (messages.uses(hash) == 0) {
            transfers.forget(hash)
            blobs.remove(hash)
        }
    }

    // ---- Groups ----

    suspend fun createGroup(name: String, avatar: String?, members: List<PeerId>): String = turn.withLock {
        val id = "g" + Crypto.newId()
        val everybody = listOf(ownMember(admin = true)) + members.mapNotNull { memberOf(it) }
        val now = clock()
        val info = GroupInfo(id, name.trim(), "", avatar, (id.hashCode() and 0xff) % 6, everybody, rev = 1, createdAt = now)
        ensureChat(id, group = true, at = now)
        applyState(sign(info), sender = me)
        for (member in everybody) if (member.id != me) post(member.id, Item.Group(signedState(id)!!))
        id
    }

    private fun ownMember(admin: Boolean) =
        GroupMember(me, encode(identity.publicKey), settings.current.profile?.name.orEmpty(), admin)

    private suspend fun memberOf(peer: PeerId): GroupMember? =
        peers.get(peer)?.takeIf { !it.blocked }?.let { GroupMember(it.id, encode(it.publicKey), it.name) }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)

    private fun sign(info: GroupInfo): SignedGroup {
        val raw = Wire.json.encodeToString(GroupInfo.serializer(), info)
        return SignedGroup(raw, me, encode(identity.sign(raw.encodeToByteArray())))
    }

    private suspend fun signedState(group: String): SignedGroup? = groups.get(group)?.let {
        runCatching { Wire.json.decodeFromString(SignedGroup.serializer(), it.signed) }.getOrNull()
    }

    /** Lets an admin change the group. [change] gets the current state and returns the new one. */
    suspend fun changeGroup(group: String, change: (GroupInfo) -> GroupInfo) = turn.withLock {
        changeGroupLocked(group, change)
    }

    private suspend fun changeGroupLocked(group: String, change: (GroupInfo) -> GroupInfo) {
        val info = currentInfo(group) ?: return
        if (info.members.none { it.id == me && it.admin }) return
        val changed = change(info).copy(rev = info.rev + 1)
        val state = sign(changed)
        applyState(state, sender = me)
        // Whoever was removed hears about it one last time.
        val everybody = (info.members + changed.members).map { it.id }.distinct()
        for (peer in everybody) if (peer != me && !isBlocked(peer)) post(peer, Item.Group(state))
    }

    /** The signed state with what has happened since, for example somebody leaving. */
    private suspend fun currentInfo(group: String): GroupInfo? {
        val info = signedState(group)?.open() ?: return null
        val members = groups.members(group).map { GroupMember(it.peer, encode(it.publicKey), it.name, it.admin) }
        return info.copy(members = members)
    }

    suspend fun addMembers(group: String, people: List<PeerId>) {
        val added = people.mapNotNull { memberOf(it) }
        changeGroup(group) { info -> info.copy(members = info.members + added.filter { new -> info.members.none { it.id == new.id } }) }
    }

    suspend fun removeMember(group: String, peer: PeerId) =
        changeGroup(group) { info -> info.copy(members = info.members.filter { it.id != peer }) }

    suspend fun setAdmin(group: String, peer: PeerId, admin: Boolean) = changeGroup(group) { info ->
        info.copy(members = info.members.map { if (it.id == peer) it.copy(admin = admin) else it })
    }

    suspend fun leaveGroup(group: String) = turn.withLock {
        sendToGroup(group, Item.Left(clock()))
        groups.leave(group)
        refreshCircle()
    }

    private suspend fun sendToGroup(group: String, item: Item, body: MessageBody? = null) {
        val now = body?.at ?: clock()
        val to = groups.members(group).map { it.peer }.filter { it != me && !isBlocked(it) }
        val event = GroupEvent(body?.id ?: Crypto.newId(), group, me, now, to, item)
        val raw = Wire.json.encodeToString(GroupEvent.serializer(), event)
        val signed = SignedEvent(raw, encode(identity.sign(raw.encodeToByteArray())))
        database.withTransaction {
            groups.saveEvent(EventRow(event.id, group, me, now, signed.raw, signed.signature))
            if (body != null) {
                messages.add(body.toMessage(group, me, now).copy(recipients = to.size))
                messages.addReceipts(to.map { Receipt(body.id, it) })
                ensureChat(group, group = true, at = now)
                chats.draft(group, "")
            } else {
                applyGroupItem(group, me, item, now)
            }
        }
        for (peer in to) mesh.send(peer, Wire.Group(signed))
    }

    private suspend fun compareGroups(link: Link) {
        val since = clock() - EVENT_LIFETIME
        for (group in groups.shared(link.id)) {
            link.send(Wire.GroupHave(group.id, group.rev, groups.eventIds(group.id, since)))
        }
    }

    private suspend fun onHave(link: Link, have: Wire.GroupHave) {
        val group = groups.get(have.group) ?: return
        val member = groups.members(group.id).any { it.peer == link.id }
        if (have.rev < group.rev) signedState(group.id)?.let { link.send(Wire.Post(Crypto.newId(), Item.Group(it))) }
        if (!member || !group.member) return
        val known = have.events.toHashSet()
        for (row in groups.events(group.id, clock() - EVENT_LIFETIME)) {
            if (row.id in known || row.author == link.id) continue
            val event = SignedEvent(row.raw, row.signature)
            // Only what its author meant for them.
            if (event.open()?.to?.contains(link.id) == true) link.send(Wire.Group(event))
        }
    }

    private suspend fun onGroupEvent(link: Link, signed: SignedEvent) {
        val event = signed.open() ?: return
        val group = groups.get(event.group) ?: return
        if (!group.member || event.author == me || me !in event.to) return
        val author = groups.members(group.id).firstOrNull { it.peer == event.author } ?: return
        if (!Crypto.verify(author.publicKey, signed.raw.encodeToByteArray(), decode(signed.signature))) return
        val at = minOf(clock(), if (link.id == event.author) event.at + link.clockOffset else event.at)
        val fresh = groups.saveEvent(EventRow(event.id, group.id, event.author, at, signed.raw, signed.signature)) != -1L
        // Messages of somebody we have blocked stay out of sight, but we remember having seen them.
        if (fresh && !isBlocked(event.author)) applyGroupItem(group.id, event.author, event.item, at)
        val message = event.item as? Item.Message
        if (message != null && !isBlocked(event.author)) {
            if (fresh) post(event.author, Item.Receipt(group.id, listOf(message.body.id), read = false, at = clock()))
        }
    }

    private suspend fun applyGroupItem(group: String, author: PeerId, item: Item, at: Long) {
        when (item) {
            is Item.Message -> receive(group, true, author, item.body, at)
            is Item.Edit -> applyEdit(group, author, item, at)
            is Item.Delete -> applyDelete(group, author, item.messages)
            is Item.React -> applyReaction(group, author, item, at)
            is Item.Left -> {
                val rest = groups.members(group).filter { it.peer != author }
                groups.clearMembers(group)
                // Somebody has to be able to look after the group.
                val orphaned = rest.isNotEmpty() && rest.none { it.admin }
                groups.saveMembers(rest.mapIndexed { index, member ->
                    member.copy(position = index, admin = member.admin || orphaned && index == 0)
                })
                notice(group, author, "left", at = at)
                if (author != me) refreshCircle()
            }
            else -> Unit
        }
    }

    /** Takes over a new state of a group if it is newer and signed by somebody who may change it. */
    private suspend fun applyState(state: SignedGroup, sender: PeerId): Boolean {
        val info = state.open() ?: return false
        if (info.members.size > MAX_MEMBERS || !info.id.startsWith("g")) return false
        val current = groups.get(info.id)
        if (current != null && (info.rev < current.rev || info.rev == current.rev && state.by <= current.editor)) return false
        val before = groups.members(info.id)
        val key = when {
            state.by == me -> identity.publicKey
            current != null && before.isNotEmpty() -> before.firstOrNull { it.peer == state.by && it.admin }?.publicKey
            // A new group: whoever invites us vouches for it.
            else -> info.members.firstOrNull { it.id == state.by && it.admin }?.key?.let(::decode)
        } ?: return false
        if (Crypto.peerId(key) != state.by || !Crypto.verify(key, state.raw.encodeToByteArray(), decode(state.signature))) return false
        if (info.members.any { Crypto.peerId(decode(it.key)) != it.id }) return false
        val member = info.members.any { it.id == me }
        if (current == null && !member) return false
        val now = clock()
        val row = GroupRow(
            id = info.id,
            name = info.name.take(60).ifBlank { "?" },
            about = info.about.take(400),
            avatar = info.avatar?.takeIf(blobs::valid),
            accent = info.accent,
            rev = info.rev,
            editor = state.by,
            createdAt = info.createdAt,
            signed = Wire.json.encodeToString(SignedGroup.serializer(), state),
            member = member,
        )
        groups.save(row)
        groups.clearMembers(info.id)
        groups.saveMembers(info.members.mapIndexed { index, it ->
            Member(info.id, it.id, it.name.take(60), decode(it.key), it.admin, index)
        })
        ensureChat(info.id, group = true, at = if (current == null) now else 0)
        describe(current, before.map { it.peer }, info, state.by, now)
        refreshCircle()
        val holders = (listOf(sender, state.by) + info.members.map { it.id }).distinct() - me
        transfers.want(row.avatar, 0, holders)
        if (current == null) mesh.link(sender)?.let { compareGroups(it) }
        return true
    }

    /** Writes into the chat what has changed. */
    private suspend fun describe(old: GroupRow?, before: List<PeerId>, info: GroupInfo, by: PeerId, at: Long) {
        if (old == null) return notice(info.id, by, "created", at = at, unread = by != me)
        val now = info.members.map { it.id }
        val added = now - before.toSet()
        val removed = before - now.toSet()
        if (added.isNotEmpty()) notice(info.id, by, "added", added, at)
        if (removed.isNotEmpty()) notice(info.id, by, "removed", removed, at)
        if (old.name != info.name) notice(info.id, by, "renamed", listOf(info.name.replace(',', ' ')), at)
        if (old.avatar != info.avatar) notice(info.id, by, "picture", at = at)
    }

    /** A line like "Ana added Bek". It is stored as a code and put into words when it is shown. */
    private suspend fun notice(
        chat: String, by: PeerId, what: String, about: List<String> = emptyList(), at: Long, unread: Boolean = false,
    ) {
        messages.add(
            Message(
                id = "n" + Crypto.newId(), chat = chat, author = by, mine = false, at = at, kind = MessageKind.Notice,
                text = "$what|$by|${about.joinToString(",")}", read = !unread,
            ),
        )
        chats.touch(chat, at)
    }

    // ---- Receiving ----

    private suspend fun receive(chat: String, group: Boolean, author: PeerId, body: MessageBody, at: Long) {
        val open = openChat == chat
        val message = body.toMessage(chat, author, at)
        if (messages.add(message) == -1L) return
        ensureChat(chat, group, at)
        fetchFile(message)
        _activity.update { all -> all[chat]?.let { all + (chat to it - author) } ?: all }
        if (!open) fresh += message
    }

    /** Big files wait until the user asks for them. */
    private suspend fun fetchFile(message: Message) {
        if (message.fileHash != null && message.size <= AUTOMATIC_SIZE) download(message)
    }

    /** Fetches the file of a message from its author, or in a group from anybody who has it. */
    suspend fun download(message: Message) {
        val others = if (groups.get(message.chat) != null) groups.members(message.chat).map { it.peer } else emptyList()
        transfers.want(message.fileHash, message.size, (listOf(message.author) + others).distinct() - me)
    }

    private suspend fun applyEdit(chat: String, author: PeerId, item: Item.Edit, at: Long) {
        val message = messages.get(item.message) ?: return
        if (message.author != author || message.chat != chat || message.deleted) return
        messages.update(message.copy(text = item.text.take(MAX_TEXT), editedAt = at))
    }

    private suspend fun applyDelete(chat: String, author: PeerId, ids: List<String>) {
        val own = messages.getAll(ids).filter { it.author == author && it.chat == chat && !it.deleted }
        for (message in own) {
            messages.update(
                message.copy(
                    deleted = true, text = "", fileHash = null, fileName = null, thumb = null, wave = null, size = 0,
                    replyId = null, replyPreview = null, kind = MessageKind.Text, read = true,
                ),
            )
        }
        messages.clearReactions(own.map { it.id })
        dropUnused(own.mapNotNull { it.fileHash })
        if (own.isNotEmpty() && author != me) _settled.emit(chat)
    }

    private suspend fun applyReaction(chat: String, author: PeerId, item: Item.React, at: Long) {
        val message = messages.get(item.message) ?: return
        if (message.chat != chat || message.deleted) return
        val emoji = item.emoji
        if (emoji == null) messages.unreact(message.id, author) else messages.react(Reaction(message.id, author, emoji.take(16), at))
    }

    /** Returns false for something the other side should stop sending and mark as undeliverable. */
    private suspend fun onItem(link: Link, item: Item): Boolean {
        val peer = link.id
        fun local(at: Long) = minOf(clock(), at + link.clockOffset)
        when (item) {
            is Item.Message -> {
                val at = local(item.body.at)
                val sender = peers.get(peer)
                // Written while we had them blocked: blocking would mean little if it all came later.
                if (sender != null && at in sender.blockedAt..sender.unblockedAt) return false
                receive(peer, false, peer, item.body, at)
            }
            is Item.Edit -> applyEdit(peer, peer, item, local(item.at))
            is Item.Delete -> applyDelete(peer, peer, item.messages)
            is Item.React -> applyReaction(peer, peer, item, local(item.at))
            is Item.Read -> {
                messages.markDelivered(item.messages, peer, local(item.at))
                messages.markSeen(item.messages, peer, local(item.at))
                messages.countReceipts(item.messages)
            }
            is Item.Receipt -> {
                messages.markDelivered(item.messages, peer, local(item.at))
                if (item.read) messages.markSeen(item.messages, peer, local(item.at))
                messages.countReceipts(item.messages)
            }
            is Item.Group -> applyState(item.state, sender = peer)
            is Item.Left -> Unit
        }
        return true
    }

    private suspend fun onGot(peer: PeerId, id: String, refused: Boolean) {
        val row = messages.queuedItem(id, peer) ?: return
        messages.unqueue(id, peer)
        val message = row.message ?: return
        if (refused) {
            messages.fail(message, true)
        } else {
            messages.markDelivered(listOf(message), peer, clock())
            messages.countReceipts(listOf(message))
        }
    }

    /** Sends a message again that the other side had refused. */
    suspend fun retry(message: Message) = turn.withLock {
        val file = message.file
        val body = MessageBody(message.id, clock(), message.kind, message.text, null, file, message.forwarded)
        messages.fail(message.id, false)
        post(message.chat, Item.Message(body), message.id)
    }

    // ---- What the network tells us ----

    private suspend fun meet(link: Link, card: ProfileCard) {
        val known = link.peer ?: return
        val old = peers.get(known.id)
        val base = old ?: Peer(known.id, known.publicKey, card.name)
        peers.save(base.with(card).copy(lastSeen = clock(), address = link.address.hostAddress))
        if (old == null) refreshCircle()
    }

    override suspend fun onLinkUp(link: Link) {
        val card = link.profile ?: return
        turn.withLock {
            meet(link, card)
            flush(link)
            compareGroups(link)
        }
        transfers.want(card.avatar, 0, listOf(link.id))
        transfers.want(card.cover, 0, listOf(link.id))
        transfers.linkUp()
    }

    override suspend fun onLinkDown(peer: PeerId) {
        peers.seen(peer, clock())
        _activity.update { all -> all.mapValues { it.value - peer } }
        transfers.linkDown()
        onPeerGone(peer)
    }

    override suspend fun onPeek(link: Link) {
        val card = link.profile ?: return
        turn.withLock { meet(link, card) }
        transfers.wantOver(link, card.avatar)
        transfers.wantOver(link, card.cover)
    }

    override suspend fun onWire(link: Link, wire: Wire) {
        // A visitor who has not introduced themselves only gets to see the pictures of our profile.
        if (link.peer == null || link.peeking) {
            when (wire) {
                is Wire.BlobGet -> {
                    val card = settings.current.profile
                    transfers.onGet(link, wire, allowed = wire.hash == card?.avatar || wire.hash == card?.cover)
                }
                is Wire.BlobMissing -> transfers.onMissing(link, wire.transfer)
                else -> Unit
            }
            return
        }
        when (wire) {
            is Wire.Profile -> {
                turn.withLock { meet(link, wire.profile) }
                transfers.want(wire.profile.avatar, 0, listOf(link.id))
                transfers.want(wire.profile.cover, 0, listOf(link.id))
            }
            is Wire.Typing -> showActivity(link.id, wire)
            is Wire.Post -> {
                val accepted = store { onItem(link, wire.item) }
                link.send(if (accepted) Wire.Got(wire.id) else Wire.Refused(wire.id))
            }
            is Wire.Got -> turn.withLock { onGot(link.id, wire.id, refused = false) }
            is Wire.Refused -> turn.withLock { onGot(link.id, wire.id, refused = true) }
            is Wire.Group -> store { onGroupEvent(link, wire.event) }
            is Wire.GroupHave -> turn.withLock { onHave(link, wire) }
            is Wire.BlobGet -> transfers.onGet(link, wire, allowed = true)
            is Wire.BlobMissing -> transfers.onMissing(link, wire.transfer)
            is Wire.BlobStop -> transfers.onStop(link, wire.transfer)
            is Wire.Call -> onSignal(link, wire.call, wire.signal)
            else -> Unit
        }
    }

    private suspend fun <T> store(work: suspend () -> T): T {
        val arrived: List<Message>
        val result = turn.withLock {
            fresh.clear()
            val result = database.withTransaction { work() }
            arrived = fresh.toList()
            result
        }
        arrived.forEach { _arrivals.emit(it) }
        return result
    }

    override suspend fun onBulk(link: Link, transfer: Int, offset: Long, data: ByteArray) =
        transfers.onBulk(link, transfer, offset, data)

    private suspend fun showActivity(peer: PeerId, wire: Wire.Typing) {
        val chat = wire.group ?: peer
        if (wire.group != null && groups.members(chat).none { it.peer == peer }) return
        val key = chat to peer
        synchronized(activityEnds) {
            activityEnds.remove(key)?.cancel()
            _activity.update { all ->
                val here = all[chat].orEmpty()
                all + (chat to if (wire.activity == Activity.None) here - peer else here + (peer to wire.activity))
            }
            if (wire.activity != Activity.None) {
                activityEnds[key] = scope.launch {
                    delay(6_000)
                    _activity.update { all -> all + (chat to all[chat].orEmpty() - peer) }
                }
            }
        }
    }

    // ---- Calls leave a trace in the chat ----

    suspend fun logCall(
        call: String, chat: String, author: PeerId, at: Long, video: Boolean, result: CallResult, durationMs: Long,
    ) = turn.withLock {
        val group = groups.get(chat) != null
        messages.add(
            Message(
                id = "c$call", chat = chat, author = author, mine = author == me, at = at, kind = MessageKind.Call,
                read = !(author != me && result == CallResult.Missed), durationMs = durationMs, callVideo = video,
                callResult = result,
            ),
        )
        ensureChat(chat, group, at, accepted = author == me || result == CallResult.Answered)
        if (!group && (author == me || result == CallResult.Answered)) befriend(chat)
    }

    companion object {
        const val MAX_TEXT = 20_000
        const val MAX_MEMBERS = 128
        const val AUTOMATIC_SIZE = 100L * 1024 * 1024
        private const val EVENT_LIFETIME = 14L * 24 * 60 * 60 * 1000
    }
}
