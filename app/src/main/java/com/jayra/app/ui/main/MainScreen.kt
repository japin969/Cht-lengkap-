@file:Suppress("DEPRECATION")

package com.jayra.app.ui.main

import com.jayra.app.ui.hub.HubHomeScreen
import com.jayra.app.ui.anime.AnimeHomeScreen
import com.jayra.app.ui.komik.KomikHomeScreen
import com.jayra.app.ui.donghua.DonghuaHomeScreen
import com.jayra.app.ui.donghub.DonghubHomeScreen
import com.jayra.app.ui.winbu.WinbuRootScreen
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import com.jayra.app.ui.anime.JayraCustomExoPlayer
import com.jayra.app.util.JayraPipManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.MutableTransitionState
import com.jayra.app.util.InAppPipSession
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.Job
import kotlin.math.abs
import kotlin.math.roundToInt

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import com.jayra.app.util.glassSurfaceV2
import com.jayra.app.ui.theme.LiquidGlassSpecV2
import com.jayra.app.util.GlassEffectPrefs
import com.jayra.app.ui.theme.IOSSecondarySystemBackground
import com.jayra.app.ui.theme.IOSSecondarySystemBackgroundDark
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.jayra.app.ui.theme.LottieIcon
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.jayra.app.data.ChatRepository
import com.jayra.app.di.AppModule
import com.jayra.app.model.NavItem
import com.jayra.app.model.SearchResultType
import com.jayra.app.ui.about.AboutScreen
import com.jayra.app.ui.addmember.AddMemberScreen
import com.jayra.app.ui.assistant.AssistantScreen
import com.jayra.app.ui.auth.LoginScreen
import com.jayra.app.ui.auth.RegisterScreen
import com.jayra.app.ui.call.CallHistoryScreen
import com.jayra.app.ui.call.CallScreen
import com.jayra.app.ui.calls.CallsScreen
import com.jayra.app.ui.channelinfo.ChannelInfoScreen
import com.jayra.app.ui.chatlist.ChatListScreen
import com.jayra.app.ui.chatroom.ChatRoomScreen
import com.jayra.app.ui.checklist.CreateChecklistScreen
import com.jayra.app.ui.communities.CommunitiesScreen
import com.jayra.app.ui.contactinfo.ContactInfoScreen
import com.jayra.app.ui.contacts.ContactSharingScreen
import com.jayra.app.ui.contacts.ContactsScreen
import com.jayra.app.ui.forward.ForwardScreen
import com.jayra.app.ui.groupinfo.GroupInfoScreen
import com.jayra.app.ui.groupmembers.GroupMembersScreen
import com.jayra.app.ui.help.HelpScreen
import com.jayra.app.ui.help.PrivacyPolicyScreen
import com.jayra.app.ui.music.MusicHomeScreen
import com.jayra.app.ui.music.MusicPlayerScreen
import com.jayra.app.ui.music.MusicViewModel
import com.jayra.app.ui.component.IosDynamicIslandPlayer
import com.jayra.app.ui.poll.CreatePollScreen
import com.jayra.app.ui.profile.EditProfileScreen
import com.jayra.app.ui.profile.MyProfileScreen
import com.jayra.app.ui.saved.SavedMessagesScreen
import com.jayra.app.ui.search.GlobalSearchScreen
import com.jayra.app.ui.search.SearchScreen
import com.jayra.app.ui.security.ActiveSessionsScreen
import com.jayra.app.ui.security.PasscodeScreen
import com.jayra.app.ui.security.TwoStepVerificationScreen
import com.jayra.app.ui.settings.AdvancedSettingsScreen
import com.jayra.app.ui.settings.DataStorageScreen
import com.jayra.app.ui.settings.LanguageScreen
import com.jayra.app.ui.settings.NotificationsScreen
import com.jayra.app.ui.settings.PrivacyScreen
import com.jayra.app.ui.settings.ProxyScreen
import com.jayra.app.ui.settings.SettingsScreen
import com.jayra.app.ui.settings.StorageDetailScreen
import com.jayra.app.ui.settings.ThemeScreen
import com.jayra.app.ui.splash.SplashScreen
import com.jayra.app.ui.stickers.StickersScreen
import com.jayra.app.ui.story.StoryAlbumsScreen
import com.jayra.app.ui.story.StoryViewerScreen
import com.jayra.app.ui.voicetrimmer.VoiceTrimmerScreen
import com.jayra.app.ui.theme.JayraBlue
import com.jayra.app.ui.theme.JayraCardDark
import com.jayra.app.ui.theme.JayraCardLight
import com.jayra.app.ui.theme.JayraDangerRed
import com.jayra.app.ui.theme.JayraDarkChatBg
import com.jayra.app.ui.theme.JayraLightChatBg
import com.jayra.app.ui.theme.JayraSeparatorDark
import com.jayra.app.ui.theme.JayraSeparatorLight
import com.jayra.app.ui.theme.JayraSubtext
import com.jayra.app.ui.theme.JayraTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainViewModel(
    private val chatRepository: ChatRepository = AppModule.chatRepository
) : ViewModel() {

    private val baseTabs = listOf(
        NavItem(
            route = ROUTE_CHAT_LIST,
            label = "Chat",
            icon = Icons.Rounded.Chat,
            lottieAsset = "message_circle"
        ),
        NavItem(
            route = ROUTE_CALLS,
            label = "Panggilan",
            icon = Icons.Rounded.Call,
            lottieAsset = "phone"
        ),
        NavItem(
            route = ROUTE_MUSIC_HOME,
            label = "Musik",
            icon = Icons.Rounded.MusicNote
        ),
        NavItem(
            route = ROUTE_HUB,
            icon = Icons.Rounded.PlayArrow,
            label = "VidHub"
        ),
        NavItem(
            route = ROUTE_SETTINGS,
            label = "Pengaturan",
            icon = Icons.Rounded.Settings,
            lottieAsset = "settings"
        )
    )

    private val _navItems = MutableStateFlow(baseTabs)
    val navItems: StateFlow<List<NavItem>> = _navItems.asStateFlow()

    init {
        observeUnreadChats()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeUnreadChats() {
        viewModelScope.launch {
            // Re-subscribe per active account: the badge must always reflect the
            // currently signed-in account's unread total, never a stale flow
            // bound to the previous account's database.
            com.jayra.app.security.AccountSessionManager.activeUserId
                .flatMapLatest { chatRepository.getChats() }
                .catch { emit(emptyList()) }
                .collect { chats ->
                    val totalUnread = chats.sumOf { it.unreadCount }
                    _navItems.value = baseTabs.map { item ->
                        if (item.route == ROUTE_CHAT_LIST) {
                            item.copy(badgeCount = totalUnread)
                        } else {
                            item
                        }
                    }
                }
        }
    }

    companion object {
        const val ROUTE_SPLASH = "splash"
        const val ROUTE_CHAT_LIST = "chat_list"
        const val ROUTE_CALLS = "calls"
        const val ROUTE_MUSIC_HOME = "music_home"
    const val ROUTE_HUB = "hub"
    const val ROUTE_DRAMA_DETAIL = "drama_detail?url={url}"
    const val ROUTE_KOMIK_DETAIL = "komik_detail?slug={slug}"
    const val ROUTE_KOMIK_READER = "komik_reader?slug={slug}"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_GLOBAL_SEARCH = "global_search"
        const val ROUTE_COMMUNITIES = "communities"
        const val ROUTE_STORY_ALBUMS = "story_albums"

        val BOTTOM_BAR_ROUTES = setOf(
            ROUTE_CHAT_LIST,
            ROUTE_CALLS,
            ROUTE_MUSIC_HOME,
            ROUTE_HUB,
            ROUTE_SETTINGS
        )
    }
}

@Composable
fun MainScreen(
    initialChatId: String? = null,
    initialCallParticipantId: String? = null,
    initialCallType: String = "voice",
    initialOpenGlobalSearch: Boolean = false,
    onNotificationNavigationHandled: () -> Unit = {},
    viewModel: MainViewModel = viewModel()
) {
    val navController = rememberNavController()
    val sharedMusicViewModel: MusicViewModel = viewModel()
    val islandMusicSong by sharedMusicViewModel.currentSong.collectAsStateWithLifecycle()
    val navItems by viewModel.navItems.collectAsStateWithLifecycle()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val firebaseAuth = remember {
        try {
            Firebase.auth
        } catch (_: Exception) {
            null
        }
    }
    var currentUser by remember { mutableStateOf(firebaseAuth?.currentUser) }

    DisposableEffect(firebaseAuth) {
        if (firebaseAuth == null) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            firebaseAuth.addAuthStateListener(listener)
            onDispose {
                firebaseAuth.removeAuthStateListener(listener)
            }
        }
    }

    // 3. Global auth-state handling: sign-out dari screen mana pun arahkan ke login.
    // A null user is only acted on after a short grace period and never while an
    // account switch is in flight — a switching account must not bounce the user
    // to Login mid-switch (that destroyed the perceived session).
    LaunchedEffect(currentUser) {
        if (currentUser == null && currentRoute != MainViewModel.ROUTE_SPLASH && currentRoute != "login") {
            delay(600)
            val routeNow = navController.currentDestination?.route
            val userNow = try {
                com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            } catch (_: Exception) {
                currentUser
            }
            val switching = com.jayra.app.security.AccountSessionManager.isSwitching.value
            if (userNow == null && !switching &&
                routeNow != MainViewModel.ROUTE_SPLASH && routeNow != "login"
            ) {
                navController.navigate("login") {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }

    // 1.2 Navigasi otomatis dari Notifikasi (extra_chat_id, panggilan masuk, atau global search)
    LaunchedEffect(
        initialChatId,
        initialCallParticipantId,
        initialOpenGlobalSearch,
        currentUser,
        currentRoute
    ) {
        if (currentUser != null &&
            currentRoute != null &&
            currentRoute != MainViewModel.ROUTE_SPLASH
        ) {
            when {
                !initialChatId.isNullOrBlank() -> {
                    navController.navigate("chat/$initialChatId") {
                        launchSingleTop = true
                    }
                    onNotificationNavigationHandled()
                }
                !initialCallParticipantId.isNullOrBlank() -> {
                    navController.navigate("call/$initialCallParticipantId/$initialCallType") {
                        launchSingleTop = true
                    }
                    onNotificationNavigationHandled()
                }
                initialOpenGlobalSearch -> {
                    navController.navigate(MainViewModel.ROUTE_GLOBAL_SEARCH) {
                        launchSingleTop = true
                    }
                    onNotificationNavigationHandled()
                }
            }
        }
    }

    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    val screenBg = if (isDark) JayraDarkChatBg else JayraLightChatBg
    val showBottomBar = currentRoute in MainViewModel.BOTTOM_BAR_ROUTES && currentUser != null
    val navCoroutineScope = rememberCoroutineScope()
    var isNavFolded by remember { mutableStateOf(false) }
    val navScrollBounce = remember { Animatable(0f) }
    var navBounceJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(currentRoute) {
        isNavFolded = false
    }

    val navNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -14f) {
                    isNavFolded = true
                } else if (available.y > 14f) {
                    isNavFolded = false
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val edgeDelta = available.y
                val scrollKick = when {
                    abs(edgeDelta) > 2f -> (edgeDelta / 110f).coerceIn(-1f, 1f)
                    abs(consumed.y) > 8f -> (consumed.y / 280f).coerceIn(-0.42f, 0.42f)
                    else -> 0f
                }
                if (scrollKick != 0f) {
                    navBounceJob?.cancel()
                    navBounceJob = navCoroutineScope.launch {
                        navScrollBounce.snapTo(scrollKick)
                        navScrollBounce.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.50f,
                                stiffness = 360f
                            )
                        )
                    }
                }
                return Offset.Zero
            }
        }
    }

    Scaffold(
        contentWindowInsets = if (showBottomBar) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
        containerColor = screenBg,
        bottomBar = { }
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().nestedScroll(navNestedScroll)) {
            MainNavigationGraph(
            navController = navController,
            currentUser = currentUser,
            sharedMusicViewModel = sharedMusicViewModel,
            isNavFolded = isNavFolded,
            modifier = if (showBottomBar) {
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            } else {
                Modifier.fillMaxSize()
            }
            )
            if (islandMusicSong != null && currentRoute != "music_player" && currentRoute != "music" && currentRoute?.startsWith("music") != true) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 2.dp)
                ) {
                    IosDynamicIslandPlayer(
                        providerName = "Jayra Music",
                        episodeLabel = islandMusicSong?.title ?: "",
                        accentColor = com.jayra.app.ui.theme.JayraAccent,
                        hasPrev = true,
                        hasNext = true,
                        onPrev = { sharedMusicViewModel.onPrev() },
                        onNext = { sharedMusicViewModel.onNext() }
                    )
                }
            }
            if (showBottomBar) {
                Box(Modifier.align(Alignment.BottomCenter)) {
                    val miniSong by sharedMusicViewModel.currentSong.collectAsState()
                    val miniPlaying by sharedMusicViewModel.isPlaying.collectAsState()
                    LiquidNavBarRow(
                        isFolded = isNavFolded,
                        scrollBounce = navScrollBounce.value,
                        onExpandRequested = { isNavFolded = false },
                        miniPlayerContent = if (miniSong != null && currentRoute == "music_home") {
                            {
                                val song = miniSong!!
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .clip(RoundedCornerShape(26.dp))
                                        .background(Color(0xFF1C1C1E))
                                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(26.dp))
                                        .clickable { navController.navigate("music_player") }
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    coil.compose.AsyncImage(
                                        model = song.coverUrl,
                                        contentDescription = song.title,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = song.title,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = song.artist,
                                            color = Color(0xFF8E8E93),
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    }
                                    androidx.compose.material3.IconButton(
                                        onClick = { sharedMusicViewModel.togglePlayPause() },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            painter = androidx.compose.ui.res.painterResource(
                                                if (miniPlaying) com.jayra.app.R.drawable.ic_ios_pause else com.jayra.app.R.drawable.ic_ios_play
                                            ),
                                            contentDescription = "Play/Pause",
                                            tint = Color(0xFFD95D29),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        } else null,
                        onSearchClick = if (currentRoute == "music_home") {
                            {
                                isNavFolded = false
                                sharedMusicViewModel.onSearchQueryChange("")
                            }
                        } else null,
                        selectedIndex = when (currentRoute) {
                            "chat_list" -> 0
                            "calls" -> 1
                            "music_home" -> 2
                            MainViewModel.ROUTE_HUB -> 3
                            "settings" -> 4
                            else -> 0
                        },
                        onSelect = { index ->
                            val route = when (index) {
                                0 -> "chat_list"
                                1 -> "calls"
                                2 -> "music_home"
                                3 -> MainViewModel.ROUTE_HUB
                                4 -> "settings"
                                else -> "chat_list"
                            }
                            if (currentRoute != route) {
                                navController.navigate(route) {
                                    val hasChatRoot = runCatching {
                                        navController.getBackStackEntry(MainViewModel.ROUTE_CHAT_LIST)
                                    }.isSuccess
                                    if (hasChatRoot) {
                                        popUpTo(MainViewModel.ROUTE_CHAT_LIST) {
                                            saveState = true
                                        }
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    )
                }
            }
            JayraInAppPipOverlay(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 96.dp)
            )
        }
    }
}

@Composable
private fun JayraInAppPipOverlay(modifier: Modifier = Modifier) {
    val activeSession = if (JayraPipManager.isInSystemPip) null else JayraPipManager.inAppSession
    var retainedSession by remember { mutableStateOf<InAppPipSession?>(null) }
    val visibleState = remember { MutableTransitionState(false) }

    LaunchedEffect(activeSession) {
        if (activeSession != null) {
            retainedSession = activeSession
            visibleState.targetState = true
        } else {
            visibleState.targetState = false
        }
    }

    LaunchedEffect(visibleState.isIdle, visibleState.currentState, activeSession) {
        if (activeSession == null && visibleState.isIdle && !visibleState.currentState) {
            retainedSession = null
        }
    }

    val session = retainedSession ?: return

    var offsetX by remember(session.videoUrl) { mutableStateOf(0f) }
    var offsetY by remember(session.videoUrl) { mutableStateOf(0f) }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)) +
            scaleIn(
                initialScale = 0.82f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
            ),
        exit = fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)) +
            scaleOut(
                targetScale = 0.78f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
            ),
        modifier = modifier.offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
    ) {
        Box(
            modifier = Modifier
                .pointerInput(session.videoUrl) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX += dragAmount.x
                        offsetY += dragAmount.y
                    }
                }
                .width(220.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black)
                .border(1.dp, com.jayra.app.ui.theme.JayraOutline, RoundedCornerShape(20.dp))
        ) {
            JayraCustomExoPlayer(
                videoUrl = session.videoUrl,
                title = session.title,
                initialPositionMs = session.startPositionMs,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xB3000000))
                    .clickable(enabled = activeSession != null) {
                        JayraPipManager.dismissInAppPip()
                    }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Tutup Mini Player",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun JayraBottomNavigationBar(
    items: List<NavItem>,
    currentRoute: String?,
    onItemClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    val barBgColor = if (isDark) com.jayra.app.ui.theme.JayraSurface else Color.White
    val dividerColor = if (isDark) com.jayra.app.ui.theme.JayraOutline else JayraSeparatorLight
    val activeAccent = if (isDark) com.jayra.app.ui.theme.JayraAccent else JayraBlue
    val inactiveColor = if (isDark) com.jayra.app.ui.theme.JayraTextSecondary else JayraSubtext

    Surface(
        color = Color.Transparent,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("jayra_bottom_navigation_bar")
    ) {
        NavigationBar(
            containerColor = barBgColor,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0, 0, 0, 0),
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, dividerColor, RoundedCornerShape(24.dp))
        ) {
            items.forEach { item ->
                val isSelected = currentRoute == item.route
                val animatedTint by animateColorAsState(
                    targetValue = if (isSelected) activeAccent else inactiveColor,
                    animationSpec = tween(durationMillis = 200),
                    label = "nav_item_tint_${item.route}"
                )
                val animatedIndicatorBg by animateColorAsState(
                    targetValue = if (isSelected) {
                        if (isDark) com.jayra.app.ui.theme.JayraPill else activeAccent.copy(alpha = 0.1f)
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(durationMillis = 200),
                    label = "nav_item_indicator_${item.route}"
                )

                NavigationBarItem(
                    selected = isSelected,
                    onClick = { onItemClick(item.route) },
                    alwaysShowLabel = true,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("bottom_nav_item_${item.route}"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = activeAccent,
                        unselectedIconColor = inactiveColor,
                        selectedTextColor = activeAccent,
                        unselectedTextColor = inactiveColor,
                        indicatorColor = Color.Transparent
                    ),
                    icon = {
                        if (item.lottieAsset != null) {
                            LottieIcon(
                                assetName = item.lottieAsset,
                                size = 24.dp
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(animatedIndicatorBg)
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (item.badgeCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = activeAccent,
                                                contentColor = Color(0xFFFFFFFF)
                                            ) {
                                                Text(
                                                    text = if (item.badgeCount > 99) {
                                                        "99+"
                                                    } else {
                                                        item.badgeCount.toString()
                                                    },
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = item.label,
                                            tint = animatedTint,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label,
                                        tint = animatedTint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    },
                    label = {
                        Text(
                            text = item.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = animatedTint
                        )
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MainNavigationGraph(
    navController: NavHostController,
    currentUser: com.google.firebase.auth.FirebaseUser?,
    sharedMusicViewModel: MusicViewModel,
    isNavFolded: Boolean = false,
    modifier: Modifier = Modifier
) {
    fun navigateToInfo(targetId: String) {
        when (targetId) {
            "chat_2", "chat_5" -> navController.navigate("group/$targetId")
            "chat_4", "durov" -> navController.navigate("channel/$targetId")
            else -> navController.navigate("contact/$targetId")
        }
    }

    fun navigateBackToChatsTab() {
        navController.navigate(MainViewModel.ROUTE_CHAT_LIST) {
            popUpTo(MainViewModel.ROUTE_CHAT_LIST) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    NavHost(
        navController = navController,
        startDestination = MainViewModel.ROUTE_SPLASH,
        modifier = modifier.background(
            if (com.jayra.app.ui.theme.LocalJayraDarkTheme.current) JayraDarkChatBg else JayraLightChatBg
        ),
        enterTransition = {
            if (initialState.destination.route in MainViewModel.BOTTOM_BAR_ROUTES &&
                targetState.destination.route in MainViewModel.BOTTOM_BAR_ROUTES
            ) {
                fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)) +
                    androidx.compose.animation.scaleIn(
                        initialScale = 0.96f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 400f)
                    )
            } else {
                slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                    initialOffsetX = { fullWidth -> fullWidth }
                ) + fadeIn(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing))
            }
        },
        exitTransition = {
            if (initialState.destination.route in MainViewModel.BOTTOM_BAR_ROUTES &&
                targetState.destination.route in MainViewModel.BOTTOM_BAR_ROUTES
            ) {
                fadeOut(animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing)) +
                    androidx.compose.animation.scaleOut(
                        targetScale = 0.97f,
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f)
                    )
            } else {
                slideOutHorizontally(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
                    targetOffsetX = { fullWidth -> -fullWidth / 4 }
                ) + fadeOut(animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing))
            }
        },
        popEnterTransition = {
            if (initialState.destination.route in MainViewModel.BOTTOM_BAR_ROUTES &&
                targetState.destination.route in MainViewModel.BOTTOM_BAR_ROUTES
            ) {
                fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)) +
                    androidx.compose.animation.scaleIn(
                        initialScale = 0.96f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 400f)
                    )
            } else {
                slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                    initialOffsetX = { fullWidth -> -fullWidth / 4 }
                ) + fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
            }
        },
        popExitTransition = {
            if (initialState.destination.route in MainViewModel.BOTTOM_BAR_ROUTES &&
                targetState.destination.route in MainViewModel.BOTTOM_BAR_ROUTES
            ) {
                fadeOut(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing))
            } else {
                slideOutHorizontally(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
                    targetOffsetX = { fullWidth -> fullWidth }
                ) + fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
            }
        }
    ) {
        composable(MainViewModel.ROUTE_SPLASH) {
            SplashScreen(
                onNavigateToChatList = {
                    navController.navigate(MainViewModel.ROUTE_CHAT_LIST) {
                        popUpTo(MainViewModel.ROUTE_SPLASH) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onNavigateToLogin = {
                    navController.navigate("login") {
                        popUpTo(MainViewModel.ROUTE_SPLASH) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable("login") {
            LoginScreen(
                onNavigateToRegister = {
                    navController.navigate("register")
                },
                onLoginSuccess = {
                    navController.navigate(MainViewModel.ROUTE_CHAT_LIST) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable("register") {
            RegisterScreen(
                onBackClick = {
                    navController.popBackStack()
                },
                onRegisterSuccess = {
                    navController.navigate(MainViewModel.ROUTE_CHAT_LIST) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable(MainViewModel.ROUTE_CHAT_LIST) {
            if (currentUser == null) {
                LaunchedEffect(Unit) {
                    navController.navigate("login") {
                        popUpTo(MainViewModel.ROUTE_CHAT_LIST) { inclusive = true }
                    }
                }
            } else {
                ChatListScreen(
                    onArchivedClick = { navController.navigate("archived_chats") },
                    onChatClick = { chatId ->
                        if (chatId == "jayra_ai" || chatId == "assistant") {
                            navController.navigate("assistant")
                        } else {
                            navController.navigate("chat/$chatId")
                        }
                    },
                    onContactInfoClick = { targetId ->
                        navigateToInfo(targetId)
                    },
                    onMyProfileClick = {
                        navController.navigate(MainViewModel.ROUTE_SETTINGS) {
                            popUpTo(MainViewModel.ROUTE_CHAT_LIST) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onCallsClick = {
                        navController.navigate(MainViewModel.ROUTE_CALLS) {
                            popUpTo(MainViewModel.ROUTE_CHAT_LIST) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onContactsClick = {
                        navController.navigate("contacts")
                    },
                    onSearchClick = {
                        navController.navigate(MainViewModel.ROUTE_GLOBAL_SEARCH)
                    },
                    onSavedMessagesClick = {
                        navController.navigate("saved_messages")
                    },
                    onCreateGroupClick = {
                        navController.navigate("creategroup")
                    },
                    onCommunitiesClick = {
                        navController.navigate(MainViewModel.ROUTE_COMMUNITIES)
                    },
                    onStoriesClick = {
                        navController.navigate(MainViewModel.ROUTE_STORY_ALBUMS)
                    },
                    onAiClick = { navController.navigate("assistant") }
                    )
            }
        }

        composable(MainViewModel.ROUTE_CALLS) {
            CallsScreen(
                onBackClick = { navigateBackToChatsTab() },
                onNavigateToContactInfo = { targetId ->
                    navigateToInfo(targetId)
                }
            )
        }

        composable(MainViewModel.ROUTE_MUSIC_HOME) {
            MusicHomeScreen(
                viewModel = sharedMusicViewModel,
                isNavFolded = isNavFolded,
                onOpenPlayer = {
                    navController.navigate("music_player")
                }
            )
        }

        composable("music_player") {
            MusicPlayerScreen(
                viewModel = sharedMusicViewModel,
                onDismiss = { navController.popBackStack() }
            )
        }

        composable(MainViewModel.ROUTE_HUB) {
            HubHomeScreen(
                onOpenCategory = { categoryId ->
                    when (categoryId) {
                        "anime" -> navController.navigate("anime_home")
                        "winbu" -> navController.navigate("winbu_home")
                        "komik" -> navController.navigate("komik_home")
                        "donghua" -> navController.navigate("donghua_home")
                        "donghub" -> navController.navigate("donghub_home")
                        "reaction_saluran" -> navController.navigate("reaction_saluran")
                    }
                }
            )
        }
        composable("anime_home") {
            AnimeHomeScreen()
        }
        composable("winbu_home") {
            WinbuRootScreen(
                onExit = { navController.popBackStack() }
            )
        }
        composable("komik_home") {
            KomikHomeScreen(
                onKomikClick = { slug ->
                    navController.navigate("komik_detail?slug=$slug")
                }
            )
        }
        composable("donghua_home") {
            DonghuaHomeScreen(
                onDonghuaClick = { url ->
                    navController.navigate("donghua_detail?url=$url")
                }
            )
        }
        composable("donghub_home") {
            DonghubHomeScreen(
                onDonghubClick = { url ->
                    navController.navigate("donghub_detail?url=$url")
                }
            )
        }
        composable("reaction_saluran") {
            com.jayra.app.ui.hub.ReactionSaluranScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "anime_detail?url={url}",
            arguments = listOf(androidx.navigation.navArgument("url") { type = androidx.navigation.NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val url = backStackEntry.arguments?.getString("url") ?: ""
            val decoded = java.net.URLDecoder.decode(url, "UTF-8").trimEnd('/').substringAfterLast('/')
            val vm: com.jayra.app.ui.anime.AnimeViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
            com.jayra.app.ui.anime.AnimeDetailScreen(
                animeSlug = decoded,
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "anime_player?url={url}",
            arguments = listOf(androidx.navigation.navArgument("url") { type = androidx.navigation.NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val url = backStackEntry.arguments?.getString("url") ?: ""
            val decoded = java.net.URLDecoder.decode(url, "UTF-8").trimEnd('/').substringAfterLast('/')
            val vm: com.jayra.app.ui.anime.AnimeViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
            com.jayra.app.ui.anime.AnimeNativePlayerScreen(
                episodeSlug = decoded,
                animeSlug = "",
                animeTitle = "",
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = MainViewModel.ROUTE_DRAMA_DETAIL,
            arguments = listOf(androidx.navigation.navArgument("url") { type = androidx.navigation.NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val url = backStackEntry.arguments?.getString("url") ?: ""
            com.jayra.app.ui.drama.DramaDetailScreen(dramaUrl = java.net.URLDecoder.decode(url, "UTF-8"))
        }

        
        composable(
            route = MainViewModel.ROUTE_KOMIK_DETAIL,
            arguments = listOf(androidx.navigation.navArgument("slug") { type = androidx.navigation.NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val slug = backStackEntry.arguments?.getString("slug") ?: ""
            com.jayra.app.ui.komik.KomikDetailScreen(
                slug = slug,
                onChapterClick = { chapterSlug ->
                    navController.navigate("komik_reader?slug=$chapterSlug")
                }
            )
        }

        composable(
            route = MainViewModel.ROUTE_KOMIK_READER,
            arguments = listOf(androidx.navigation.navArgument("slug") { type = androidx.navigation.NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            val slug = backStackEntry.arguments?.getString("slug") ?: ""
            com.jayra.app.ui.komik.KomikReaderScreen(slug = slug)
        }

        composable("archived_chats") {
            com.jayra.app.ui.chatlist.ArchivedChatsScreen(
                onBack = { navController.popBackStack() },
                onChatClick = { cid -> navController.navigate("chat/$cid") }
            )
        }

        composable("creategroup") {
            com.jayra.app.ui.creategroup.CreateGroupScreen(
                onBack = { navController.popBackStack() },
                onGroupCreated = { groupId ->
                    navController.navigate("chat/$groupId") {
                        popUpTo("creategroup") { inclusive = true }
                    }
                }
            )
        }

        composable("newbroadcast") {
            com.jayra.app.ui.settings.PlaceholderScreen(
                title = "New Broadcast",
                onBack = { navController.popBackStack() }
            )
        }

        composable("starred") {
            com.jayra.app.ui.settings.PlaceholderScreen(
                title = "Starred Messages",
                onBack = { navController.popBackStack() }
            )
        }

        composable(MainViewModel.ROUTE_SETTINGS) {
            SettingsScreen(
                onBack = { navigateBackToChatsTab() },
                onProfileClick = { navController.navigate("my_profile") },
                onPrivacyClick = { navController.navigate("privacy") },
                onNotificationsClick = { navController.navigate("notifications") },
                onStorageClick = { navController.navigate("data_storage") },
                onAssistantClick = { navController.navigate("assistant") },
                onThemeClick = { navController.navigate("theme") },
                onLanguageClick = { navController.navigate("language") },
                onStickersClick = { navController.navigate("stickers") },
                onHelpClick = { navController.navigate("help") },
                onPrivacyPolicyClick = { navController.navigate("privacy_policy") },
                onAboutClick = { navController.navigate("about") },
                onSavedMessagesClick = { navController.navigate("saved_messages") },
                onCommunitiesClick = { navController.navigate(MainViewModel.ROUTE_COMMUNITIES) },
                onStoriesClick = { navController.navigate(MainViewModel.ROUTE_STORY_ALBUMS) }
            )
        }

        composable(MainViewModel.ROUTE_COMMUNITIES) {
            CommunitiesScreen(
                onBackClick = { navController.popBackStack() },
                onGroupClick = { groupId ->
                    navController.navigate("chat/$groupId")
                }
            )
        }

        composable(MainViewModel.ROUTE_STORY_ALBUMS) {
            StoryAlbumsScreen(
                onBackClick = { navController.popBackStack() },
                onStoryClick = { storyId ->
                    navController.navigate("story_viewer/$storyId")
                }
            )
        }

        composable(
            route = "story_viewer/{initialStoryId}",
            arguments = listOf(navArgument("initialStoryId") { type = NavType.StringType })
        ) { backStackEntry ->
            val initialStoryId = backStackEntry.arguments?.getString("initialStoryId") ?: ""
            StoryViewerScreen(
                initialStoryId = initialStoryId,
                onClose = { navController.popBackStack() }
            )
        }

        composable(MainViewModel.ROUTE_GLOBAL_SEARCH) {
            val storageCategories = setOf("photo", "video", "document", "music", "other")
            GlobalSearchScreen(
                onBackClick = { navController.popBackStack() },
                onResultClick = { type, targetId ->
                    when (type) {
                        SearchResultType.CHANNEL -> navController.navigate("channel/$targetId")
                        SearchResultType.GROUP -> navController.navigate("group/$targetId")
                        SearchResultType.CONTACT -> navController.navigate("contact/$targetId")
                        SearchResultType.CHAT,
                        SearchResultType.MESSAGE -> navController.navigate("chat/$targetId")
                        SearchResultType.FILE -> {
                            if (targetId in storageCategories) {
                                navController.navigate("storage_detail/$targetId")
                            } else {
                                navController.navigate("chat/$targetId")
                            }
                        }
                    }
                }
            )
        }

        composable("search") {
            val storageCategories = setOf("photo", "video", "document", "music", "other")
            SearchScreen(
                onBack = { navController.popBackStack() },
                onNavigateToResult = { result ->
                    when (result.type) {
                        SearchResultType.CHANNEL -> navController.navigate("channel/${result.targetId}")
                        SearchResultType.GROUP -> navController.navigate("group/${result.targetId}")
                        SearchResultType.CONTACT -> navController.navigate("contact/${result.targetId}")
                        SearchResultType.CHAT, SearchResultType.MESSAGE -> navController.navigate("chat/${result.targetId}")
                        SearchResultType.FILE -> {
                            if (result.targetId in storageCategories) {
                                navController.navigate("storage_detail/${result.targetId}")
                            } else {
                                navController.navigate("chat/${result.targetId}")
                            }
                        }
                    }
                }
            )
        }

        composable("contacts") {
            ContactsScreen(
                onBackClick = { navController.popBackStack() },
                onContactClick = { targetId ->
                    navController.navigate("chat/$targetId")
                }
            )
        }

        composable(
            route = "chat/{chatId}?messageId={messageId}",
            arguments = listOf(
                navArgument("chatId") { type = NavType.StringType },
                navArgument("messageId") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId") ?: "chat_1"
            val targetMessageId = backStackEntry.arguments?.getString("messageId").orEmpty()
            ChatRoomScreen(
                chatId = chatId,
                initialMessageId = targetMessageId.takeIf { it.isNotBlank() },
                onBack = { navController.popBackStack() },
                onContactInfoClick = { cId -> navigateToInfo(cId) },
                onCall = { peerId -> navController.navigate("call/$peerId/voice") },
                onVideo = { peerId -> navController.navigate("call/$peerId/video") },
                onNavigateToCreatePoll = { cId -> navController.navigate("create_poll/$cId") },
                onNavigateToCreateChecklist = { cId -> navController.navigate("create_checklist/$cId") },
                onNavigateToVoiceTrimmer = { cId -> navController.navigate("voice_trimmer/$cId") },
                onNavigateToContact = { cId -> navController.navigate("contact_sharing/$cId") },
                onForwardMessage = { srcChatId, msgId ->
                    navController.navigate("forward/$srcChatId/$msgId")
                },
                onOpenAssistant = { navController.navigate("assistant") }
            )
        }

        composable(
            route = "contact/{contactId}",
            arguments = listOf(navArgument("contactId") { type = NavType.StringType })
        ) { backStackEntry ->
            val contactId = backStackEntry.arguments?.getString("contactId") ?: "chat_1"
            ContactInfoScreen(
                contactId = contactId,
                onBack = { navController.popBackStack() },
                onCall = { peerId -> navController.navigate("call/$peerId/voice") },
                onVideo = { peerId -> navController.navigate("call/$peerId/video") },
                onOpenMessage = { cId, msgId ->
                    navController.navigate("chat/$cId?messageId=$msgId")
                }
            )
        }

        composable(
            route = "group/{groupId}",
            arguments = listOf(navArgument("groupId") { type = NavType.StringType })
        ) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: "chat_2"
            GroupInfoScreen(
                groupId = groupId,
                onBack = { navController.popBackStack() },
                onMembersClick = { gId -> navController.navigate("group_members/$gId") }
            )
        }

        composable(
            route = "group_members/{groupId}",
            arguments = listOf(navArgument("groupId") { type = NavType.StringType })
        ) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: "chat_2"
            GroupMembersScreen(
                groupId = groupId,
                onBack = { navController.popBackStack() },
                onMemberClick = { memberId -> navController.navigate("chat/$memberId") },
                onAddMemberClick = { gId -> navController.navigate("add_member/$gId") }
            )
        }

        composable(
            route = "add_member/{groupId}",
            arguments = listOf(navArgument("groupId") { type = NavType.StringType })
        ) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId") ?: "chat_2"
            AddMemberScreen(
                groupId = groupId,
                onBack = { navController.popBackStack() },
                onMemberAdded = { navController.popBackStack() }
            )
        }

        composable(
            route = "channel/{channelId}",
            arguments = listOf(navArgument("channelId") { type = NavType.StringType })
        ) { backStackEntry ->
            val channelId = backStackEntry.arguments?.getString("channelId") ?: "chat_4"
            ChannelInfoScreen(
                channelId = channelId,
                onBack = { navController.popBackStack() }
            )
        }

        composable("advanced_settings") {
            AdvancedSettingsScreen(
                onBack = { navController.popBackStack() },
                onProxyClick = { navController.navigate("proxy") }
            )
        }

        composable("data_storage") {
            DataStorageScreen(
                onBack = { navController.popBackStack() },
                onCategoryClick = { category -> navController.navigate("storage_detail/$category") }
            )
        }

        composable("proxy") {
            ProxyScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "storage_detail/{category}",
            arguments = listOf(navArgument("category") { type = NavType.StringType })
        ) { backStackEntry ->
            val category = backStackEntry.arguments?.getString("category") ?: "photo"
            StorageDetailScreen(
                category = category,
                onBack = { navController.popBackStack() }
            )
        }

        composable("assistant") {
            AssistantScreen(onBack = { navController.popBackStack() })
        }

        composable("my_profile") {
            MyProfileScreen(
                onBack = { navController.popBackStack() },
                onEditProfileClick = { navController.navigate("edit_profile") },
                onPrivacyClick = { navController.navigate("privacy") }
            )
        }

        composable("edit_profile") {
            EditProfileScreen(onBack = { navController.popBackStack() })
        }

        composable("privacy") {
            PrivacyScreen(
                onBack = { navController.popBackStack() },
                onTwoStepClick = { navController.navigate("two_step_verification") },
                onActiveDevicesClick = { navController.navigate("active_sessions") },
                onPasscodeClick = { navController.navigate("passcode") }
            )
        }

        composable("two_step_verification") {
            TwoStepVerificationScreen(onBack = { navController.popBackStack() })
        }

        composable("active_sessions") {
            ActiveSessionsScreen(onBack = { navController.popBackStack() })
        }

        composable("passcode") {
            PasscodeScreen(
                onBack = { navController.popBackStack() },
                onSuccessUnlock = { navController.popBackStack() }
            )
        }

        composable("notifications") {
            NotificationsScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "call/{participantId}/{type}",
            arguments = listOf(
                navArgument("participantId") { type = NavType.StringType },
                navArgument("type") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val participantId = backStackEntry.arguments?.getString("participantId") ?: ""
            val type = backStackEntry.arguments?.getString("type") ?: "voice"
            CallScreen(
                participantId = participantId,
                isVideo = (type == "video"),
                onBack = { navController.popBackStack() }
            )
        }

        composable("call_history") {
            CallHistoryScreen(
                onBack = { navController.popBackStack() },
                onCallClick = { participantId, type ->
                    navController.navigate("call/$participantId/$type")
                }
            )
        }

        composable("help") {
            HelpScreen(
                onBack = { navController.popBackStack() },
                onPrivacyClick = { navController.navigate("privacy_policy") }
            )
        }

        composable("privacy_policy") {
            PrivacyPolicyScreen(onBack = { navController.popBackStack() })
        }

        composable("about") {
            AboutScreen(
                onBack = { navController.popBackStack() },
                onPrivacyClick = { navController.navigate("privacy_policy") }
            )
        }

        composable("stickers") {
            StickersScreen(onBack = { navController.popBackStack() })
        }

        composable("theme") {
            ThemeScreen(onBack = { navController.popBackStack() })
        }

        composable("language") {
            LanguageScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "create_poll/{chatId}",
            arguments = listOf(navArgument("chatId") { type = NavType.StringType })
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId") ?: "chat_1"
            CreatePollScreen(
                chatId = chatId,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "create_checklist/{chatId}",
            arguments = listOf(navArgument("chatId") { type = NavType.StringType })
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId") ?: "chat_1"
            CreateChecklistScreen(
                chatId = chatId,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "voice_trimmer/{chatId}",
            arguments = listOf(navArgument("chatId") { type = NavType.StringType })
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId") ?: "chat_1"
            VoiceTrimmerScreen(
                chatId = chatId,
                onBack = { navController.popBackStack() }
            )
        }


        composable(
            route = "contact_sharing/{chatId}",
            arguments = listOf(navArgument("chatId") { type = NavType.StringType })
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId") ?: "chat_1"
            ContactSharingScreen(
                chatId = chatId,
                onBack = { navController.popBackStack() }
            )
        }

        composable("saved_messages") {
            SavedMessagesScreen(
                onBack = { navController.popBackStack() },
                onForwardMessage = { srcChatId, msgId ->
                    navController.navigate("forward/$srcChatId/$msgId")
                },
                onNavigateToCreatePoll = { cId -> navController.navigate("create_poll/$cId") },
                onNavigateToCreateChecklist = { cId -> navController.navigate("create_checklist/$cId") },
                onNavigateToVoiceTrimmer = { cId -> navController.navigate("voice_trimmer/$cId") },
                onNavigateToContact = { cId -> navController.navigate("contact_sharing/$cId") }
            )
        }

        composable(
            route = "forward/{sourceChatId}/{messageId}",
            arguments = listOf(
                navArgument("sourceChatId") { type = NavType.StringType },
                navArgument("messageId") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val sourceChatId = backStackEntry.arguments?.getString("sourceChatId") ?: "chat_1"
            val messageId = backStackEntry.arguments?.getString("messageId") ?: ""
            ForwardScreen(
                sourceChatId = sourceChatId,
                messageId = messageId,
                onBack = { navController.popBackStack() },
                onForwardCompleted = { singleTargetChatId ->
                    val currentUid = currentUser?.uid ?: AppModule.chatRepository.currentUserId
                    when {
                        singleTargetChatId == null -> {
                            navController.popBackStack()
                        }
                        singleTargetChatId == currentUid -> {
                            navController.navigate("saved_messages") {
                                popUpTo("forward/{sourceChatId}/{messageId}") { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                        else -> {
                            navController.navigate("chat/$singleTargetChatId") {
                                popUpTo("forward/{sourceChatId}/{messageId}") { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun MainScreenPreviewContent(
    selectedRoute: String,
    unreadCount: Int
) {
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    val screenBg = if (isDark) JayraDarkChatBg else JayraLightChatBg
    val textColor = if (isDark) Color(0xFFFFFFFF) else Color(0xFF000000)
    val previewTabs = listOf(
        NavItem("chat_list", "Chat", Icons.Rounded.Chat, badgeCount = unreadCount),
        NavItem("calls", "Panggilan", Icons.Rounded.Call),
        NavItem("music_home", "Musik", Icons.Rounded.MusicNote),
        NavItem("settings", "Pengaturan", Icons.Rounded.Settings)
    )

    Scaffold(
        containerColor = screenBg,
        bottomBar = {
            JayraBottomNavigationBar(
                items = previewTabs,
                currentRoute = selectedRoute,
                onItemClick = {}
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(screenBg)
                .padding(innerPadding),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Jayra",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Tab aktif: $selectedRoute",
                fontSize = 14.sp,
                color = JayraSubtext
            )
        }
    }
}

@Preview(name = "Main Screen BottomNav Light", showBackground = true)
@Composable
private fun MainScreenLightPreview() {
    JayraTheme(darkTheme = false) {
        Surface {
            MainScreenPreviewContent(
                selectedRoute = "chat_list",
                unreadCount = 3
            )
        }
    }
}

@Preview(name = "Main Screen BottomNav Dark", showBackground = true)
@Composable
private fun MainScreenDarkPreview() {
    JayraTheme(darkTheme = true) {
        Surface {
            MainScreenPreviewContent(
                selectedRoute = "music_home",
                unreadCount = 12
            )
        }
    }
}

@Composable
fun LiquidNavBarRow(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    isFolded: Boolean = false,
    scrollBounce: Float = 0f,
    onExpandRequested: () -> Unit = {},
    miniPlayerContent: (@Composable () -> Unit)? = null,
    onSearchClick: (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 18.dp)
            .navigationBarsPadding()
            .graphicsLayer {
                val absBounce = abs(scrollBounce).coerceIn(0f, 1f)
                scaleY = (1f - absBounce * 0.11f).coerceIn(0.88f, 1.05f)
                scaleX = (1f + absBounce * 0.03f).coerceIn(0.97f, 1.04f)
                translationY = scrollBounce * 8.dp.toPx()
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
    ) {
        if (isFolded && miniPlayerContent != null) {
            Box(modifier = Modifier.weight(1f)) {
                miniPlayerContent()
            }
        }
        com.jayra.app.ui.component.LiquidNavBar(
            modifier = if (isFolded && miniPlayerContent != null) Modifier else Modifier.weight(1f),
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            isFolded = isFolded,
            scrollStretch = scrollBounce,
            onExpandRequested = onExpandRequested
        )
        if (isFolded && onSearchClick != null) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1C1C1E))
                    .border(1.dp, Color(0x33FFFFFF), CircleShape)
                    .clickable(onClick = onSearchClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = androidx.compose.ui.res.painterResource(com.jayra.app.R.drawable.ic_ios_search),
                    contentDescription = "Search",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
