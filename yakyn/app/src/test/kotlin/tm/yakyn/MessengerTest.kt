package tm.yakyn

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import tm.yakyn.chat.Messenger
import tm.yakyn.core.Activity
import tm.yakyn.core.FileRef
import tm.yakyn.core.Lan
import tm.yakyn.core.Lane
import tm.yakyn.core.MessageKind
import tm.yakyn.core.ProfileCard
import tm.yakyn.data.Blobs
import tm.yakyn.data.CallResult
import tm.yakyn.data.Message
import tm.yakyn.data.Settings
import tm.yakyn.data.Visibility
import tm.yakyn.data.YakynDatabase

/** Complete messengers, each with its own database, talking to each other over real sockets. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = android.app.Application::class)
class MessengerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val port = 46_000 + (System.nanoTime() % 1_500).toInt()
    private val phones = ArrayList<Phone>()

    private inner class Phone(val name: String) {
        val directory = File(context.cacheDir, "$name-${System.nanoTime()}").apply { mkdirs() }
        val identity = Settings.identity(directory)
        var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val settings = Settings(context, scope, directory)
        val database = Room.inMemoryDatabaseBuilder(context, YakynDatabase::class.java).build()
        val blobs = Blobs(File(directory, "files"))
        var messenger = Messenger(identity, database, settings, blobs, scope, loopback, port)
        val id get() = identity.id

        init {
            phones += this
            runBlocking { settings.update { it.copy(profile = ProfileCard(name, accent = 2, rev = 1)) } }
            start()
        }

        fun start() = runBlocking { messenger.start() }

        /** Like leaving the building and coming back: the data stays. */
        fun leave() = messenger.stop()

        fun comeBack() {
            messenger = Messenger(identity, database, settings, blobs, scope, loopback, port)
            start()
        }

        suspend fun chat(id: String) = database.messages().watch(id, 200).first().reversed()

        suspend fun texts(id: String) = chat(id).filter { it.kind == MessageKind.Text }.map { it.text }

        suspend fun message(id: String): Message? = database.messages().get(id)

        fun sees(other: Phone) = messenger.mesh.present.value.containsKey(other.id)

        fun linked(other: Phone) = messenger.mesh.link(other.id) != null
    }

    @After
    fun switchOff() = phones.forEach {
        it.messenger.stop()
        it.scope.cancel()
    }

    private suspend fun until(what: String, seconds: Int = 20, condition: suspend () -> Boolean) {
        repeat(seconds * 20) {
            if (condition()) return
            delay(50)
        }
        throw AssertionError("still waiting for: $what")
    }

    private suspend fun meet(vararg all: Phone) =
        until("everybody to meet") { all.all { a -> all.all { b -> a === b || a.linked(b) } } }

    @Test
    fun `a message arrives, is read, answered, edited and deleted`() = runBlocking {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        meet(ana, bek)
        val id = ana.messenger.send(bek.id, "Merhaba, nasılsın? 👋")
        until("delivery") { ana.message(id)?.delivered == 1 }
        assertEquals("Merhaba, nasılsın? 👋", bek.message(id)!!.text)
        assertEquals(0, ana.message(id)!!.seen)
        assertEquals(1, bek.database.chats().watchList().first().single().unread)
        assertFalse("Bek has not answered yet", bek.database.chats().get(ana.id)!!.accepted)

        bek.messenger.markRead(ana.id)
        until("the read receipt") { ana.message(id)?.seen == 1 }
        val answer = bek.messenger.send(ana.id, "İyiyim", reply = bek.message(id))
        until("the answer") { ana.message(answer) != null }
        assertEquals(id, ana.message(answer)!!.replyId)
        assertEquals("Merhaba, nasılsın? 👋", ana.message(answer)!!.replyPreview)

        ana.messenger.react(ana.message(answer)!!, "❤️")
        until("the reaction") { bek.database.messages().watchReactions(ana.id).first().singleOrNull()?.emoji == "❤️" }
        ana.messenger.react(ana.message(answer)!!, null)
        until("no reaction") { bek.database.messages().watchReactions(ana.id).first().isEmpty() }

        ana.messenger.edit(ana.message(id)!!, "Merhaba!")
        until("the edit") { bek.message(id)?.text == "Merhaba!" }
        assertTrue(bek.message(id)!!.editedAt > 0)
        // Nobody can change what somebody else wrote.
        ana.messenger.edit(ana.message(answer)!!, "Kötüyüm")
        ana.messenger.deleteForEveryone(bek.id, listOf(answer, id))
        until("the deletion") { bek.message(id)?.deleted == true }
        assertEquals("", bek.message(id)!!.text)
        assertEquals("İyiyim", bek.message(answer)!!.text)
        assertFalse(ana.message(answer)!!.deleted)

        ana.messenger.setActivity(bek.id, Activity.Typing)
        until("typing") { bek.messenger.activity.value[ana.id]?.get(ana.id) == Activity.Typing }
        ana.messenger.setActivity(bek.id, Activity.None)
        until("not typing") { bek.messenger.activity.value[ana.id].orEmpty().isEmpty() }
    }

    @Test
    fun `a notification finds the message it is about`() = runBlocking {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        val found = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
        bek.scope.launch {
            bek.messenger.arrivals.collect { message -> found += bek.database.messages().latestUnread(message.chat).any { it.id == message.id } }
        }
        meet(ana, bek)
        repeat(20) { ana.messenger.send(bek.id, "number $it") }
        until("twenty") { found.size == 20 }
        assertTrue("announced before it was stored", found.all { it })
        // Whoever is looking at the chat does not need to be told.
        bek.messenger.openChat = ana.id
        ana.messenger.send(bek.id, "one more")
        until("one more") { "one more" in bek.texts(ana.id) }
        delay(200)
        assertEquals(20, found.size)
    }

    @Test
    fun `messages wait until the other one is back`() = runBlocking {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        meet(ana, bek)
        bek.leave()
        until("Bek is gone") { !ana.sees(bek) }
        val first = ana.messenger.send(bek.id, "bir")
        val second = ana.messenger.send(bek.id, "iki")
        delay(500)
        assertEquals(0, ana.message(first)!!.delivered)
        bek.comeBack()
        until("both") { ana.message(first)?.delivered == 1 && ana.message(second)?.delivered == 1 }
        assertEquals(listOf("bir", "iki"), bek.texts(ana.id))
        assertTrue(ana.database.messages().queued(bek.id).isEmpty())
    }

    @Test
    fun `a blocked person can neither see us nor send anything`() = runBlocking {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        meet(ana, bek)
        ana.messenger.send(bek.id, "selam")
        until("selam") { bek.texts(ana.id) == listOf("selam") }

        ana.messenger.block(bek.id)
        until("Bek is blind") { !bek.sees(ana) && !ana.sees(bek) }
        val lost = bek.messenger.send(ana.id, "beni görüyor musun?")
        delay(5_000)
        assertFalse(bek.sees(ana))
        assertNull(ana.message(lost))
        assertEquals(0, bek.message(lost)!!.delivered)
        ana.messenger.send(bek.id, "this must not be stored")
        assertEquals(listOf("selam"), ana.texts(bek.id))

        ana.messenger.unblock(bek.id)
        meet(ana, bek)
        until("the old message is refused") { bek.message(lost)?.failed == true }
        assertNull("nothing written during the block comes through later", ana.message(lost))
        bek.messenger.send(ana.id, "tekrar merhaba")
        until("new ones do") { "tekrar merhaba" in ana.texts(bek.id) }
        bek.messenger.retry(bek.message(lost)!!)
        until("and the old one when it is sent again") { bek.message(lost)?.delivered == 1 }
    }

    @Test
    fun `in contacts mode strangers see nothing until we write to them`() = runBlocking {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        meet(ana, bek)
        ana.messenger.setVisibility(Visibility.Contacts)
        until("only Ana sees") { !bek.sees(ana) && ana.sees(bek) }
        assertFalse(ana.linked(bek))
        assertEquals("Bek", ana.database.peers().get(bek.id)!!.name)
        val id = ana.messenger.send(bek.id, "merhaba")
        until("delivery") { ana.message(id)?.delivered == 1 }
        until("Bek sees her now") { bek.sees(ana) }
    }

    @Test
    fun `files travel, also in both directions at once and after an interruption`() = runBlocking {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        meet(ana, bek)
        val bytes = ByteArray(9_000_000) { (it * 31 + it / 7).toByte() }
        val (hash, size) = ana.blobs.add(bytes.inputStream())
        val other = bek.blobs.add(ByteArray(3_000_000) { it.toByte() })
        ana.messenger.send(bek.id, kind = MessageKind.File, file = FileRef(hash, "../../etc/tatil.mp4", "video/mp4", size))
        bek.messenger.send(ana.id, kind = MessageKind.File, file = FileRef(other, "a.bin", "application/octet-stream", 3_000_000))
        until("both files") { bek.blobs.has(hash) && ana.blobs.has(other) }
        assertTrue(bek.blobs.file(hash).readBytes().contentEquals(bytes))
        val received = bek.chat(ana.id).first { !it.mine }
        assertEquals("names cannot point anywhere", "tatil.mp4", received.fileName)
        until("no progress left") { bek.messenger.transfers.progress.value.isEmpty() }

        // Half of a file is already there; only the rest is sent.
        val large = ByteArray(5_000_000) { (it * 7).toByte() }
        val (largeHash, largeSize) = ana.blobs.add(large.inputStream())
        bek.blobs.part(largeHash).writeBytes(large.copyOf(2_500_000))
        ana.messenger.send(bek.id, kind = MessageKind.File, file = FileRef(largeHash, "b.bin", "x/y", largeSize))
        until("the rest") { bek.blobs.has(largeHash) }
        assertTrue(bek.blobs.file(largeHash).readBytes().contentEquals(large))

        bek.messenger.clear(ana.id)
        assertFalse("files go with their messages", bek.blobs.has(hash))
    }

    @Test
    fun `a group works without a server, also for somebody who was away`() = runBlocking {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        val jan = Phone("Jan")
        meet(ana, bek, jan)
        val group = ana.messenger.createGroup("Ofis", null, listOf(bek.id, jan.id))
        until("invitations") { bek.database.groups().get(group) != null && jan.database.groups().get(group) != null }
        assertEquals(3, jan.database.groups().members(group).size)
        val hello = ana.messenger.send(group, "herkese selam")
        until("everybody has it") { ana.message(hello)?.delivered == 2 }
        jan.messenger.markRead(group)
        until("Jan has read it") { ana.message(hello)?.seen == 1 }

        // Jan leaves, Ana writes and leaves too. Bek hands the message on.
        jan.leave()
        until("Jan is gone") { !ana.sees(jan) && !bek.sees(jan) }
        val missed = ana.messenger.send(group, "toplantı 3'te")
        until("Bek has it") { bek.message(missed) != null }
        ana.leave()
        until("Ana is gone") { !bek.sees(ana) }
        jan.comeBack()
        until("Jan gets it from Bek") { jan.message(missed)?.text == "toplantı 3'te" }
        assertEquals(ana.id, jan.message(missed)!!.author)
        ana.comeBack()
        until("Ana learns that it arrived") { ana.message(missed)?.delivered == 2 }

        // Only admins change the group.
        bek.messenger.changeGroup(group) { it.copy(name = "Benim") }
        delay(300)
        assertEquals("Ofis", ana.database.groups().get(group)!!.name)
        ana.messenger.changeGroup(group) { it.copy(name = "Ofis 2") }
        until("the new name") { bek.database.groups().get(group)!!.name == "Ofis 2" }

        ana.messenger.removeMember(group, jan.id)
        until("Jan is out") { jan.database.groups().get(group)!!.member.not() }
        val secret = ana.messenger.send(group, "Jan duymasın")
        until("Bek has it") { bek.message(secret) != null }
        delay(500)
        assertNull(jan.message(secret))

        // The only admin leaves, so somebody else takes over.
        ana.messenger.leaveGroup(group)
        until("Bek is admin") { bek.database.groups().members(group).singleOrNull()?.let { it.peer == bek.id && it.admin } == true }
        val notices = bek.chat(group).filter { it.kind == MessageKind.Notice }.map { it.text.substringBefore('|') }
        assertEquals(listOf("created", "renamed", "removed", "left"), notices)
    }

    @Test
    fun `calls are remembered and the list shows the last thing that happened`() = runBlocking {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        meet(ana, bek)
        ana.messenger.logCall("x", bek.id, bek.id, System.currentTimeMillis(), true, CallResult.Missed, 0)
        val row = ana.database.chats().watchList().first().single()
        assertEquals(MessageKind.Call, row.last!!.kind)
        assertEquals("Bek", row.name)
        assertEquals(1, row.unread)
        assertEquals(CallResult.Missed, ana.database.messages().watchCalls().first().single().message.callResult)
        ana.messenger.send(bek.id, "%100 emin misin?")
        assertEquals(1, ana.database.messages().search("\\%100").size)
        assertEquals(0, ana.database.messages().search("\\_").size)
        ana.messenger.deleteChat(bek.id)
        assertTrue(ana.database.chats().watchList().first().isEmpty())
    }

    private companion object {
        val loopback = Lan {
            listOf(Lane(NetworkInterface.getByName("lo"), InetAddress.getByName("127.0.0.1") as Inet4Address, 8))
        }
    }
}
