package tm.perde.core.ui.stage

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Random
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.Tonality
import tm.perde.core.ui.keyboard.KeyMotion
import tm.perde.core.ui.keyboard.KeyboardGeometry
import tm.perde.core.ui.theme.SparkStyle

/** Where a sounding note comes from; decides its color. */
object NoteColor {
    const val PITCH = 0
    const val RIGHT = 1
    const val LEFT = 2
}

/** How the sparks of a theme fly. Speeds are in stage heights per second. */
internal enum class SparkMotion(
    val up: Float,
    val spread: Float,
    val gravity: Float,
    val drag: Float,
    val sway: Float,
    val seconds: Float,
    val amount: Float,
) {
    Glitter(0.62f, 2.0f, 0.85f, 0.4f, 0f, 1.15f, 1.1f),
    Snow(0.26f, 1.3f, 0.02f, 0.8f, 0.5f, 1.9f, 0.9f),
    Star(0.50f, 1.9f, 0.05f, 1.1f, 0f, 1.4f, 0.9f),
    Bubble(0.22f, 0.9f, -0.14f, 0.5f, 0.8f, 2.4f, 0.7f),
    Petal(0.66f, 2.4f, 0.32f, 1.3f, 1.1f, 2.6f, 0.7f),
    Flame(0.40f, 1.0f, -0.30f, 0.7f, 0.9f, 1.0f, 1.3f),
    Neon(0.95f, 0.5f, 0.0f, 1.1f, 0f, 0.8f, 1.0f),
    Dust(0.34f, 1.5f, 0.10f, 0.9f, 0.3f, 1.7f, 0.9f),
    Ink(0.60f, 1.9f, 1.25f, 0.2f, 0f, 0.95f, 0.7f),
    Firefly(0.24f, 1.5f, -0.03f, 0.7f, 1.3f, 2.3f, 0.7f),
    Drop(0.72f, 1.7f, 1.70f, 0.1f, 0f, 0.85f, 1.0f),
    Sand(0.52f, 1.6f, 0.75f, 0.7f, 0.7f, 1.3f, 1.4f),
}

/** Moves the smoke above the keys; returns whether there is any. The painter knows where it is. */
internal fun interface Stirring {
    fun step(stage: StageState, seconds: Float): Boolean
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

    /** The shape and flight of the sparks, chosen by the theme. */
    var spark = SparkStyle.Glitter

    /** How well the player is doing in a song, 0..1: the front of the stage glows with it. */
    var heat = 0f

    /** Ribbons rise from the keys in free play and are off while notes fall in a song. */
    var ribbonsRise = true
    var pedalDown = false

    internal var stirring: Stirring? = null

    /** Where the smoke is computed. */
    var worker: Executor = WORKER

    /** Called when something starts to move while the frame loop is idle. */
    var wake: () -> Unit = {}

    // Per key.
    val glow = FloatArray(PianoRange.KEY_COUNT)
    val color = IntArray(PianoRange.KEY_COUNT)
    private val strength = FloatArray(PianoRange.KEY_COUNT)
    private val holders = IntArray(PianoRange.KEY_COUNT)

    /** Keys to play next, as NoteColor.RIGHT or LEFT; 0 for none. Filled by the learning mode. */
    val hint = IntArray(PianoRange.KEY_COUNT)

    /** A scale to mark on the keys. */
    var guide by mutableStateOf<Tonality?>(null)

    // The last strikes, for rings and for the scene behind.
    val hitKey = IntArray(SceneInput.HITS) { -1 }
    val hitTime = FloatArray(SceneInput.HITS)
    val hitStrength = FloatArray(SceneInput.HITS)
    private var nextHit = 0
    private var lastTouch = 0f

    /** Nothing is played: only the scene itself is moving, and half the frames will do. */
    var idle = false
        private set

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
    /** A random phase, for turning and swaying. */
    val particleSpin = FloatArray(PARTICLES)
    val particleVx = FloatArray(PARTICLES)
    val particleVy = FloatArray(PARTICLES)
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
        lastTouch = time
        if (!calm) {
            hitKey[nextHit] = key
            hitTime[nextHit] = time
            hitStrength[nextHit] = 0.35f + 0.65f * velocity
            nextHit = (nextHit + 1) % SceneInput.HITS
            if (ribbonsRise) openRibbon(key, velocity)
            burst(key, (4 + 15 * velocity) * quality, velocity)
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
        repeat((count * motion.amount).toInt()) { spawn(key, velocity) }
    }

    private val motion: SparkMotion get() = SparkMotion.entries[spark.ordinal]

    private fun spawn(key: Int, velocity: Float) {
        val motion = motion
        val i = nextParticle
        nextParticle = (nextParticle + 1) % PARTICLES
        particleKey[i] = key
        particleX[i] = (random.nextFloat() - 0.5f) * 0.6f
        particleY[i] = 0f
        particleVx[i] = (random.nextFloat() - 0.5f) * 2f * motion.spread
        particleVy[i] = motion.up * (0.25f + random.nextFloat() * (0.3f + 0.7f * velocity))
        particleAge[i] = motion.seconds * (0.6f + 0.8f * random.nextFloat())
        particleSpin[i] = random.nextFloat() * 6.28f
        particleLife[i] = 1f
        particleSize[i] = 0.35f + random.nextFloat() * random.nextFloat() * 1.1f
    }

    /** Advances everything and returns whether anything still moves. */
    fun step(seconds: Float, loudness: Float): Boolean {
        val dt = min(seconds, 0.05f)
        time += dt
        val motion = motion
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
        if (heat > 0.15f && !calm && random.nextFloat() < dt * 26f * heat * quality) {
            spawn(random.nextInt(PianoRange.KEY_COUNT), 0.5f * heat)
        }
        for (i in particleKey.indices) {
            if (particleKey[i] < 0) continue
            alive = true
            particleLife[i] -= dt / particleAge[i]
            if (particleLife[i] <= 0f) {
                particleKey[i] = -1
                continue
            }
            particleVx[i] *= 1f - 1.5f * motion.drag * dt
            particleVy[i] = particleVy[i] * (1f - motion.drag * dt) - motion.gravity * dt
            particleX[i] += (particleVx[i] + motion.sway * sin(time * 2.6f + particleSpin[i])) * dt
            particleY[i] += particleVy[i] * dt
        }
        if (stirring?.step(this, dt) == true) alive = true
        frame++
        if (alive) lastTouch = time
        idle = !alive
        // The scene lives on by itself for a while, then rests until the next touch.
        return alive || (!calm && time - lastTouch < AMBIENT_SECONDS)
    }

    /** Tells the scene what it needs to know. */
    fun describe(input: SceneInput, keys: KeyboardGeometry) {
        input.time = if (calm) STILL else time + STILL
        input.energy = energy
        input.detail = 0.36f + 0.30f * quality
        for (i in hitKey.indices) {
            val note = hitKey[i] + PianoRange.FIRST
            val live = hitKey[i] >= 0 && !calm
            input.hits[i * 3] = if (live) (keys.left(note) + keys.widthOf(note) / 2) / keys.width else 0f
            input.hits[i * 3 + 1] = if (live) time - hitTime[i] else 60f
            input.hits[i * 3 + 2] = if (live) hitStrength[i] else 0f
        }
    }

    fun isHeld(key: Int): Boolean = holders[key] > 0

    fun strengthOf(key: Int): Float = strength[key]

    companion object {
        const val RIBBONS = 160
        const val PARTICLES = 700
        const val OPEN = Float.MAX_VALUE

        internal val WORKER: Executor = Executors.newSingleThreadExecutor { work ->
            Thread(work, "stage-smoke").apply { isDaemon = true }
        }

        private const val AMBIENT_SECONDS = 150f

        /** Where every scene starts: a moment at which all of them look their best. */
        private const val STILL = 20f

        /** Stage heights per second. */
        const val RISE_SPEED = 0.34f
    }
}
