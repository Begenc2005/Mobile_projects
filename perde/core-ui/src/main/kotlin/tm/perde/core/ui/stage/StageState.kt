package tm.perde.core.ui.stage

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.Random
import kotlin.math.exp
import kotlin.math.min
import tm.perde.core.midi.PianoRange
import tm.perde.core.ui.keyboard.KeyMotion

/** Where a sounding note comes from; decides its color. */
object NoteColor {
    const val PITCH = 0
    const val RIGHT = 1
    const val LEFT = 2
}

/**
 * Everything that moves on the stage: key springs, light beams, rising ribbons and particles.
 *
 * All storage is allocated once. Drawing reads [frame], so nothing here causes a recomposition.
 */
@Stable
class StageState {
    val keys = KeyMotion()

    var frame by mutableIntStateOf(0)
        private set

    /** Seconds since the stage was created, advanced by [step]. */
    var time = 0f
        private set

    /** Smoothed loudness, 0..1. */
    var energy = 0f
        private set

    /** 1 = every effect, lower values thin them out. Set by the frame-rate watchdog. */
    var quality = 1f

    /** No drifting particles or ribbons; the keys and a steady glow still show what plays. */
    var calm = false

    /** Ribbons rise from the keys in free play and are off while notes fall in a song. */
    var ribbonsRise = true
    var pedalDown = false

    /** Called when something starts to move while the frame loop is idle. */
    var wake: () -> Unit = {}

    // Per key.
    val glow = FloatArray(PianoRange.KEY_COUNT)
    val color = IntArray(PianoRange.KEY_COUNT)
    private val strength = FloatArray(PianoRange.KEY_COUNT)
    private val holders = IntArray(PianoRange.KEY_COUNT)

    /** Keys to play next, as NoteColor.RIGHT or LEFT; 0 for none. Filled by the learning mode. */
    val hint = IntArray(PianoRange.KEY_COUNT)

    // Ribbons: born when a key goes down, released when it comes up.
    val ribbonKey = IntArray(RIBBONS) { -1 }
    val ribbonStart = FloatArray(RIBBONS)
    val ribbonEnd = FloatArray(RIBBONS)
    val ribbonStrength = FloatArray(RIBBONS)
    val ribbonFade = FloatArray(RIBBONS)
    private var nextRibbon = 0
    private val openRibbon = IntArray(PianoRange.KEY_COUNT) { -1 }

    // Particles. Positions are in white-key units across and stage heights up from the keys.
    val particleKey = IntArray(PARTICLES) { -1 }
    val particleX = FloatArray(PARTICLES)
    val particleY = FloatArray(PARTICLES)
    val particleLife = FloatArray(PARTICLES)
    val particleSize = FloatArray(PARTICLES)
    private val particleVx = FloatArray(PARTICLES)
    private val particleVy = FloatArray(PARTICLES)
    private val particleAge = FloatArray(PARTICLES)
    private var nextParticle = 0
    private val random = Random(7)

    fun noteOn(note: Int, velocity: Float, noteColor: Int = NoteColor.PITCH) {
        val key = note - PianoRange.FIRST
        if (key !in glow.indices) return
        holders[key]++
        color[key] = noteColor
        strength[key] = velocity
        glow[key] = 1f
        keys.press(note)
        if (!calm) {
            if (ribbonsRise) openRibbon(key, velocity)
            burst(key, (4 + 14 * velocity) * quality, velocity)
        }
        wake()
    }

    fun noteOff(note: Int) {
        val key = note - PianoRange.FIRST
        if (key !in glow.indices || holders[key] == 0) return
        if (--holders[key] > 0) return
        keys.release(note)
        closeRibbon(key)
        wake()
    }

    fun releaseAll() {
        for (key in holders.indices) {
            if (holders[key] == 0) continue
            holders[key] = 1
            noteOff(key + PianoRange.FIRST)
        }
    }

    fun isDown(note: Int): Boolean = holders[note - PianoRange.FIRST] > 0

    /** Sparks for a note that was hit exactly on time. */
    fun celebrate(note: Int) {
        if (!calm) burst(note - PianoRange.FIRST, 22 * quality, 1f)
        wake()
    }

    private fun openRibbon(key: Int, velocity: Float) {
        closeRibbon(key)
        val i = nextRibbon
        nextRibbon = (nextRibbon + 1) % RIBBONS
        val old = ribbonKey[i]
        if (old >= 0 && openRibbon[old] == i) openRibbon[old] = -1
        ribbonKey[i] = key
        ribbonStart[i] = time
        ribbonEnd[i] = OPEN
        ribbonStrength[i] = velocity
        ribbonFade[i] = 1f
        openRibbon[key] = i
    }

    private fun closeRibbon(key: Int) {
        val i = openRibbon[key]
        if (i >= 0) ribbonEnd[i] = time
        openRibbon[key] = -1
    }

    private fun burst(key: Int, count: Float, velocity: Float) {
        repeat(count.toInt()) { spawn(key, velocity) }
    }

    private fun spawn(key: Int, velocity: Float) {
        val i = nextParticle
        nextParticle = (nextParticle + 1) % PARTICLES
        particleKey[i] = key
        particleX[i] = (random.nextFloat() - 0.5f) * 0.6f
        particleY[i] = 0f
        particleVx[i] = (random.nextFloat() - 0.5f) * 1.6f
        particleVy[i] = 0.12f + random.nextFloat() * (0.18f + 0.5f * velocity)
        particleAge[i] = 0.55f + random.nextFloat() * 0.9f
        particleLife[i] = 1f
        particleSize[i] = 0.35f + random.nextFloat() * random.nextFloat() * 1.1f
    }

    /** Advances everything and returns whether anything still moves. */
    fun step(seconds: Float, loudness: Float): Boolean {
        val dt = min(seconds, 0.05f)
        time += dt
        val target = min(1f, loudness * 5f)
        energy += (target - energy) * min(1f, dt * if (target > energy) 12f else 2.2f)
        var alive = keys.step(dt) || energy > 0.004f

        // With the pedal down light lingers just as the sound does.
        val afterglow = exp(-dt / if (pedalDown) 1.6f else 0.28f)
        for (key in glow.indices) {
            if (glow[key] == 0f) continue
            alive = true
            if (holders[key] > 0) {
                glow[key] = 0.72f + (glow[key] - 0.72f) * exp(-dt / 0.35f)
                if (!calm && random.nextFloat() < dt * 9f * quality * strength[key]) {
                    spawn(key, strength[key] * 0.5f)
                }
            } else {
                glow[key] *= afterglow
                if (glow[key] < 0.01f) glow[key] = 0f
            }
        }
        val fade = dt / if (pedalDown) 7f else 2.6f
        for (i in ribbonKey.indices) {
            if (ribbonKey[i] < 0) continue
            alive = true
            if (ribbonEnd[i] != OPEN) {
                ribbonFade[i] -= fade
                val gone = (time - ribbonEnd[i]) * RISE_SPEED > 1.1f
                if (ribbonFade[i] <= 0f || gone) ribbonKey[i] = -1
            }
        }
        for (i in particleKey.indices) {
            if (particleKey[i] < 0) continue
            alive = true
            particleLife[i] -= dt / particleAge[i]
            if (particleLife[i] <= 0f) {
                particleKey[i] = -1
                continue
            }
            particleVx[i] *= 1f - 1.4f * dt
            particleVy[i] *= 1f - 0.9f * dt
            particleX[i] += particleVx[i] * dt
            particleY[i] += particleVy[i] * dt
        }
        frame++
        return alive
    }

    fun strengthOf(key: Int): Float = strength[key]

    companion object {
        const val RIBBONS = 160
        const val PARTICLES = 700
        const val OPEN = Float.MAX_VALUE

        /** Stage heights per second. */
        const val RISE_SPEED = 0.34f
    }
}
