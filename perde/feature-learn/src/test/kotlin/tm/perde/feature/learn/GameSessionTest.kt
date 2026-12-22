package tm.perde.feature.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tm.perde.core.midi.Hand
import tm.perde.core.midi.Song
import tm.perde.core.midi.SongNote
import tm.perde.feature.learn.game.GameMode
import tm.perde.feature.learn.game.GameSession
import tm.perde.feature.learn.game.HandChoice
import tm.perde.feature.learn.game.Judgement

class GameSessionTest {
    private fun ms(v: Int) = v * 1000L
    private fun note(pitch: Int, at: Int, hand: Hand = Hand.Right) = SongNote(pitch, ms(at), ms(400), 0.7f, hand)

    private val song = Song(
        "t",
        listOf(note(48, 0, Hand.Left), note(60, 0), note(62, 500), note(64, 1000), note(48, 1000, Hand.Left)),
    )

    private fun session(mode: GameMode = GameMode.Play, hands: HandChoice = HandChoice.Right, speed: Float = 1f) =
        GameSession(song, mode, hands, speed)

    @Test
    fun `timing decides the judgement`() {
        fun at(offset: Int) = session().press(62, ms(500 + offset))
        assertEquals(Judgement.Perfect, at(0))
        assertEquals(Judgement.Perfect, at(-60))
        assertEquals(Judgement.Good, at(100))
        assertEquals(Judgement.Early, at(-180))
        assertEquals(Judgement.Late, at(180))
        assertNull(at(300))
        assertNull(at(-300))
    }

    @Test
    fun `windows are the same in real time at every speed`() {
        assertEquals(Judgement.Perfect, session(speed = 0.5f).press(62, ms(500 + 30)))
        assertEquals(Judgement.Good, session(speed = 0.5f).press(62, ms(500 + 50)))
        assertEquals(Judgement.Perfect, session(speed = 1.5f).press(62, ms(500 + 90)))
    }

    @Test
    fun `a perfect run gets every star`() {
        val s = session()
        for ((pitch, at) in listOf(60 to 0, 62 to 500, 64 to 1000)) s.press(pitch, ms(at))
        s.advance(ms(3000))
        val r = s.result()
        assertEquals(listOf(300, 100, 3, 3, 0), listOf(r.score, r.accuracy, r.stars, r.bestCombo, r.missed))
    }

    @Test
    fun `misses break the combo and cost accuracy`() {
        val s = session()
        val missed = mutableListOf<Int>()
        s.press(60, 0)
        s.advance(ms(900)) { missed += it }
        assertEquals(listOf(62), missed)
        assertEquals(0, s.combo)
        assertEquals(2, s.status(2))
        s.press(64, ms(1000))
        assertEquals(67, s.result().accuracy)
        assertEquals(1, s.result().stars)
    }

    @Test
    fun `the other hand is never expected`() {
        val s = session()
        assertNull(s.press(48, 0))
        s.advance(ms(5000))
        assertEquals(3, s.result().missed)
    }

    @Test
    fun `one press plays one note`() {
        val s = session()
        assertEquals(Judgement.Perfect, s.press(60, 0))
        assertNull(s.press(60, ms(10)))
        assertEquals(1, s.result().wrong)
    }

    @Test
    fun `learning waits for every note of a chord`() {
        val s = session(GameMode.Learn, HandChoice.Both)
        assertEquals(0L, s.gate())
        val wanted = mutableSetOf<Int>()
        s.wanted { n, _ -> wanted += n }
        assertEquals(setOf(48, 60), wanted)
        s.press(60, 0)
        assertEquals(0L, s.gate())
        s.press(48, 0)
        assertEquals(ms(500), s.gate())
        assertNull("wrong key", s.press(61, ms(500)))
        assertEquals(ms(500), s.gate())
        s.press(62, ms(500))
        s.press(64, ms(1000))
        s.press(48, ms(1000))
        assertNull(s.gate())
        assertEquals(83, s.result().accuracy)
    }

    @Test
    fun `learning accepts a key slightly before the song gets there`() {
        val s = session(GameMode.Learn)
        s.press(60, 0)
        assertEquals(Judgement.Perfect, s.press(62, ms(300)))
        assertNull(s.press(64, ms(500)))
    }

    @Test
    fun `a song for one hand ignores the choice of the other`() {
        val right = Song("r", listOf(note(60, 0)))
        assertEquals(setOf(Hand.Right), GameSession(right, GameMode.Play, HandChoice.Left).hands)
    }

    @Test
    fun `a loop can be repeated and a jump leaves nothing behind to miss`() {
        val s = session()
        s.press(60, 0)
        s.press(62, ms(500))
        s.rewind(ms(500))
        assertEquals(1, s.status(1))
        assertEquals(Judgement.Perfect, s.press(62, ms(500)))
        val jumped = session()
        jumped.skipTo(ms(1000))
        jumped.advance(ms(1000))
        assertEquals(0, jumped.result().missed)
        assertEquals(Judgement.Perfect, jumped.press(64, ms(1000)))
    }

    @Test
    fun `watching is never scored`() {
        val s = session(GameMode.Watch)
        assertNull(s.press(60, 0))
        s.advance(ms(9000))
        assertNull(s.gate())
        assertEquals(0, s.result().missed)
    }

    @Test
    fun `the multiplier grows with the combo and is capped`() {
        val long = Song("l", (0 until 60).map { note(60 + it % 5, it * 500) })
        val s = GameSession(long, GameMode.Play, HandChoice.Right)
        long.notes.forEach { s.press(it.note, it.start) }
        assertEquals(4, s.multiplier)
        assertTrue(s.score > 60 * 100 * 2)
    }
}
