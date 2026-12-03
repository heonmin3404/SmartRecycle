package com.dongseo.smartrecycle

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import com.dongseo.smartrecycle.data.ThemeMode
import com.dongseo.smartrecycle.ui.ErrorScreen
import com.dongseo.smartrecycle.ui.HistoryScreen
import com.dongseo.smartrecycle.ui.SettingsScreen
import com.dongseo.smartrecycle.ui.HomeScreen
import com.dongseo.smartrecycle.ui.LoadingScreen
import com.dongseo.smartrecycle.ui.MainViewModel
import com.dongseo.smartrecycle.ui.ResultScreen
import com.dongseo.smartrecycle.ui.SearchResultScreen
import com.dongseo.smartrecycle.ui.SearchScreen
import com.dongseo.smartrecycle.ui.SmartRecycleTheme
import com.dongseo.smartrecycle.ui.UiState
import com.dongseo.smartrecycle.ui.stageColors
import com.dongseo.smartrecycle.ui.windowBackground
import com.dongseo.smartrecycle.ui.rememberReduceMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: MainViewModel = viewModel()
            val mode by vm.themeMode.collectAsStateWithLifecycle()
            val style by vm.appStyle.collectAsStateWithLifecycle()
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // 고른 모드에 맞춰 상태바·내비게이션바 아이콘 색과 창 배경도 함께 바꿈
            DisposableEffect(dark, style) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark },
                )
                window.setBackgroundDrawable(ColorDrawable(windowBackground(style, dark)))
                onDispose {}
            }
            SmartRecycleTheme(darkTheme = dark, style = style) { AppRoot(vm) }
        }
    }
}

@Composable
fun AppRoot(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val region by vm.region.collectAsStateWithLifecycle()
    val regions by vm.regions.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val appStyle by vm.appStyle.collectAsStateWithLifecycle()
    val serverUrl by vm.serverUrl.collectAsStateWithLifecycle()
    val searches by vm.searches.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // 일시적인 안내는 Snackbar로 표시 (Material 3 권장)
    LaunchedEffect(toast) {
        toast?.let {
            // consumeToast()로 키가 바뀌어도 표시가 취소되지 않도록 별도 스코프에서 실행
            scope.launch { snackbar.showSnackbar(it) }
            vm.consumeToast()
        }
    }

    // 결과 화면은 짙은 바탕이 상태바 뒤까지 이어지도록 Scaffold 바탕색도 같은 색으로 (색은 부드럽게 전환)
    val targetGround = if (state is UiState.Result || state is UiState.SearchResult) stageColors().ground
                       else MaterialTheme.colorScheme.background
    val ground by animateColorAsState(targetGround, tween(SCREEN_MS), label = "ground")
    val reduceMotion = rememberReduceMotion()

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = ground) { padding ->
        // 화면 종류가 바뀔 때만 전환 효과 (같은 결과 화면 안에서의 상태 변화는 그대로)
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                } else {
                    // 홈으로 돌아갈 때는 왼쪽에서, 앞으로 나아갈 때는 오른쪽에서 들어옴
                    // 홈으로, 또는 결과에서 기록 목록으로 돌아갈 때는 '뒤로' 방향
                    val back = targetState is UiState.Idle || (targetState is UiState.History && (initialState is UiState.Result || initialState is UiState.SearchResult)) ||
                        (targetState is UiState.Search && initialState is UiState.SearchResult)
                    val dir = if (back) -1 else 1
                    (slideInHorizontally(tween(SCREEN_MS, easing = EaseOutQuart)) { w -> dir * w / 6 } +
                        fadeIn(tween(SCREEN_MS - 80, delayMillis = 60)))
                        .togetherWith(
                            slideOutHorizontally(tween(SCREEN_MS, easing = EaseOutQuart)) { w -> -dir * w / 10 } +
                                fadeOut(tween(140))
                        )
                }
            },
            modifier = Modifier.padding(padding),
            label = "screen",
        ) { s ->
            when (s) {
                is UiState.Idle -> HomeScreen(
                    region, regions,
                    onRegion = { vm.setRegion(it) },
                    onImage = { vm.analyze(it) },
                    themeMode = themeMode,
                    onThemeMode = { vm.setThemeMode(it) },
                    recent = history,
                    loadPhoto = vm::historyPhoto,
                    onOpenEntry = { vm.openHistoryEntry(it) },
                    onHistory = vm::openHistory,
                    onSettings = vm::openSettings,
                    labels = vm.labels,
                    onSearch = { vm.openSearch() },
                )
                is UiState.Search -> SearchScreen(
                    state = s,
                    recent = searches,
                    onSearch = vm::search,
                    onRemove = { vm.removeSearch(it) },
                    onClear = { vm.clearSearches() },
                    onBack = vm::back,
                )
                is UiState.SearchResult -> SearchResultScreen(s, onBack = vm::back, onHome = vm::reset, onImage = { vm.analyze(it) })
                is UiState.Settings -> SettingsScreen(
                    serverUrl = serverUrl,
                    themeMode = themeMode,
                    onThemeMode = { vm.setThemeMode(it) },
                    appStyle = appStyle,
                    onAppStyle = { vm.setAppStyle(it) },
                    onSaveServer = vm::saveServerUrl,
                    onResetServer = vm::resetServerUrl,
                    onCheckServer = vm::checkServer,
                    onBack = vm::reset,
                )
                is UiState.History -> HistoryScreen(
                    entries = history,
                    loadPhoto = vm::historyPhoto,
                    onOpen = { vm.openHistoryEntry(it) },
                    onDelete = { vm.deleteHistory(it) },
                    onClear = { vm.clearHistory() },
                    onBack = vm::reset,
                )
                is UiState.Loading -> LoadingScreen(s.bitmap, onCancel = vm::cancelLoading)
                is UiState.Result -> ResultScreen(
                    state = s,
                    labels = vm.labels,
                    onBack = vm::back,
                    onImage = { vm.analyze(it) },
                    onReanalyze = { vm.reanalyzeWithLlm() },
                    onConfirm = { vm.confirmCorrect() },
                    onManual = { label, contam, broken, item -> vm.manualInput(label, contam, broken, item) },
                )
                is UiState.Error -> ErrorScreen(s.message, s.canRetry, onRetry = vm::retry, onBack = vm::reset)
            }
        }
    }
}

private const val SCREEN_MS = 340
