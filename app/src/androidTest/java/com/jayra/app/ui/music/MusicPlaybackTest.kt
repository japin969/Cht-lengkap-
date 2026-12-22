package com.jayra.app.ui.music

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.jayra.app.MainActivity
import com.jayra.app.R
import com.jayra.app.service.MusicPlaybackService
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileWriter
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MusicPlaybackTest {

    private lateinit var device: UiDevice
    private lateinit var context: Context
    private var scenario: ActivityScenario<MainActivity>? = null

    companion object {
        private const val PLAYBACK_TAG = "MusicPlayback"
        private const val TEST_TIMEOUT_MS = 60_000L
        private const val PLAYBACK_WAIT_MS = 30_000L
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>()
        device = UiDevice.getInstance(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation())
        
        // Launch the app
        scenario = ActivityScenario.launch(MainActivity::class.java)
        
        // Wait for app to settle
        Thread.sleep(3000)
        
        Log.d(PLAYBACK_TAG, "Test setup complete")
    }

    @After
    fun tearDown() {
        scenario?.close()
        Log.d(PLAYBACK_TAG, "Test teardown complete")
    }

    @Test
    fun testMusicPlayback() {
        Log.d(PLAYBACK_TAG, "Starting music playback test")
        
        // Navigate to music tab
        navigateToMusicTab()
        
        // Wait for music home screen to load
        Thread.sleep(2000)
        
        // Select first available song
        selectFirstSong()
        
        // Wait for player screen to open
        Thread.sleep(2000)
        
        // Press play if not already playing
        pressPlayButton()
        
        // Wait for playback to reach READY state
        waitForPlaybackReady()
        
        // Verify isPlaying is true
        verifyPlaybackStarted()
        
        // Collect logcat with MusicPlayback tag
        collectLogcat()
        
        Log.d(PLAYBACK_TAG, "Music playback test completed successfully")
    }

    private fun navigateToMusicTab() {
        // Try to click music tab (usually bottom navigation)
        try {
            val musicTab = device.wait(Until.findObject(By.res(context.packageName, "music_tab")), 5000)
            musicTab?.click()
            Thread.sleep(1000)
        } catch (e: Exception) {
            // Try content description
            try {
                val musicTab = device.wait(Until.findObject(By.desc("Music")), 5000)
                musicTab?.click()
                Thread.sleep(1000)
            } catch (e2: Exception) {
                Log.w(PLAYBACK_TAG, "Could not find music tab, trying alternative navigation")
                // Try bottom navigation index
                val bottomNav = device.findObject(By.clazz("android.widget.BottomNavigationView"))
                bottomNav?.let { nav ->
                    val children = nav.children
                    if (children.size >= 3) {
                        children[2].click() // Usually 3rd tab is music
                        Thread.sleep(1000)
                    }
                }
            }
        }
    }

    private fun selectFirstSong() {
        // Wait for recycler view or lazy column to load
        Thread.sleep(2000)
        
        try {
            // Try to click first song item
            val songItem = device.wait(Until.findObject(By.res(context.packageName, "song_item")), 5000)
            songItem?.click()
            Thread.sleep(1000)
        } catch (e: Exception) {
            // Try clicking first clickable item in list
            try {
                val listItems = device.findObjects(By.clazz("androidx.compose.foundation.lazy.LazyList"))
                if (listItems.isNotEmpty()) {
                    val firstItem = listItems[0].findObject(By.clazz("android.view.ViewGroup"))
                    firstItem?.click()
                    Thread.sleep(1000)
                }
            } catch (e2: Exception) {
                Log.w(PLAYBACK_TAG, "Could not select song via UIAutomator, trying Espresso")
                // Fallback to Espresso
                try {
                    Espresso.onView(ViewMatchers.withId(R.id.music_list))
                        .perform(RecyclerViewActions.actionOnItemAtPosition(0, ViewActions.click()))
                    Thread.sleep(1000)
                } catch (e3: Exception) {
                    Log.e(PLAYBACK_TAG, "Failed to select song: ${e3.message}")
                    throw AssertionError("Could not select any song for playback test")
                }
            }
        }
    }

    private fun pressPlayButton() {
        try {
            // Wait for player screen
            Thread.sleep(1000)
            
            // Find and click play button
            val playButton = device.wait(Until.findObject(By.res(context.packageName, "play_button")), 5000)
            if (playButton != null) {
                val contentDesc = playButton.contentDescription ?: ""
                if (contentDesc.contains("Play", ignoreCase = true) || contentDesc.contains("Pause", ignoreCase = true)) {
                    playButton.click()
                    Log.d(PLAYBACK_TAG, "Clicked play button")
                } else {
                    // Check if it's already playing (pause icon)
                    val pauseButton = device.findObject(By.descContains("Pause"))
                    if (pauseButton != null) {
                        Log.d(PLAYBACK_TAG, "Already playing (pause button found)")
                        return
                    }
                    playButton.click()
                }
            } else {
                // Try alternative: find by class and click center
                val playButtons = device.findObjects(By.clazz("android.widget.ImageButton"))
                for (btn in playButtons) {
                    val desc = btn.contentDescription ?: ""
                    if (desc.contains("Play", ignoreCase = true) || desc.contains("Pause", ignoreCase = true)) {
                        btn.click()
                        Log.d(PLAYBACK_TAG, "Clicked play button via ImageButton")
                        break
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(PLAYBACK_TAG, "Could not press play button via UIAutomator: ${e.message}")
            // Try Espresso
            try {
                Espresso.onView(ViewMatchers.withId(R.id.play_pause_button))
                    .perform(ViewActions.click())
            } catch (e2: Exception) {
                Log.w(PLAYBACK_TAG, "Could not press play button via Espresso: ${e2.message}")
            }
        }
    }

    private fun waitForPlaybackReady() {
        Log.d(PLAYBACK_TAG, "Waiting for playback to reach READY state...")
        val startTime = System.currentTimeMillis()
        
        while (System.currentTimeMillis() - startTime < PLAYBACK_WAIT_MS) {
            // Check if MediaPlaybackService is playing
            val isPlaying = checkPlaybackState()
            if (isPlaying) {
                Log.d(PLAYBACK_TAG, "Playback reached READY and isPlaying=true")
                return
            }
            Thread.sleep(1000)
        }
        
        Log.w(PLAYBACK_TAG, "Timeout waiting for playback READY state")
        // Don't fail immediately - let verification handle it
    }

    private fun checkPlaybackState(): Boolean {
        // Check JayraPlaybackBridge.isPlaying
        try {
            val bridgeClass = Class.forName("com.jayra.app.ui.component.JayraPlaybackBridge")
            val isPlayingField = bridgeClass.getDeclaredField("isPlaying")
            isPlayingField.isAccessible = true
            val isPlaying = isPlayingField.get(null) as Boolean
            if (isPlaying) {
                Log.d(PLAYBACK_TAG, "JayraPlaybackBridge.isPlaying = true")
                return true
            }
        } catch (e: Exception) {
            Log.w(PLAYBACK_TAG, "Could not check JayraPlaybackBridge.isPlaying: ${e.message}")
        }
        
        // Check MediaPlaybackService
        try {
            val serviceClass = Class.forName("com.jayra.app.service.MusicPlaybackService")
            val exoPlayerField = serviceClass.getDeclaredField("exoPlayer")
            exoPlayerField.isAccessible = true
            val exoPlayer = exoPlayerField.get(null)
            if (exoPlayer != null) {
                val player = exoPlayer as androidx.media3.common.Player
                val state = player.playbackState
                val playing = player.isPlaying
                Log.d(PLAYBACK_TAG, "Service ExoPlayer state=$state isPlaying=$playing")
                return playing && state == Player.STATE_READY
            }
        } catch (e: Exception) {
            Log.w(PLAYBACK_TAG, "Could not check service ExoPlayer: ${e.message}")
        }
        
        return false
    }

    private fun verifyPlaybackStarted() {
        val isPlaying = checkPlaybackState()
        if (!isPlaying) {
            // One more check with longer wait
            Thread.sleep(5000)
            val finalCheck = checkPlaybackState()
            if (!finalCheck) {
                throw AssertionError("Playback did not start - isPlaying is false after waiting")
            }
        }
        Log.d(PLAYBACK_TAG, "Verified: playback is playing")
    }

    private fun collectLogcat() {
        Log.d(PLAYBACK_TAG, "Collecting logcat with MusicPlayback tag...")
        
        try {
            val process = Runtime.getRuntime().exec("logcat -d -s MusicPlayback:* MusicViewModel:* MusicPlaybackService:* YtMusicClient:*")
            val output = process.inputStream.readBytes()
            val logcatContent = String(output)
            
            // Save to file
            val outputDir = File(context.cacheDir, "test-results")
            outputDir.mkdirs()
            val logFile = File(outputDir, "music_playback_logcat_${System.currentTimeMillis()}.txt")
            FileWriter(logFile).use { writer ->
                writer.write(logcatContent)
            }
            
            Log.d(PLAYBACK_TAG, "Logcat saved to ${logFile.absolutePath} (${logFile.length()} bytes)")
            
            // Also save to external storage if available for artifact upload
            val externalDir = context.getExternalFilesDir(null)
            if (externalDir != null) {
                val externalLogFile = File(externalDir, "music_playback_logcat_${System.currentTimeMillis()}.txt")
                FileWriter(externalLogFile).use { writer ->
                    writer.write(logcatContent)
                }
                Log.d(PLAYBACK_TAG, "Logcat also saved to ${externalLogFile.absolutePath}")
            }
            
            // Print summary
            val lines = logcatContent.lines()
            val playbackLines = lines.filter { it.contains("MusicPlayback") }
            Log.d(PLAYBACK_TAG, "Logcat summary: ${lines.size} total lines, ${playbackLines.size} MusicPlayback lines")
            
            // Print key events
            playbackLines.take(50).forEach { line ->
                Log.d(PLAYBACK_TAG, "LOGCAT: $line")
            }
            
        } catch (e: Exception) {
            Log.e(PLAYBACK_TAG, "Failed to collect logcat: ${e.message}", e)
        }
    }
}