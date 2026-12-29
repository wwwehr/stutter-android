package org.tomasino.stutter.scheduler

/** The time and the moments at which something new can appear on screen. */
interface FrameClock {
    /** Monotonic. Has the same origin as the times from [awaitFrame]. */
    fun nowNanos(): Long

    /** Time between two frames. May change while playing. */
    val refreshPeriodNanos: Long

    /** Waits for the next frame and returns its time. What is shown on return appears in that frame. */
    suspend fun awaitFrame(): Long
}
