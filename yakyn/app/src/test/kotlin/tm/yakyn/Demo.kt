package tm.yakyn

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.room.Room
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.util.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import tm.yakyn.chat.VoiceRecorder
import tm.yakyn.core.Identity
import tm.yakyn.core.MessageKind
import tm.yakyn.core.PeerId
import tm.yakyn.core.Presence
import tm.yakyn.core.ProfileCard
import tm.yakyn.data.Appearance
import tm.yakyn.data.Blobs
import tm.yakyn.data.CallResult
import tm.yakyn.data.Chat
import tm.yakyn.data.GroupRow
import tm.yakyn.data.Member
import tm.yakyn.data.Message
import tm.yakyn.data.Peer
import tm.yakyn.data.Reaction
import tm.yakyn.data.Settings
import tm.yakyn.data.YakynDatabase

/** A phone with a life: people, chats, pictures and calls to look at in screenshots. */
class Demo(context: Context, populated: Boolean = true, appearance: Appearance = Appearance.Dark, textScale: Float = 1f) {
    private val directory = File(context.cacheDir, "demo-${System.nanoTime()}").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val now = System.currentTimeMillis()
    private val blobs = Blobs(File(directory, "files"))
    private val database = Room.inMemoryDatabaseBuilder(context, YakynDatabase::class.java).allowMainThreadQueries().build()
    private val settings = Settings(context, scope, directory)
    val present = MutableStateFlow<Map<PeerId, Presence>>(emptyMap())
    val ids = HashMap<String, PeerId>()
    val group = "gofis"

    val graph: Graph

    init {
        runBlocking {
            if (populated) {
                val own = picture(3)
                settings.update { it.copy(profile = ProfileCard("Deniz Arslan", "Yazılım geliştirici", "Kod yazarım, çay içerim. Bir şeye ihtiyacın olursa kapım açık.", "2. kat, oda 7", avatar = own, accent = 0, rev = 1), appearance = appearance, textScale = textScale) }
            } else {
                settings.update { it.copy(appearance = appearance) }
            }
        }
        graph = Graph(context, scope, database, settings, blobs, present = present)
        if (populated) runBlocking { fill() }
    }

    private suspend fun person(name: String, title: String, accent: Int, photo: Int?, here: Boolean, about: String = "", place: String = "", seen: Long = 0): PeerId {
        val key = Identity.create().publicKey
        val id = tm.yakyn.core.Crypto.peerId(key)
        ids[name] = id
        val card = ProfileCard(name, title, about, place, phone = if (photo != null) "+993 65 12 34 56" else "", email = if (accent == 1) "aylar@ofis.tm" else "", link = if (accent == 1) "aylar.design" else "", avatar = photo?.let { picture(it) }, accent = accent)
        database.peers().save(Peer(id, key, name, contact = true).with(card).copy(lastSeen = seen))
        if (here) present.value += id to Presence(id, key, card, InetAddress.getByName("192.168.1.${20 + present.value.size}"), true)
        return id
    }

    private suspend fun fill() {
        val me = graph.messenger.me
        val aylar = person("Aýlar Berdiýewa", "Tasarımcı", 1, 1, true, "Renkleri ve sessizliği severim. Yeni proje için bana yaz.", "3. kat, oda 12")
        val kerem = person("Kerem Yıldız", "Muhasebe", 2, 2, true)
        val merjen = person("Merjen Ataýewa", "Öğretmen", 4, null, true)
        val dowlet = person("Döwlet", "", 5, 4, true)
        val selin = person("Selin Aksoy", "Fotoğrafçı", 3, 5, false, seen = now - 40 * 60_000)
        person("Oraz Nuryýew", "Sistem yöneticisi", 0, null, true)
        person("Leyla", "Stajyer", 4, null, true)
        val chats = database.chats()
        val groups = database.groups()
        val messages = database.messages()
        chats.save(Chat(aylar, pinned = true, updatedAt = now, accepted = true))
        chats.save(Chat(group, isGroup = true, updatedAt = now - 9 * 60_000, accepted = true))
        chats.save(Chat(kerem, updatedAt = now - 60 * 60_000, accepted = true))
        chats.save(Chat(merjen, updatedAt = now - 3 * 60 * 60_000, accepted = true, muted = true))
        chats.save(Chat(selin, updatedAt = now - 26 * 60 * 60_000, accepted = true))
        chats.save(Chat(dowlet, updatedAt = now - 50 * 60 * 60_000, accepted = true, draft = "Yarın gelirken"))
        groups.save(GroupRow(group, "Ofis çay ekibi", "Çay saati 16.00, geç kalan demler.", null, 5, 3, me, now, "", true))
        groups.saveMembers(listOf(me to "Deniz", aylar to "Aýlar Berdiýewa", kerem to "Kerem Yıldız", merjen to "Merjen Ataýewa", dowlet to "Döwlet").mapIndexed { i, (id, name) -> Member(group, id, name, ByteArray(65), i < 2, i) })
        var number = 0
        suspend fun say(chat: String, author: PeerId, minutes: Long, text: String = "", more: (Message) -> Message = { it }) {
            val mine = author == me
            messages.add(more(Message("m${number++}", chat, author, mine, now - minutes * 60_000, text = text, read = true, recipients = if (mine) 1 else 0, delivered = if (mine) 1 else 0, seen = if (mine) 1 else 0)))
        }
        say(aylar, aylar, 26 * 60, "Selam! Yeni logo taslakları hazır.")
        say(aylar, me, 26 * 60 - 2, "Harika, akşama bakarım 👌")
        say(aylar, aylar, 34, "Baktın mı?")
        say(aylar, me, 31, "Baktım, ikincisi çok iyi olmuş. İki şeklin üst üste geldiği yerdeki ışık fikrine bayıldım.")
        val photo = picture(6, 900, 640)
        say(aylar, aylar, 28, "Çatıdan çektim, renkler tam buradan geliyor") { it.copy(kind = MessageKind.Image, fileHash = photo, width = 900, height = 640, size = 90_000, mime = "image/jpeg", fileName = "a.jpg") }
        val number2 = number
        say(aylar, me, 25, "Çok güzelmiş 😍") { it.copy(replyId = "m${number2 - 1}", replyAuthor = aylar, replyKind = MessageKind.Image, replyPreview = "Çatıdan çektim, renkler tam buradan geliyor") }
        messages.react(Reaction("m${number2 - 1}", me, "❤️", now))
        val random = Random(4)
        val voice = blobs.add(ByteArray(2000) { it.toByte() })
        say(aylar, aylar, 12) { it.copy(kind = MessageKind.Voice, fileHash = voice, durationMs = 17_000, size = 2000, mime = "audio/mp4", wave = VoiceRecorder.encodeWave(List(90) { i -> (0.25f + 0.6f * kotlin.math.abs(kotlin.math.sin(i / 7f)) * random.nextFloat()) })) }
        val slides = blobs.add(ByteArray(10))
        say(aylar, me, 8) { it.copy(kind = MessageKind.File, fileHash = slides, fileName = "Sunum son hâli.pdf", mime = "application/pdf", size = 2_400_000) }
        say(aylar, me, 7, "Bu da sunumun son hâli")
        say(aylar, aylar, 1, "Teşekkürler! Çayı koyuyorum, geliyor musun?") { it.copy(read = false) }
        say(group, me, 200) { it.copy(kind = MessageKind.Notice, text = "created|$me|") }
        say(group, kerem, 62, "Bugün çay sırası kimde?")
        say(group, dowlet, 61, "Bende değil 😄")
        say(group, dowlet, 61, "Dün ben demledim")
        say(group, me, 40, "Ben hallederim") { it.copy(recipients = 4, delivered = 4, seen = 3) }
        messages.react(Reaction("m${number - 1}", kerem, "👍", now))
        messages.react(Reaction("m${number - 1}", dowlet, "👍", now))
        messages.react(Reaction("m${number - 1}", merjen, "❤️", now))
        say(group, merjen, 9, "Kurabiye getirdim, mutfakta") { it.copy(read = false) }
        say(group, merjen, 9, "🍪🍪") { it.copy(read = false) }
        say(kerem, me, 60, "Fatura sende mi?") { it.copy(seen = 0) }
        say(merjen, merjen, 180) { it.copy(kind = MessageKind.Call, callVideo = true, callResult = CallResult.Missed, read = false) }
        say(selin, me, 26 * 60) { it.copy(kind = MessageKind.Call, callResult = CallResult.Answered, durationMs = 754_000) }
        say(dowlet, dowlet, 50 * 60, "Olur, haber veririm")
        say(aylar, aylar, 70 * 60) { it.copy(kind = MessageKind.Call, callVideo = true, callResult = CallResult.Answered, durationMs = 192_000) }
    }

    /** A little landscape at dusk, different for every number. */
    private suspend fun picture(seed: Int, width: Int = 400, height: Int = 400): String {
        val random = Random(seed * 77L)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val hue = (seed * 67f) % 360
        fun color(h: Float, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf((h + 360) % 360, s, v))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), intArrayOf(color(hue + 200, 0.55f, 0.45f), color(hue + 160, 0.45f, 0.85f), color(hue + 30, 0.55f, 1f)), null, Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
        paint.shader = null
        paint.color = color(hue + 45, 0.2f, 1f)
        canvas.drawCircle(width * (0.3f + random.nextFloat() * 0.4f), height * 0.45f, height * 0.12f, paint)
        for (layer in 0..3) {
            paint.color = color(hue + 200 - layer * 8, 0.5f, 0.55f - layer * 0.12f)
            val path = Path()
            val base = height * (0.55f + layer * 0.11f)
            path.moveTo(0f, height.toFloat())
            path.lineTo(0f, base)
            for (step in 1..6) path.quadTo(width * (step - 0.5f) / 6, base - random.nextFloat() * height * 0.16f, width * step / 6f, base + random.nextFloat() * height * 0.03f)
            path.lineTo(width.toFloat(), height.toFloat())
            canvas.drawPath(path, paint)
        }
        return blobs.add(ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray())
    }
}
