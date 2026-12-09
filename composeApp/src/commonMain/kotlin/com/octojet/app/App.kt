package com.octojet.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.data.GitHubApi
import com.octojet.app.data.Settings
import com.octojet.app.platform.createPlatformSettings
import com.octojet.app.platform.downloadDirFor
import com.octojet.app.platform.rememberBackgroundBitmap
import com.octojet.app.platform.logToFile
import com.octojet.app.platform.setStatusBarHidden
import com.octojet.app.platform.setSystemBarsAppearance
import com.octojet.app.resources.ic_octojet
import com.octojet.app.state.AppState
import com.octojet.app.state.DownloadState
import com.octojet.app.state.MirrorState
import com.octojet.app.state.UserState
import com.octojet.app.ui.screens.HomeScreen
import com.octojet.app.ui.screens.NodesScreen
import com.octojet.app.ui.screens.UserScreen
import com.octojet.app.ui.theme.LocalAccent
import com.octojet.app.ui.theme.OctoJetTheme
import com.octojet.app.ui.widgets.BottomTab
import com.octojet.app.ui.widgets.ColorSheet
import com.octojet.app.ui.widgets.OctoBottomBar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Tab(val label: String) { Home("下载"), Nodes("节点"), User("用户") }

/** 页面滚动深度 → 顶部状态栏是否隐藏（下滑后隐藏，回到顶部恢复） */
val LocalScrollDepthReport = androidx.compose.runtime.staticCompositionLocalOf<(Int) -> Unit> { { _ -> } }

@Composable
fun ReportScrollDepth(scrollState: androidx.compose.foundation.ScrollState) {
    val report = LocalScrollDepthReport.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { scrollState.value }
            .collect { report(it) }
    }
}

@Composable
fun App(startTab: Int = 0, skipSplash: Boolean = false) {
    remember { logToFile("[app] App() started") }
    val settings = remember { Settings(createPlatformSettings()) }
    val appState = remember { AppState(settings) }
    val api = remember { GitHubApi.create(settings) }
    val mirrorState = remember { MirrorState(settings) }
    val engine = remember { com.octojet.app.platform.createDownloadEngine(downloadDirFor()) { mirrorState.threads } }
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val downloadState = remember { DownloadState(api, settings, mirrorState, engine, scope) }
    val userState = remember { UserState(api, settings, scope) }

    var tab by remember { mutableStateOf(Tab.entries.getOrElse(startTab) { Tab.Home }) }
    var showPalette by remember { mutableStateOf(false) }

    // 下滑后隐藏状态栏，回顶恢复
    var scrollDepth by remember { mutableStateOf(0) }
    var chromeHidden by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(tab) { scrollDepth = 0 }
    androidx.compose.runtime.LaunchedEffect(scrollDepth, showPalette) {
        val hide = scrollDepth > 32 && !showPalette
        if (hide != chromeHidden) {
            chromeHidden = hide
            setStatusBarHidden(hide)
        }
    }

    // 开屏动画
    var splashVisible by remember { mutableStateOf(!skipSplash) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        delay(700)
        splashVisible = false
    }

    // 键盘弹起时隐藏底栏（避免顶到输入框）
    val density = LocalDensity.current

    // 状态栏/导航栏图标颜色跟随深浅色
    androidx.compose.runtime.LaunchedEffect(appState.darkMode) {
        setSystemBarsAppearance(appState.darkMode)
    }
    val keyboardVisible = WindowInsets.ime.getBottom(density) > 0

    // Toast
    var toastText by remember { mutableStateOf<String?>(null) }
    var toastKey by remember { mutableStateOf(0) }
    fun toast(msg: String) {
        toastText = msg
        toastKey++
    }
    LaunchedEffect(toastKey) {
        if (toastText != null) {
            delay(1800)
            toastText = null
        }
    }

    OctoJetTheme(
        darkTheme = appState.darkMode,
        accentHex = appState.accent,
        materialEnabled = appState.material,
    ) {
        val accent = LocalAccent.current
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to MaterialTheme.colorScheme.surface,
                        0.28f to MaterialTheme.colorScheme.background,
                        1f to MaterialTheme.colorScheme.background,
                    ),
                ),
        ) {
            // 自定义背景图（相册选择）
            val bgPath = appState.bgImage
            if (bgPath != null) {
                val bmpState = rememberBackgroundBitmap(bgPath, 1600)
                val bmp = bmpState.value
                if (bmp != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bmp,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        alpha = 0.45f,
                    )
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f)))
                }
            }

            androidx.compose.runtime.CompositionLocalProvider(
                LocalScrollDepthReport provides { depth -> scrollDepth = depth },
            ) {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (!keyboardVisible) {
                        OctoBottomBar(
                            tabs = listOf(
                                BottomTab(Tab.Home.label, Icons.Filled.FileDownload),
                                BottomTab(Tab.Nodes.label, Icons.Filled.Public),
                                BottomTab(Tab.User.label, Icons.Filled.PersonOutline),
                            ),
                            selected = tab.ordinal,
                            onSelect = { idx -> tab = Tab.entries[idx] },
                            accent = accent,
                            modifier = Modifier.navigationBarsPadding(),
                        )
                    }
                },
            ) { padding ->
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                ) {
                Box(Modifier.padding(bottom = padding.calculateBottomPadding())) {
                    when (tab) {
                        Tab.Home -> HomeScreen(
                            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
                            state = downloadState,
                            mirrorStore = mirrorState,
                            darkMode = appState.darkMode,
                            onToggleDark = { appState.toggleDark() },
                            onOpenPalette = { showPalette = true },
                            onManageNodes = { tab = Tab.Nodes },
                            onToast = ::toast,
                        )
                        Tab.Nodes -> NodesScreen(
                            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
                            store = mirrorState,
                            darkMode = appState.darkMode,
                            onToggleDark = { appState.toggleDark() },
                            onOpenPalette = { showPalette = true },
                            onToast = ::toast,
                        )
                        Tab.User -> UserScreen(
                            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
                            userState = userState,
                            appState = appState,
                            downloadState = downloadState,
                            darkMode = appState.darkMode,
                            onToggleDark = { appState.toggleDark() },
                            onOpenPalette = { showPalette = true },
                            onManageNodes = { tab = Tab.Nodes },
                            onOpenRepo = { repo ->
                                downloadState.openRepo(repo)
                                tab = Tab.Home
                            },
                            onRunSearch = { q ->
                                downloadState.input = q
                                downloadState.search()
                                tab = Tab.Home
                            },
                            onToast = ::toast,
                        )
                    }
                }
                }
            }

            // 状态栏渐变遮罩：列表滚到顶部时文字不会和系统图标糊在一起
            val statusTop = if (chromeHidden) 0.dp
            else with(density) { WindowInsets.statusBars.getTop(density).toDp() }
            if (statusTop > 0.dp) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(statusTop + 12.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to MaterialTheme.colorScheme.background,
                                0.72f to MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                1f to Color.Transparent,
                            ),
                        ),
                )
            }

            }

            if (showPalette) {
                ColorSheet(appState) { showPalette = false }
            }

            // 开屏（颜色跟随主题）
            AnimatedVisibility(
                visible = splashVisible,
                enter = androidx.compose.animation.EnterTransition.None,
                exit = fadeOut(androidx.compose.animation.core.tween(340)),
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center,
                ) {
                    val logoScale = rememberInfiniteTransition(label = "splash")
                    val pulse by logoScale.animateFloat(
                        initialValue = 0.92f,
                        targetValue = 1.02f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(900),
                            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                        ),
                        label = "pulse",
                    )
                    androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        androidx.compose.foundation.Image(
                            painter = org.jetbrains.compose.resources.painterResource(com.octojet.app.resources.Res.drawable.ic_octojet),
                            contentDescription = null,
                            modifier = Modifier
                                .size(88.dp)
                                .graphicsLayer {
                                    scaleX = pulse
                                    scaleY = pulse
                                },
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
                        Text("OctoJet", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                        androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
                        Text(
                            "GitHub 加速下载",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = toastText != null,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp),
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                Box(
                    Modifier
                        .background(Color(0xFF30363D), RoundedCornerShape(24.dp))
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Text(
                        toastText ?: "",
                        color = Color(0xFFE6EDF3),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
