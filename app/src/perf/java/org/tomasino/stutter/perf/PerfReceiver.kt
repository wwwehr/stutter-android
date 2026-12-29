package org.tomasino.stutter.perf

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.tomasino.stutter.settings.PlaybackOptions
import org.tomasino.stutter.settings.SettingsRepository
import org.tomasino.stutter.settings.settingsDataStore
import java.io.File

/** Lets `scripts/perf-run.sh` set up and read a measurement. */
class PerfReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action?.substringAfterLast('.')) {
            "CONFIGURE" -> configure(context, intent)
            "RESET" -> PlaybackTrace.reset()
            "STALL" -> {
                val start = System.nanoTime()
                Thread.sleep(intent.getIntExtra("ms", 250).toLong())
                PlaybackTrace.stalled(start, System.nanoTime())
            }
            "DUMP" -> File(context.getExternalFilesDir(null), "playback.csv").writeText(PlaybackTrace.toCsv())
        }
    }

    /** `wpm` sets the speed. `uniform` gives every word the same time. */
    private fun configure(context: Context, intent: Intent) {
        val pending = goAsync()
        val scope = MainScope()
        scope.launch {
            val defaults = PlaybackOptions.DEFAULT.copy(wpm = intent.getIntExtra("wpm", 500))
            val options = if (intent.getBooleanExtra("uniform", true)) {
                defaults.copy(
                    slowStartCount = 1,
                    paragraphDelay = 1f,
                    sentenceDelay = 1f,
                    otherPuncDelay = 1f,
                    shortWordDelay = 1f,
                    longWordDelay = 1f,
                    numericDelay = 1f,
                )
            } else {
                defaults
            }
            SettingsRepository(context.applicationContext.settingsDataStore, scope).setPlaybackOptions(options)
            pending.finish()
            scope.cancel()
        }
    }
}
