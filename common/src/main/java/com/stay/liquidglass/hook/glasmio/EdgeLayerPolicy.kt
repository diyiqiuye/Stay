package com.stay.liquidglass.hook.glasmio

internal fun statusStripOverlap(statusBottom: Int, contentTop: Int): Int =
    (statusBottom - contentTop).coerceIn(0, statusBottom.coerceAtLeast(0))

internal inline fun edgeInsertionIndex(
    hostIndex: Int, current: Int, isControl: (Int) -> Boolean, isOtherEdge: (Int) -> Boolean,
): Int {
    var afterPage = 0
    for (index in 0 until hostIndex) {
        if (index == current) continue
        if (isOtherEdge(index)) {
            if (index < current) afterPage = index + 1
            continue
        }
        if (isControl(index)) break
        afterPage = if (current in 0 until index) index else index + 1
    }
    return afterPage
}
