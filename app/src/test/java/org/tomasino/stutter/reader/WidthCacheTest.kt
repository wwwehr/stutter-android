package org.tomasino.stutter.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tomasino.stutter.reader.WidthCache.Role

class WidthCacheTest {
    @Test
    fun neverHoldsMoreThan512Entries() {
        val cache = WidthCache()
        repeat(5_000) {
            cache[Role.Side, "word$it"] = it.toFloat()
            cache[Role.Center, "$it"] = it.toFloat()
        }
        assertEquals(512, cache.size)
    }

    @Test
    fun dropsTheEntryUnusedForLongest() {
        val cache = WidthCache(sideEntries = 2)
        cache[Role.Side, "a"] = 1f
        cache[Role.Side, "b"] = 2f
        cache[Role.Side, "a"]
        cache[Role.Side, "c"] = 3f

        assertEquals(1f, cache[Role.Side, "a"])
        assertNull(cache[Role.Side, "b"])
        assertEquals(3f, cache[Role.Side, "c"])
    }

    @Test
    fun keepsRolesApart() {
        val cache = WidthCache()
        cache[Role.Side, "i"] = 1f
        assertNull(cache[Role.Center, "i"])
        cache[Role.Center, "i"] = 2f
        assertEquals(1f, cache[Role.Side, "i"])
    }

    @Test
    fun clearingForgetsEverything() {
        val cache = WidthCache()
        cache[Role.Side, "a"] = 1f
        cache[Role.Center, "a"] = 1f
        cache.clear()

        assertEquals(0, cache.size)
        assertNull(cache[Role.Side, "a"])
        assertEquals(1, cache.clears)
    }
}
