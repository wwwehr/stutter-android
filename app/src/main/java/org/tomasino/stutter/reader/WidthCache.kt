package org.tomasino.stutter.reader

/**
 * Measured widths of the texts used most recently. Must be cleared when the size, font or letter
 * spacing changes. Color is not part of the key, because it does not change a width.
 */
internal class WidthCache(sideEntries: Int = SIDE_ENTRIES, centerEntries: Int = CENTER_ENTRIES) {
    /** The left, right and flanker paints measure alike, so they share one. */
    enum class Role { Side, Center }

    private class Widths(private val maxEntries: Int) : LinkedHashMap<String, Float>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Float>?) = size > maxEntries
    }

    private val side = Widths(sideEntries)
    private val center = Widths(centerEntries)

    val size: Int get() = side.size + center.size

    /** How often the cache was emptied. */
    var clears = 0
        private set

    operator fun get(role: Role, text: String): Float? = widths(role)[text]

    operator fun set(role: Role, text: String, width: Float) {
        widths(role)[text] = width
    }

    fun clear() {
        side.clear()
        center.clear()
        clears++
    }

    private fun widths(role: Role) = if (role == Role.Center) center else side

    companion object {
        /** The center is a single character, so few entries cover it. */
        const val CENTER_ENTRIES = 64
        const val SIDE_ENTRIES = 512 - CENTER_ENTRIES
    }
}
