package org.tomasino.stutter.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun eachModeKeepsItsOwnSpeed() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(folder.root, "settings.preferences_pb")
        }
        val repository = SettingsRepository(store, backgroundScope)
        suspend fun playback() = repository.storedOptions.first().playback

        assertEquals(PlaybackOptions.DEFAULT, playback())
        repository.setPlaybackOptions(playback().copy(wpm = 500, sentenceDelay = 3f))

        repository.setReadingMode(ReadingMode.Blaze)
        assertEquals(PlaybackOptions.DEFAULT_BLAZE_WPM, playback().wpm)
        repository.setPlaybackOptions(playback().copy(wpm = 650))

        repository.setReadingMode(ReadingMode.Classic)
        assertEquals(500, playback().wpm)
        assertEquals(3f, playback().sentenceDelay)
        repository.setReadingMode(ReadingMode.Blaze)
        assertEquals(650, playback().wpm)
        repository.setReadingMode(ReadingMode.Learning)
        assertEquals(200, playback().wpm)
    }
}
