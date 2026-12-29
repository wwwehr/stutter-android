package org.tomasino.stutter.scheduler

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Display
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Must be used from the main thread. Follows the refresh rate until [close]. */
class AndroidFrameClock(context: Context) : FrameClock, DisplayManager.DisplayListener {
    private val displays = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val choreographer = Choreographer.getInstance()

    override var refreshPeriodNanos = readRefreshPeriod()
        private set

    init {
        displays.registerDisplayListener(this, Handler(Looper.getMainLooper()))
    }

    fun close() = displays.unregisterDisplayListener(this)

    /** The clock that frame times use. */
    override fun nowNanos(): Long = System.nanoTime()

    override suspend fun awaitFrame(): Long = suspendCancellableCoroutine { continuation ->
        val callback = Choreographer.FrameCallback { frameTime -> continuation.resume(frameTime) }
        choreographer.postFrameCallback(callback)
        continuation.invokeOnCancellation { choreographer.removeFrameCallback(callback) }
    }

    override fun onDisplayChanged(displayId: Int) {
        if (displayId == Display.DEFAULT_DISPLAY) refreshPeriodNanos = readRefreshPeriod()
    }

    override fun onDisplayAdded(displayId: Int) = Unit

    override fun onDisplayRemoved(displayId: Int) = Unit

    private fun readRefreshPeriod(): Long {
        val hz = displays.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.takeIf { it > 0f } ?: DEFAULT_HZ
        return (1_000_000_000.0 / hz).toLong()
    }

    private companion object {
        const val DEFAULT_HZ = 60f
    }
}
