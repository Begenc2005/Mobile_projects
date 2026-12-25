package tm.perde.core.ui.keyboard

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize

private const val NANOS_PER_MILLI = 1_000_000L

/**
 * Sends raw pointer events to a [TouchTracker].
 *
 * A bare node instead of `pointerInput {}`: it handles the event synchronously in the first pass,
 * with no gesture detection, touch slop or coroutine in between.
 */
internal fun Modifier.keyboardTouch(
    tracker: TouchTracker,
    viewport: KeyboardViewport,
): Modifier = this then KeyboardTouchElement(tracker, viewport)

private data class KeyboardTouchElement(
    val tracker: TouchTracker,
    val viewport: KeyboardViewport,
) : ModifierNodeElement<KeyboardTouchNode>() {
    override fun create() = KeyboardTouchNode(tracker, viewport)

    override fun update(node: KeyboardTouchNode) {
        if (node.tracker !== tracker) node.tracker.releaseAll()
        node.tracker = tracker
        node.viewport = viewport
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "keyboardTouch"
    }
}

private class KeyboardTouchNode(
    var tracker: TouchTracker,
    var viewport: KeyboardViewport,
) : Modifier.Node(), PointerInputModifierNode {

    /** Taken from the event's own bounds, so keys respond even before their first frame. */
    private fun updateGeometry(bounds: IntSize) {
        val current = tracker.geometry
        val firstWhite = viewport.firstWhite
        val visibleWhites = viewport.visibleWhites
        val width = bounds.width.toFloat()
        val height = bounds.height.toFloat()
        if (current != null && current.width == width && current.height == height &&
            current.firstWhite == firstWhite && current.visibleWhites == visibleWhites
        ) {
            return
        }
        tracker.geometry = KeyboardGeometry(width, height, firstWhite, visibleWhites)
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass != PointerEventPass.Initial) return
        updateGeometry(bounds)
        val changes = pointerEvent.changes
        for (i in changes.indices) {
            val change = changes[i]
            val id = change.id.value
            val time = change.uptimeMillis * NANOS_PER_MILLI
            when {
                change.changedToDownIgnoreConsumed() -> {
                    viewport.halt()
                    tracker.down(id, change.position.x, change.position.y, time)
                }
                change.changedToUpIgnoreConsumed() -> tracker.up(id)
                change.pressed -> {
                    // Batched samples matter for a fast glissando: without them keys get skipped.
                    val history = change.historical
                    for (j in history.indices) {
                        val past = history[j]
                        tracker.move(
                            id,
                            past.position.x,
                            past.position.y,
                            past.uptimeMillis * NANOS_PER_MILLI,
                        )
                    }
                    tracker.move(id, change.position.x, change.position.y, time)
                }
            }
            change.consume()
        }
    }

    override fun onCancelPointerInput() = tracker.releaseAll()

    override fun onDetach() = tracker.releaseAll()
}
