package tm.perde.core.midi

import java.io.ByteArrayOutputStream
import java.io.IOException

class MidiFormatException(message: String) : IOException(message)

/** Standard MIDI Files: reads formats 0 and 1, writes format 1 with one track per hand. */
object MidiFile {
    private const val DRUM_CHANNEL = 9
    private const val DEFAULT_TEMPO = 500_000 // microseconds per quarter note
    private const val WRITE_DIVISION = 480
    private const val MAX_NOTES = 200_000
    private const val LAST_PIANO = 7

    private class Reader(val data: ByteArray, var at: Int = 0, val end: Int = data.size) {
        fun u8(): Int {
            if (at >= end) throw MidiFormatException("file ends too early")
            return data[at++].toInt() and 0xFF
        }

        fun u16(): Int = (u8() shl 8) or u8()
        fun u32(): Long = (u16().toLong() shl 16) or u16().toLong()
        fun variable(): Int {
            var value = 0
            repeat(4) {
                val b = u8()
                value = (value shl 7) or (b and 0x7F)
                if (b < 0x80) return value
            }
            throw MidiFormatException("bad variable-length number")
        }

        fun skip(n: Int) {
            if (n < 0 || at + n > end) throw MidiFormatException("chunk is longer than the file")
            at += n
        }

        fun tag(): String = String(CharArray(4) { u8().toChar() })
    }

    private class RawNote(val track: Int, val note: Int, val start: Long, val velocity: Int) {
        var end = -1L
    }

    fun read(data: ByteArray, title: String): Song {
        val file = Reader(data)
        if (data.size < 14 || file.tag() != "MThd") throw MidiFormatException("not a MIDI file")
        val headerLength = file.u32().toInt()
        file.u16() // format: tracks are merged either way
        val trackCount = file.u16()
        val division = file.u16()
        file.skip(headerLength - 6)
        if (division == 0) throw MidiFormatException("no time division")

        val notes = mutableListOf<RawNote>()
        val pedals = mutableListOf<Pair<Long, Boolean>>()
        val tempos = sortedMapOf(0L to DEFAULT_TEMPO)
        val signatures = sortedMapOf(0L to (4 to 4))
        val programs = HashMap<Int, Int>()
        val names = HashMap<Int, String>()
        var lastTick = 0L

        var track = 0
        while (track < trackCount && file.at + 8 <= file.end) {
            val tag = file.tag()
            val length = file.u32().toInt()
            val start = file.at
            // Plenty of real files have a last track that is cut a few bytes short.
            val available = if (length < 0) file.end - start else minOf(length, file.end - start)
            if (tag == "MTrk") {
                val reader = Reader(data, start, start + available)
                val tick = readTrack(reader, track, notes, pedals, tempos, signatures, programs, names)
                lastTick = maxOf(lastTick, tick)
                track++
            }
            file.at = start + available
        }

        val clock = TickClock(division, tempos)
        for (n in notes) if (n.end < 0) n.end = lastTick
        var playable = notes.filter { it.note in PianoRange.FIRST..PianoRange.LAST }
        val parts = playable.groupBy { it.track }
        val hands: List<Hand>
        // Two parts, or only pianos, are left as they are; anything bigger has to fit two hands.
        if (parts.size > 2 && parts.keys.any { (programs[it] ?: 0) > LAST_PIANO }) {
            val quarter = if (division and 0x8000 != 0) 1000L else division.toLong()
            val arranged = BandArranger(quarter).arrange(
                parts.map { (part, all) ->
                    BandArranger.Part(
                        names[part / 16].orEmpty(),
                        programs[part] ?: 0,
                        all.map { BandArranger.Note(it.note, it.start, it.end, it.velocity) },
                    )
                },
            )
            playable = arranged.map { p ->
                RawNote(0, p.note.note, p.note.start, p.note.velocity).also { it.end = p.note.end }
            }
            hands = arranged.map { it.hand }
        } else {
            hands = assignHands(playable)
        }
        val first = playable.minOfOrNull { it.start } ?: 0
        val offset = clock.micros(first)
        return Song(
            title = title,
            notes = playable.mapIndexed { i, n ->
                val from = clock.micros(n.start) - offset
                SongNote(
                    note = n.note,
                    start = from,
                    duration = maxOf(30_000L, clock.micros(n.end) - offset - from),
                    velocity = n.velocity / 127f,
                    hand = hands[i],
                )
            }.sortedWith(Song.noteOrder),
            pedal = pedals.sortedBy { it.first }
                .map { (tick, down) -> PedalChange(maxOf(0L, clock.micros(tick) - offset), down) },
            barLines = barTicks(division, signatures, lastTick)
                .map { clock.micros(it) - offset }.filter { it >= 0 },
        )
    }

    private fun readTrack(
        r: Reader,
        track: Int,
        notes: MutableList<RawNote>,
        pedals: MutableList<Pair<Long, Boolean>>,
        tempos: MutableMap<Long, Int>,
        signatures: MutableMap<Long, Pair<Int, Int>>,
        programs: MutableMap<Int, Int>,
        names: MutableMap<Int, String>,
    ): Long {
        var tick = 0L
        var status = 0
        val open = HashMap<Int, ArrayDeque<RawNote>>()
        while (r.at < r.end) {
            tick += r.variable()
            var b = r.u8()
            if (b >= 0x80) {
                if (b < 0xF0) status = b
            } else {
                if (status == 0) throw MidiFormatException("data without a status byte")
                r.at--
                b = status
            }
            val channel = b and 0x0F
            when (b and 0xF0) {
                0x80, 0x90 -> {
                    val note = r.u8() and 0x7F
                    val velocity = r.u8() and 0x7F
                    val key = channel * 128 + note
                    if (b and 0xF0 == 0x90 && velocity > 0) {
                        if (channel != DRUM_CHANNEL && notes.size < MAX_NOTES) {
                            val started = RawNote(track * 16 + channel, note, tick, velocity)
                            notes += started
                            open.getOrPut(key) { ArrayDeque() }.addLast(started)
                        }
                    } else {
                        open[key]?.removeFirstOrNull()?.end = tick
                    }
                }
                0xA0, 0xE0 -> r.skip(2)
                0xB0 -> {
                    val controller = r.u8()
                    val value = r.u8()
                    if (controller == 64 && channel != DRUM_CHANNEL) pedals += tick to (value >= 64)
                }
                0xC0 -> programs.putIfAbsent(track * 16 + channel, r.u8() and 0x7F)
                0xD0 -> r.skip(1)
                else -> when (b) {
                    0xFF -> {
                        val type = r.u8()
                        val length = r.variable()
                        val next = r.at + length
                        if (type == 0x51 && length == 3) {
                            val tempo = (r.u8() shl 16) or r.u16()
                            if (tempo > 0) tempos[tick] = tempo
                        } else if (type == 0x58 && length >= 2) {
                            val beats = r.u8()
                            val unit = r.u8()
                            if (beats in 1..32 && unit in 0..5) signatures[tick] = beats to (1 shl unit)
                        } else if (type == 0x03 && length in 1..80 && next <= r.end) {
                            names[track] = String(r.data, r.at, length)
                        } else if (type == 0x2F) {
                            return tick
                        }
                        r.at = minOf(next, r.end)
                    }
                    0xF0, 0xF7 -> r.skip(r.variable())
                    else -> throw MidiFormatException("unexpected byte $b")
                }
            }
        }
        return tick
    }

    /** Two or more tracks: the ones that lie lower are the left hand. One track: split by pitch. */
    private fun assignHands(notes: List<RawNote>): List<Hand> {
        val average = notes.groupBy { it.track }
            .mapValues { (_, all) -> all.sumOf { it.note } / all.size.toDouble() }
        if (average.size >= 2) {
            val sorted = average.values.sorted()
            // Cut at the widest gap, so that a melody plus three accompaniments still splits well.
            val gap = (1 until sorted.size).maxBy { sorted[it] - sorted[it - 1] }
            val limit = (sorted[gap] + sorted[gap - 1]) / 2
            if (sorted[gap] - sorted[gap - 1] >= 4) {
                return notes.map { if (average.getValue(it.track) < limit) Hand.Left else Hand.Right }
            }
        }
        return splitByPitch(notes)
    }

    private fun splitByPitch(notes: List<RawNote>): List<Hand> {
        val order = notes.indices.sortedWith(compareBy({ notes[it].start }, { notes[it].note }))
        val result = Array(notes.size) { Hand.Right }
        var split = 60.0
        var i = 0
        while (i < order.size) {
            var j = i
            while (j < order.size && notes[order[j]].start == notes[order[i]].start) j++
            val chord = order.subList(i, j).map { notes[it].note }
            // Follow the music slowly; a wide chord shows where the gap between the hands is.
            val gap = (1 until chord.size).maxByOrNull { chord[it] - chord[it - 1] }
            if (gap != null && chord[gap] - chord[gap - 1] > 7) {
                split += 0.35 * ((chord[gap] + chord[gap - 1]) / 2.0 - split)
            }
            split = split.coerceIn(52.0, 67.0)
            for (k in i until j) if (notes[order[k]].note < split) result[order[k]] = Hand.Left
            i = j
        }
        return result.asList()
    }

    private fun barTicks(
        division: Int,
        signatures: Map<Long, Pair<Int, Int>>,
        lastTick: Long,
    ): List<Long> {
        if (division and 0x8000 != 0) return emptyList()
        val changes = signatures.entries.sortedBy { it.key }
        val bars = mutableListOf<Long>()
        changes.forEachIndexed { i, (from, signature) ->
            val until = changes.getOrNull(i + 1)?.key ?: (lastTick + 1)
            val length = maxOf(1L, division * 4L * signature.first / signature.second)
            var tick = from
            while (tick < until && bars.size < 20_000) {
                bars += tick
                tick += length
            }
        }
        return bars
    }

    private class TickClock(private val division: Int, tempos: Map<Long, Int>) {
        private val ticks = tempos.keys.sorted().toLongArray()
        private val tempo = IntArray(ticks.size) { tempos.getValue(ticks[it]) }
        private val at = LongArray(ticks.size)

        init {
            for (i in 1 until ticks.size) {
                at[i] = at[i - 1] + (ticks[i] - ticks[i - 1]) * tempo[i - 1] / division
            }
        }

        fun micros(tick: Long): Long {
            if (division and 0x8000 != 0) {
                // SMPTE time: frames per second and ticks per frame.
                val fps = 256 - (division shr 8)
                val perFrame = maxOf(1, division and 0xFF)
                return tick * 1_000_000 / (fps * perFrame)
            }
            var i = ticks.binarySearch(tick)
            if (i < 0) i = -i - 2
            return at[i] + (tick - ticks[i]) * tempo[i] / division
        }
    }

    fun write(song: Song): ByteArray {
        val out = ByteArrayOutputStream()
        fun ticks(micros: Long) = (micros * WRITE_DIVISION + DEFAULT_TEMPO / 2) / DEFAULT_TEMPO

        class Event(val tick: Long, val order: Int, val bytes: ByteArray)

        fun track(events: List<Event>): ByteArray {
            val body = ByteArrayOutputStream()
            var last = 0L
            for (e in events.sortedWith(compareBy({ it.tick }, { it.order }))) {
                body.writeVariable((e.tick - last).toInt())
                body.write(e.bytes)
                last = e.tick
            }
            body.write(byteArrayOf(0, 0xFF.toByte(), 0x2F, 0))
            return body.toByteArray()
        }

        fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

        val name = song.title.toByteArray()
        val nameLength = ByteArrayOutputStream().apply { writeVariable(name.size) }.toByteArray()
        val header = listOf(
            Event(0, 0, bytes(0xFF, 0x03) + nameLength + name),
            Event(0, 1, bytes(0xFF, 0x51, 3, 0x07, 0xA1, 0x20)),
        )
        val hands = Hand.entries.reversed().mapIndexed { channel, hand ->
            song.notes.filter { it.hand == hand }.flatMap {
                val velocity = (it.velocity * 127).toInt().coerceIn(1, 127)
                listOf(
                    Event(ticks(it.start), 2, bytes(0x90 or channel, it.note, velocity)),
                    // Ends sort before starts, so repeated notes do not cut each other off.
                    Event(ticks(it.end), 1, bytes(0x80 or channel, it.note, 0)),
                )
            } + song.pedal.map {
                Event(ticks(it.time), 0, bytes(0xB0 or channel, 64, if (it.down) 127 else 0))
            }
        }
        val tracks = (listOf(header) + hands).map(::track)
        out.write("MThd".toByteArray())
        out.write(bytes(0, 0, 0, 6, 0, 1, 0, tracks.size, WRITE_DIVISION shr 8, WRITE_DIVISION and 0xFF))
        for (t in tracks) {
            out.write("MTrk".toByteArray())
            out.write(bytes(t.size shr 24, t.size shr 16, t.size shr 8, t.size))
            out.write(t)
        }
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.writeVariable(value: Int) {
        for (shift in intArrayOf(21, 14, 7)) {
            if (value shr shift != 0) write(((value shr shift) and 0x7F) or 0x80)
        }
        write(value and 0x7F)
    }
}
