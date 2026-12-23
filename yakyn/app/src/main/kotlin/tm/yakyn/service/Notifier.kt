package tm.yakyn.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.launch
import tm.yakyn.Graph
import tm.yakyn.MainActivity
import tm.yakyn.R
import tm.yakyn.call.CallActivity
import tm.yakyn.call.CallState
import tm.yakyn.core.MessageKind
import tm.yakyn.core.PeerId
import tm.yakyn.data.Message
import tm.yakyn.ui.describe
import tm.yakyn.ui.parts.initials
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.yakyn

/** Everything the app says outside of its own window. */
@SuppressLint("MissingPermission") // Without the permission Android silently drops notifications, which is right.
class Notifier(private val graph: Graph) {
    private val context get() = graph.context
    private val manager = NotificationManagerCompat.from(graph.context)

    init {
        createChannels()
        graph.scope.launch { graph.messenger.arrivals.collect(::arrived) }
        graph.scope.launch { graph.messenger.settled.collect { manager.cancel(it, MESSAGE) } }
    }

    private fun createChannels() {
        fun channel(id: String, name: Int, importance: Int, more: NotificationChannel.() -> Unit = {}) =
            NotificationChannel(id, context.getString(name), importance).apply(more)
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                channel(MESSAGES, R.string.channel_messages, NotificationManager.IMPORTANCE_HIGH) { enableVibration(true) },
                channel(RINGING, R.string.channel_calls, NotificationManager.IMPORTANCE_HIGH) {
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    )
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 700, 500, 700, 900)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                channel(TALKING, R.string.channel_ongoing, NotificationManager.IMPORTANCE_LOW),
                channel(NEARBY, R.string.channel_nearby, NotificationManager.IMPORTANCE_MIN) { setShowBadge(false) },
            ),
        )
    }

    fun cancel(id: Int) = manager.cancel(id)

    private fun immutable(code: Int, intent: Intent) =
        PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun openChat(chat: String) = immutable(chat.hashCode(), MainActivity.chatIntent(context, chat))

    // ---- Messages ----

    private suspend fun arrived(message: Message) {
        val prefs = graph.settings.current
        val chat = graph.database.chats().get(message.chat) ?: return
        if (!prefs.notifications || chat.muted || context.yakyn.visible && graph.messenger.openChat == message.chat) return
        show(message.chat)
    }

    private suspend fun show(chat: String) {
        val unread = graph.database.messages().latestUnread(chat).reversed()
        if (unread.isEmpty()) return manager.cancel(chat, MESSAGE)
        val group = graph.database.groups().get(chat)
        val previews = graph.settings.current.previews
        val people = HashMap<PeerId, Person>()
        suspend fun person(id: PeerId) = people[id] ?: person(id, group == null).also { people[id] = it }
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName(context.getString(R.string.you)).build())
            .setGroupConversation(group != null)
            .setConversationTitle(group?.name)
        for (message in unread) {
            val text = if (previews) context.describe(message) else context.getString(R.string.new_message)
            val line = NotificationCompat.MessagingStyle.Message(text, message.at, person(message.author))
            val picture = message.fileHash?.takeIf { previews && message.kind == MessageKind.Image && graph.blobs.has(it) }
            if (picture != null) line.setData(message.mime ?: "image/jpeg", Share.uri(context, graph.blobs, message))
            style.addMessage(line)
        }
        val last = person(unread.last().author)
        val name = group?.name ?: last.name.toString()
        val shortcut = ShortcutInfoCompat.Builder(context, chat)
            .setShortLabel(name).setLongLived(true)
            .setIntent(MainActivity.chatIntent(context, chat).setAction(Intent.ACTION_VIEW))
            .setPerson(last).setIcon(if (group == null) last.icon else face(group.name, group.avatar, group.accent)?.let(IconCompat::createWithBitmap))
            .setCategories(setOf(Share.CATEGORY)).build()
        runCatching { ShortcutManagerCompat.pushDynamicShortcut(context, shortcut) }
        val reply = NotificationCompat.Action.Builder(
            R.drawable.ph_arrow_bend_up_left, context.getString(R.string.reply), action(NotificationAction.REPLY, chat, mutable = true),
        ).addRemoteInput(RemoteInput.Builder(NotificationAction.TEXT).setLabel(context.getString(R.string.write_message)).build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).setAllowGeneratedReplies(true).build()
        val read = NotificationCompat.Action.Builder(
            R.drawable.ph_checks, context.getString(R.string.mark_read), action(NotificationAction.READ, chat),
        ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()
        val notification = NotificationCompat.Builder(context, MESSAGES)
            .setSmallIcon(R.drawable.ic_mark).setStyle(style).setShortcutId(chat)
            .setContentIntent(openChat(chat)).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setColor(Light.of(graph.settings.current.profile?.accent ?: 0).deep.toArgb())
            .setNumber(unread.size).addAction(reply).addAction(read)
            .build()
        manager.notify(chat, MESSAGE, notification)
    }

    private fun action(what: String, chat: String, mutable: Boolean = false) = PendingIntent.getBroadcast(
        context, (what + chat).hashCode(),
        Intent(context, NotificationAction::class.java).setAction(what).putExtra(NotificationAction.CHAT, chat),
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (mutable && android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else if (mutable) 0 else PendingIntent.FLAG_IMMUTABLE,
    )

    private suspend fun person(id: PeerId, important: Boolean): Person {
        val peer = graph.database.peers().get(id)
        val name = peer?.name ?: "?"
        return Person.Builder().setKey(id).setName(name).setImportant(important)
            .setIcon(face(name, peer?.avatar, peer?.accent ?: 0)?.let(IconCompat::createWithBitmap)).build()
    }

    /** A picture in the shape of the app, for places that only take bitmaps. */
    private fun face(name: String, hash: String?, accent: Int): Bitmap? = runCatching {
        val size = 160
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val light = Light.of(accent)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shape = Shapes.octagon(Size(size.toFloat(), size.toFloat())).asAndroidPath()
        val source = hash?.takeIf(graph.blobs::has)?.let { file ->
            val path = graph.blobs.file(file).path
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = (minOf(bounds.outWidth, bounds.outHeight) / size).coerceAtLeast(1) })
        }
        if (source != null) {
            val scale = size / minOf(source.width, source.height).toFloat()
            paint.shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setScale(scale, scale)
                    postTranslate((size - source.width * scale) / 2, (size - source.height * scale) / 2)
                })
            }
            canvas.drawPath(shape, paint)
        } else {
            paint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), light.core.toArgb(), light.deep.toArgb(), Shader.TileMode.CLAMP)
            canvas.drawPath(shape, paint)
            paint.shader = null
            paint.color = light.on.toArgb()
            paint.textSize = size * 0.36f
            paint.textAlign = Paint.Align.CENTER
            paint.isFakeBoldText = true
            canvas.drawText(initials(name), size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2, paint)
        }
        bitmap
    }.getOrNull()

    // ---- Being reachable ----

    fun near(count: Int): Notification = NotificationCompat.Builder(context, NEARBY)
        .setSmallIcon(R.drawable.ic_mark)
        .setContentTitle(if (count == 0) context.getString(R.string.near_nobody) else context.resources.getQuantityString(R.plurals.near_people, count, count))
        .setContentText(context.getString(R.string.near_explained))
        .setContentIntent(immutable(1, Intent(context, MainActivity::class.java)))
        .setOngoing(true).setSilent(true).setShowWhen(false)
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .build()

    fun updateNear(count: Int) = manager.notify(NEAR, near(count))

    // ---- Calls ----

    private fun callPerson(state: CallState): Person = Person.Builder().setName(state.title).setImportant(true)
        .setIcon(face(state.title, state.picture, state.accent)?.let(IconCompat::createWithBitmap)).build()

    private fun callScreen(action: String? = null) =
        immutable(20 + (action?.length ?: 0), CallActivity.intent(context).setAction(action))

    private fun callAction(what: String) = PendingIntent.getBroadcast(
        context, what.hashCode(), Intent(context, NotificationAction::class.java).setAction(what),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun incomingCall(state: CallState) {
        val text = context.getString(if (state.video) R.string.incoming_video_call else R.string.incoming_call)
        val notification = NotificationCompat.Builder(context, RINGING)
            .setSmallIcon(if (state.video) R.drawable.ph_video_camera_fill else R.drawable.ph_phone_fill)
            .setContentTitle(state.title).setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX)
            .setFullScreenIntent(callScreen(), true).setContentIntent(callScreen())
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(callPerson(state), callAction(NotificationAction.DECLINE), callScreen(CallActivity.ANSWER))
                    .setIsVideo(state.video),
            )
            .setOngoing(true).setAutoCancel(false).build()
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        runCatching { manager.notify(INCOMING, notification) }
        // Somebody who is looking at the app gets the whole screen at once.
        if (context.yakyn.visible) {
            runCatching { context.startActivity(CallActivity.intent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun incomingCallOver() = manager.cancel(INCOMING)

    fun ongoingCall(state: CallState): Notification = NotificationCompat.Builder(context, TALKING)
        .setSmallIcon(if (state.video) R.drawable.ph_video_camera_fill else R.drawable.ph_phone_fill)
        .setContentTitle(state.title)
        .setContentText(context.getString(if (state.connectedAt > 0) R.string.ongoing_call else R.string.calling))
        .setStyle(NotificationCompat.CallStyle.forOngoingCall(callPerson(state), callAction(NotificationAction.HANG_UP)))
        .setContentIntent(callScreen()).setOngoing(true).setSilent(true)
        .apply {
            if (state.connectedAt > 0) {
                setUsesChronometer(true)
                setWhen(System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - state.connectedAt))
            }
        }.build()

    fun callChanged() {
        val state = graph.calls.state.value ?: return
        // Android insists that this kind of notification belongs to a running service.
        runCatching { manager.notify(CALL, ongoingCall(state)) }
    }

    fun missedCall(state: CallState) {
        manager.notify(
            state.chat, MISSED,
            NotificationCompat.Builder(context, MESSAGES).setSmallIcon(R.drawable.ph_phone_x)
                .setContentTitle(state.title)
                .setContentText(context.getString(if (state.video) R.string.missed_video_call else R.string.missed_call))
                .setLargeIcon(face(state.title, state.picture, state.accent))
                .setContentIntent(openChat(state.chat)).setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_MISSED_CALL).build(),
        )
    }

    companion object {
        const val NEAR = 1
        const val CALL = 2
        const val INCOMING = 3
        const val MESSAGE = 4
        const val MISSED = 5
        private const val MESSAGES = "messages"
        private const val RINGING = "ringing"
        private const val TALKING = "talking"
        private const val NEARBY = "nearby"
    }
}

/** The buttons on notifications. */
class NotificationAction : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = context.yakyn.graph
        when (intent.action) {
            DECLINE -> return graph.calls.decline()
            HANG_UP -> return graph.calls.hangUp()
        }
        val chat = intent.getStringExtra(CHAT) ?: return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(TEXT)?.toString()?.trim()
        val pending = goAsync()
        graph.scope.launch {
            try {
                if (intent.action == REPLY && !text.isNullOrEmpty()) graph.messenger.send(chat, text)
                graph.messenger.markRead(chat)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val REPLY = "tm.yakyn.REPLY"
        const val READ = "tm.yakyn.READ"
        const val DECLINE = "tm.yakyn.DECLINE"
        const val HANG_UP = "tm.yakyn.HANG_UP"
        const val CHAT = "chat"
        const val TEXT = "text"
    }
}
