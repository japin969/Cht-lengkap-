package com.jayra.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.jayra.app.data.OperationType
import com.jayra.app.data.handleFirestoreError
import com.jayra.app.di.AppModule
import com.jayra.app.model.NavItem
import com.jayra.app.service.MyFirebaseMessagingService
import com.jayra.app.ui.main.JayraBottomNavigationBar
import com.jayra.app.ui.main.MainScreen
import com.jayra.app.ui.theme.JayraDarkChatBg
import com.jayra.app.ui.theme.JayraLightChatBg
import com.jayra.app.ui.theme.JayraTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.jayra.app.util.ErrorHandler
import com.jayra.app.util.JayraPipManager
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging

class MainActivity : ComponentActivity() {

    private var pendingChatId by mutableStateOf<String?>(null)
    private var pendingCallParticipantId by mutableStateOf<String?>(null)
    private var pendingCallType by mutableStateOf("voice")
    private var pendingOpenGlobalSearch by mutableStateOf(false)
    private var lastCrashSummary by mutableStateOf<String?>(null)
    private var cachedFcmToken: String? = null
    private var authStateListener: FirebaseAuth.AuthStateListener? = null

    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            setupFCM()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        runCatching {
            val modes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display?.supportedModes
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay?.supportedModes
            }
            val maxMode = modes?.maxByOrNull { it.refreshRate }
            if (maxMode != null) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = maxMode.modeId }
            }
        }

        AppModule.init(applicationContext)
        if (BuildConfig.DEBUG) {
            AppModule.chatRepository.seedDummyChatsIfEmpty()
        }
        extractNotificationExtras(intent)
        lastCrashSummary = intent?.getStringExtra(ErrorHandler.EXTRA_LAST_CRASH_SUMMARY)
        observeAuthForTokenSync()
        requestNotificationPermissionAndSetupFCM()
        addOnPictureInPictureModeChangedListener { info ->
            JayraPipManager.isInSystemPip = info.isInPictureInPictureMode
        }

        // Mandatory Edge-to-Edge display
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // FLAG_SECURE dinonaktifkan agar screenshot diizinkan di semua layar

        setContent {
            JayraTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = if (isSystemInDarkTheme()) JayraDarkChatBg else JayraLightChatBg
                ) {
                    MainScreen(
                        initialChatId = pendingChatId,
                        initialCallParticipantId = pendingCallParticipantId,
                        initialCallType = pendingCallType,
                        initialOpenGlobalSearch = pendingOpenGlobalSearch,
                        onNotificationNavigationHandled = {
                            pendingChatId = null
                            pendingCallParticipantId = null
                            pendingOpenGlobalSearch = false
                        }
                    )
                    RealtimeFpsBadge()
                    lastCrashSummary?.let { crashText ->
                        val clipboard = LocalClipboardManager.current
                        AlertDialog(
                            onDismissRequest = { lastCrashSummary = null },
                            title = { Text("Info Crash Terakhir") },
                            text = { Text(crashText) },
                            confirmButton = {
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString(crashText))
                                    lastCrashSummary = null
                                }) { Text("Salin & Tutup") }
                            },
                            dismissButton = {
                                TextButton(onClick = { lastCrashSummary = null }) { Text("Tutup") }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (JayraPipManager.isActiveVideoPlaying &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !isInPictureInPictureMode
        ) {
            JayraPipManager.enterSystemPip(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractNotificationExtras(intent)
        lastCrashSummary = intent?.getStringExtra(ErrorHandler.EXTRA_LAST_CRASH_SUMMARY)
    }

    override fun onDestroy() {
        authStateListener?.let { listener ->
            try {
                Firebase.auth.removeAuthStateListener(listener)
            } catch (_: Exception) {
                // Ignore if FirebaseAuth is unavailable in preview/test environments
            }
        }
        super.onDestroy()
    }

    private fun extractNotificationExtras(incomingIntent: Intent?) {
        val chatId = incomingIntent?.getStringExtra(MyFirebaseMessagingService.EXTRA_CHAT_ID)
        val callParticipantId = incomingIntent?.getStringExtra(
            MyFirebaseMessagingService.EXTRA_CALL_PARTICIPANT_ID
        )
        val callType = incomingIntent?.getStringExtra(MyFirebaseMessagingService.EXTRA_CALL_TYPE)
            ?: "voice"

        if (!chatId.isNullOrBlank()) {
            pendingChatId = chatId
            incomingIntent.removeExtra(MyFirebaseMessagingService.EXTRA_CHAT_ID)
        }
        if (!callParticipantId.isNullOrBlank()) {
            pendingCallParticipantId = callParticipantId
            pendingCallType = callType
            incomingIntent.removeExtra(MyFirebaseMessagingService.EXTRA_CALL_PARTICIPANT_ID)
        }
        val shouldOpenGlobalSearch =
            incomingIntent?.action == Intent.ACTION_SEARCH ||
                incomingIntent?.getBooleanExtra(EXTRA_OPEN_GLOBAL_SEARCH, false) == true
        if (shouldOpenGlobalSearch) {
            pendingOpenGlobalSearch = true
            incomingIntent?.removeExtra(EXTRA_OPEN_GLOBAL_SEARCH)
        }
    }

    private fun requestNotificationPermissionAndSetupFCM() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val isGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (isGranted) {
                setupFCM()
            } else {
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            setupFCM()
        }
    }

    private fun setupFCM() {
        createJayraNotificationChannels()

        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    if (!token.isNullOrBlank()) {
                        cachedFcmToken = token
                        saveTokenToFirestore(token)
                    }
                } else if (BuildConfig.DEBUG) {
                    Log.w(TAG, "Gagal mengambil token FCM: ${task.exception?.message}")
                }
            }
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "FirebaseMessaging belum siap: ${e.message}")
            }
        }
    }

    private fun createJayraNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val chatChannel = NotificationChannel(
                MyFirebaseMessagingService.CHAT_CHANNEL_ID,
                "Chat Jayra",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.fcm_chat_channel_desc)
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(chatChannel)

            MyFirebaseMessagingService.ensureCallNotificationChannel(this)
        }
    }

    private fun observeAuthForTokenSync() {
        try {
            val auth = Firebase.auth
            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                val token = cachedFcmToken
                if (firebaseAuth.currentUser != null && !token.isNullOrBlank()) {
                    saveTokenToFirestore(token)
                }
            }
            authStateListener = listener
            auth.addAuthStateListener(listener)
        } catch (_: Exception) {
            // FirebaseAuth not initialized in headless preview/unit test
        }
    }

    private fun saveTokenToFirestore(token: String) {
        val currentUserId = try {
            Firebase.auth.currentUser?.uid
        } catch (_: Exception) {
            null
        } ?: return

        val databaseId = applicationContext.getString(R.string.firestore_database_id)
        val docRef = FirebaseFirestore.getInstance(databaseId)
            .collection("users")
            .document(currentUserId)

        docRef.update("fcmToken", token)
            .addOnFailureListener { error ->
                if (BuildConfig.DEBUG) {
                    handleFirestoreError(error, OperationType.UPDATE, docRef.path)
                } else {
                    Log.e(TAG, "Gagal menyimpan fcmToken ke Firestore.")
                }
            }
    }

    companion object {
        private const val TAG = "MainActivityFCM"
        const val ROUTE_GLOBAL_SEARCH = "global_search"
        const val EXTRA_OPEN_GLOBAL_SEARCH = "extra_open_global_search"
    }
}

@Suppress("DEPRECATION")
@Preview(name = "Root Bottom Navigation Light", showBackground = true)
@Composable
private fun MainActivityRootLightPreview() {
    val sampleTabs = listOf(
        NavItem("chat_list", "Chat", Icons.Rounded.Chat, badgeCount = 2),
        NavItem("calls", "Panggilan", Icons.Rounded.Call),
        NavItem("music_home", "Musik", Icons.Rounded.MusicNote),
        NavItem("settings", "Pengaturan", Icons.Rounded.Settings)
    )
    JayraTheme(darkTheme = false) {
        Surface {
            JayraBottomNavigationBar(
                items = sampleTabs,
                currentRoute = "chat_list",
                onItemClick = {}
            )
        }
    }
}

@Suppress("DEPRECATION")
@Preview(name = "Root Bottom Navigation Dark", showBackground = true)
@Composable
private fun MainActivityRootDarkPreview() {
    val sampleTabs = listOf(
        NavItem("chat_list", "Chat", Icons.Rounded.Chat, badgeCount = 5),
        NavItem("calls", "Panggilan", Icons.Rounded.Call),
        NavItem("music_home", "Musik", Icons.Rounded.MusicNote),
        NavItem("settings", "Pengaturan", Icons.Rounded.Settings)
    )
    JayraTheme(darkTheme = true) {
        Surface {
            JayraBottomNavigationBar(
                items = sampleTabs,
                currentRoute = "settings",
                onItemClick = {}
            )
        }
    }
}


@Composable
private fun RealtimeFpsBadge() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(context) {
        var ctx = context
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) {
            ctx = ctx.baseContext
        }
        ctx as? android.app.Activity
    }
    val maxRefreshRate = remember(activity) {
        val rawRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity?.display?.refreshRate
        } else {
            @Suppress("DEPRECATION")
            activity?.windowManager?.defaultDisplay?.refreshRate
        } ?: 60f
        (rawRate + 0.5f).toInt().coerceIn(30, 144)
    }
    var fps by remember { mutableStateOf(maxRefreshRate) }

    DisposableEffect(activity, maxRefreshRate) {
        val window = activity?.window
        if (window == null) {
            onDispose {}
        } else {
            val thread = android.os.HandlerThread(
                "JayraFpsMetrics",
                android.os.Process.THREAD_PRIORITY_BACKGROUND
            ).apply { start() }
            val handler = android.os.Handler(thread.looper)
            var windowStartNs = 0L
            var lastEventNs = 0L
            var frameCount = 0
            var accumulatedRenderNs = 0L

            val idleResetRunnable = Runnable {
                windowStartNs = 0L
                frameCount = 0
                accumulatedRenderNs = 0L
                if (fps != maxRefreshRate) {
                    fps = maxRefreshRate
                }
            }

            val listener = android.view.Window.OnFrameMetricsAvailableListener { _, frameMetrics, _ ->
                val nowNs = System.nanoTime()
                val renderNs = runCatching {
                    frameMetrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION)
                }.getOrDefault(0L).coerceAtLeast(0L)

                handler.removeCallbacks(idleResetRunnable)
                handler.postDelayed(idleResetRunnable, 320L)

                // Jeda > 80ms (< 12.5 Hz) menandakan layar idle (event tunggal seperti kursor).
                // Ukur kapasitas FPS dari durasi render frame aktual agar tidak terbaca 5-10 FPS palsu.
                if (windowStartNs == 0L || nowNs - lastEventNs > 80_000_000L) {
                    windowStartNs = nowNs
                    lastEventNs = nowNs
                    frameCount = 1
                    accumulatedRenderNs = 0L
                    if (renderNs > 0L) {
                        val singleFrameFps = (1_000_000_000.0 / renderNs)
                            .toInt()
                            .coerceIn(1, maxRefreshRate)
                        if (singleFrameFps != fps) {
                            fps = singleFrameFps
                        }
                    }
                    return@OnFrameMetricsAvailableListener
                }

                lastEventNs = nowNs
                frameCount++
                accumulatedRenderNs += renderNs

                val elapsedNs = nowNs - windowStartNs
                if (elapsedNs >= 250_000_000L && frameCount >= 3) {
                    val intervals = frameCount - 1
                    val cadenceFps = (intervals * 1_000_000_000.0) / elapsedNs
                    val renderBoundFps = if (accumulatedRenderNs > 0L) {
                        (intervals * 1_000_000_000.0) / accumulatedRenderNs
                    } else {
                        maxRefreshRate.toDouble()
                    }
                    val measured = minOf(cadenceFps, renderBoundFps)
                        .toInt()
                        .coerceIn(1, maxRefreshRate)
                    if (measured != fps) {
                        fps = measured
                    }
                    windowStartNs = nowNs
                    frameCount = 1
                    accumulatedRenderNs = 0L
                }
            }
            window.addOnFrameMetricsAvailableListener(listener, handler)
            onDispose {
                handler.removeCallbacks(idleResetRunnable)
                runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
                thread.quitSafely()
            }
        }
    }

    val greenThreshold = (maxRefreshRate * 0.82f).toInt()
    val yellowThreshold = (maxRefreshRate * 0.50f).toInt()
    val badgeColor = when {
        fps >= greenThreshold -> Color(0xFF30D158)
        fps >= yellowThreshold -> Color(0xFFFFD60A)
        else -> Color(0xFFFF453A)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 6.dp, end = 10.dp),
        contentAlignment = Alignment.TopEnd
    ) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xD90B0B0F))
                .border(0.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(badgeColor)
                    .padding(2.5.dp)
            )
            Text(
                text = "$fps FPS",
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}
