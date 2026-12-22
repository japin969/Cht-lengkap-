package com.jayra.app.ui.music

import android.content.Context
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.jayra.app.MainActivity
import com.jayra.app.R
import com.jayra.app.ui.component.JayraPlaybackBridge
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileWriter

@RunWith(AndroidJUnit4::class)
class MusicPlaybackTest {

    private lateinit var device: UiDevice
    private lateinit var context: Context
    private var scenario: ActivityScenario<MainActivity>? = null

    companion object {
        private const val PLAYBACK_TAG = "MusicPlayback"
        private const val TEST_TIMEOUT_MS = 120_000L
        private const val PLAYBACK_WAIT_MS = 45_000L
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>()
        device = UiDevice.getInstance(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation())
        
        // Launch the app
        scenario = ActivityScenario.launch(MainActivity::class.java)
        
        // Wait for app to settle
        Thread.sleep(5000)
        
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
        Thread.sleep(3000)
        
        // Select first available song
        selectFirstSong()
        
        // Wait for player screen to open
        Thread.sleep(3000)
        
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
        Log.d(PLAYBACK_TAG, "Navigating to music tab...")
        // Try multiple strategies to find music tab
        var musicTab: androidx.test.uiautomator.UiObject2? = null
        
        // Strategy 1: By resource ID
        musicTab = device.wait(Until.findObject(By.res(context.packageName, "music_tab")), 5000)
        
        // Strategy 2: By content description
        if (musicTab == null) {
            musicTab = device.wait(Until.findObject(By.desc("Music")), 5000)
        }
        
        // Strategy 3: By text
        if (musicTab == null) {
            musicTab = device.wait(Until.findObject(By.text("Music")), 5000)
        }
        
        // Strategy 4: Bottom navigation - usually 3rd or 4th item
        if (musicTab == null) {
            val bottomNav = device.findObject(By.clazz("android.widget.BottomNavigationView"))
                ?: device.findObject(By.clazz("com.google.android.material.bottomnavigation.BottomNavigationView"))
            bottomNav?.let { nav ->
                val children = nav.children
                if (children.size >= 3) {
                    // Try 3rd item (index 2) or 4th item (index 3)
                    musicTab = children[2]
                    if (children.size > 3) {
                        musicTab = children[3]
                    }
                }
            }
        }
        
        // Strategy 5: Click on any tab that might be music
        if (musicTab == null) {
            val tabs = device.findObjects(By.clazz("android.widget.FrameLayout"))
            for (tab in tabs) {
                val desc = tab.contentDescription ?: ""
                val text = tab.text ?: ""
                if (desc.contains("Music", ignoreCase = true) || text.contains("Music", ignoreCase = true) ||
                    desc.contains("Música", ignoreCase = true) || text.contains("Música", ignoreCase = true)) {
                    musicTab = tab
                    break
                }
            }
        }
        
        if (musicTab != null) {
            musicTab.click()
            Log.d(PLAYBACK_TAG, "Clicked music tab")
            Thread.sleep(2000)
        } else {
            Log.w(PLAYBACK_TAG, "Could not find music tab, assuming already on music screen")
        }
    }

    private fun selectFirstSong() {
        Log.d(PLAYBACK_TAG, "Selecting first song...")
        Thread.sleep(2000)
        
        var songClicked = false
        
        // Strategy 1: Find by resource ID
        var songItem = device.wait(Until.findObject(By.res(context.packageName, "song_item")), 5000)
        if (songItem != null) {
            songItem.click()
            songClicked = true
            Log.d(PLAYBACK_TAG, "Clicked song_item")
        }
        
        // Strategy 2: Find by common Compose list item patterns
        if (!songClicked) {
            val listItems = device.findObjects(By.clazz("androidx.compose.foundation.lazy.LazyList"))
            if (listItems.isNotEmpty()) {
                val firstItem = listItems[0].findObject(By.clazz("android.view.ViewGroup"))
                firstItem?.click()
                songClicked = true
                Log.d(PLAYBACK_TAG, "Clicked first LazyList item")
            }
        }
        
        // Strategy 3: Find clickable items in a RecyclerView or Column
        if (!songClicked) {
            val clickableItems = device.findObjects(By.clickable(true))
            for (item in clickableItems) {
                val desc = item.contentDescription ?: ""
                val text = item.text ?: ""
                // Look for items that look like song entries (have title/artist)
                if (desc.isNotBlank() || text.isNotBlank()) {
                    val bounds = item.visibleBounds
                    if (bounds.width() > 200 && bounds.height() > 80) { // Reasonable song item size
                        item.click()
                        songClicked = true
                        Log.d(PLAYBACK_TAG, "Clicked clickable item: $desc $text")
                        break
                    }
                }
            }
        }
        
        // Strategy 4: Click center of screen where first song usually is
        if (!songClicked) {
            val displayWidth = device.displayWidth
            val displayHeight = device.displayHeight
            // Click in upper portion where first song would be
            device.click(displayWidth / 2, displayHeight / 3)
            songClicked = true
            Log.d(PLAYBACK_TAG, "Clicked center of screen as fallback")
        }
        
        if (!songClicked) {
            throw AssertionError("Could not select any song for playback test")
        }
        
        Thread.sleep(2000)
    }

    private fun pressPlayButton() {
        Log.d(PLAYBACK_TAG, "Pressing play button...")
        Thread.sleep(1000)
        
        var playClicked = false
        
        // Strategy 1: Find play/pause button by resource ID
        var playButton = device.wait(Until.findObject(By.res(context.packageName, "play_button")), 5000)
        if (playButton != null) {
            val contentDesc = playButton.contentDescription ?: ""
            if (contentDesc.contains("Play", ignoreCase = true) || contentDesc.contains("Pause", ignoreCase = true)) {
                playButton.click()
                playClicked = true
                Log.d(PLAYBACK_TAG, "Clicked play_button: $contentDesc")
            } else if (contentDesc.isBlank()) {
                // Might be play button without description
                playButton.click()
                playClicked = true
                Log.d(PLAYBACK_TAG, "Clicked play_button (no description)")
            }
        }
        
        // Strategy 2: Find by content description
        if (!playClicked) {
            val pauseButton = device.findObject(By.descContains("Pause"))
            if (pauseButton != null) {
                Log.d(PLAYBACK_TAG, "Already playing (pause button found)")
                return
            }
            
            val playBtn = device.findObject(By.descContains("Play"))
            if (playBtn != null) {
                playBtn.click()
                playClicked = true
                Log.d(PLAYBACK_TAG, "Clicked Play button via desc")
            }
        }
        
        // Strategy 3: Find ImageButton with play/pause icon
        if (!playClicked) {
            val imageButtons = device.findObjects(By.clazz("android.widget.ImageButton"))
            for (btn in imageButtons) {
                val desc = btn.contentDescription ?: ""
                if (desc.contains("Play", ignoreCase = true) || desc.contains("Pause", ignoreCase = true)) {
                    btn.click()
                    playClicked = true
                    Log.d(PLAYBACK_TAG, "Clicked ImageButton: $desc")
                    break
                }
            }
        }
        
        // Strategy 4: Click center-bottom of screen where play button usually is
        if (!playClicked) {
            val displayWidth = device.displayWidth
            val displayHeight = device.displayHeight
            device.click(displayWidth / 2, displayHeight * 4 / 5)
            playClicked = true
            Log.d(PLAYBACK_TAG, "Clicked center-bottom as fallback")
        }
    }

    private fun waitForPlaybackReady() {
        Log.d(PLAYBACK_TAG, "Waiting for playback to reach READY state...")
        val startTime = System.currentTimeMillis()
        
        while (System.currentTimeMillis() - startTime < PLAYBACK_WAIT_MS) {
            val isPlaying = checkPlaybackState()
            if (isPlaying) {
                Log.d(PLAYBACK_TAG, "Playback reached READY and isPlaying=true")
                return
            }
            Thread.sleep(1500)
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
        
        return false
    }

    private fun verifyPlaybackStarted() {
        val isPlaying = checkPlaybackState()
        if (!isPlaying) {
            // One more check with longer wait
            Log.d(PLAYBACK_TAG, "Playback not detected, waiting longer...")
            Thread.sleep(10000)
            val finalCheck = checkPlaybackState()
            if (!finalCheck) {
                // Log current state for debugging
                collectLogcat()
                throw AssertionError("Playback did not start - isPlaying is false after waiting")
            }
        }
        Log.d(PLAYBACK_TAG, "Verified: playback is playing")
    }

    private fun collectLogcat() {
        Log.d(PLAYBACK_TAG, "Collecting logcat with MusicPlayback tag...")
        
        try {
            val process = Runtime.getRuntime().exec("logcat -d -s MusicPlayback:* MusicViewModel:* YtMusicClient:*")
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