package tm.perde.feature.learn

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tm.perde.core.midi.Hand
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.Song
import tm.perde.core.midi.SongNote
import tm.perde.core.ui.stage.StageState
import tm.perde.feature.learn.game.GameMode
import tm.perde.feature.learn.game.GameSession
import tm.perde.feature.learn.game.HandChoice
import tm.perde.feature.learn.game.Judgement
import tm.perde.feature.learn.game.SongPlayer

class SongPlayerTest {
    private val audio = FakeAudio()
    private val stage = StageState()
    private var now = 1_000_000_000_000L

    private val song = Song(
        "t",
        (0 until 16).flatMap { i ->
            listOf(
                SongNote(72 + i % 3, i * 500_000L, 450_000, 0.7f, Hand.Right),
                SongNote(48 + i % 3, i * 500_000L + 250_000, 200_000, 0.5f, Hand.Left),
            )
        },
    )

    private fun player(mode: GameMode, hands: HandChoice = HandChoice.Right, speed: Float = 1f) =
        SongPlayer(audio, stage, GameSession(song, mode, hands, speed)).also {
            it.play()
            it.frame(now)
        }

    /** Runs with frames of uneven length, as on a real screen. */
    private fun SongPlayer.run(seconds: Double, each: () -> Unit = {}) {
        val end = now + (seconds * 1e9).toLong()
        var i = 0
        while (now < end) {
            now += if (i++ % 7 == 3) 33_000_000 else 16_600_000
            frame(now)
            each()
        }
    }

    private fun downKeys() = (PianoRange.FIRST..PianoRange.LAST).filter(stage::isDown)

    @Test
    fun `listening plays every note once, at the right time and early by the latency`() {
        audio.outputLatencyNanos = 80_000_000
        val start = now
        val player = player(GameMode.Watch)
        player.run(13.0)
        assertTrue(player.finished)
        val ons = audio.scheduled.filter { it.on }
        assertEquals(song.notes.map { it.note }, ons.map { it.note })
        for ((n, s) in song.notes.zip(ons)) {
            val expected = start + (n.start + SongPlayer.LEAD_IN) * 1000 - 80_000_000
            assertTrue("off by ${(s.due - expected) / 1e6} ms", abs(s.due - expected) < 1_000_000)
        }
        assertEquals(ons.size, audio.scheduled.count { !it.on })
        assertTrue(downKeys().isEmpty())
    }

    @Test
    fun `at half speed everything takes twice as long`() {
        val start = now
        player(GameMode.Watch, speed = 0.5f).run(12.0)
        val second = audio.scheduled.filter { it.on }[2]
        assertEquals((SongPlayer.LEAD_IN + 500_000) * 2000.0, (second.due - start).toDouble(), 2e6)
    }

    @Test
    fun `the app only plays the hand that is not practised`() {
        player(GameMode.Play).run(12.0)
        assertTrue(audio.scheduled.isNotEmpty())
        assertTrue(audio.scheduled.all { it.note < 60 })
    }

    @Test
    fun `while waiting, time and accompaniment stand still`() {
        val player = player(GameMode.Learn)
        player.run(6.0)
        assertEquals(0L, player.songTime)
        assertTrue(audio.scheduled.isEmpty())
        assertEquals(Judgement.Perfect, player.session.press(72, player.timeAt(now)))
        player.run(1.0)
        assertEquals(500_000L, player.songTime)
        assertEquals(listOf(48), audio.scheduled.filter { it.on }.map { it.note })
    }

    @Test
    fun `pausing silences the song and continuing repeats nothing`() {
        val player = player(GameMode.Watch)
        player.run(4.0)
        player.pause()
        val time = player.songTime
        assertTrue(downKeys().isEmpty())
        assertTrue(audio.stops > 0)
        now += 5_000_000_000
        assertFalse(player.frame(now))
        assertEquals(time, player.songTime)
        audio.scheduled.clear()
        player.play()
        player.frame(now)
        player.run(12.0)
        val rest = song.notes.filter { it.start >= time }
        assertEquals(rest.map { it.note }, audio.scheduled.filter { it.on }.map { it.note })
    }

    @Test
    fun `a loop comes back to its start`() {
        val player = player(GameMode.Watch)
        player.loop = 2_000_000L..4_000_000L
        var highest = 0L
        player.run(20.0) { highest = maxOf(highest, player.songTime) }
        assertTrue(highest in 3_900_000..4_100_000)
        assertFalse(player.finished)
        assertTrue(audio.scheduled.count { it.on && it.note == 72 } >= 3)
    }

    @Test
    fun `a touch is judged by its own time stamp, not by the frame that sees it`() {
        val player = player(GameMode.Play)
        player.run(3.0)
        val time = player.songTime
        assertEquals(time - 20_000, player.timeAt(now - 20_000_000))
        assertEquals(time + 10_000, player.timeAt(now + 10_000_000))
    }

    @Test
    fun `visible notes are found without missing long ones`() {
        val player = player(GameMode.Watch)
        player.run(6.0)
        val first = player.firstVisible()
        assertTrue(song.notes.take(first).all { it.end < player.songTime })
        assertTrue(first > 0)
    }
}
