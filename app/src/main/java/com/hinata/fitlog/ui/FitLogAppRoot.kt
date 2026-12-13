package com.hinata.fitlog.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.hinata.fitlog.FitLogApp
import com.hinata.fitlog.ui.data.DataScreen
import com.hinata.fitlog.ui.feedback.FeedbackAnnotateScreen
import com.hinata.fitlog.ui.feedback.FeedbackButton
import com.hinata.fitlog.ui.feedback.FeedbackButtonSize
import com.hinata.fitlog.ui.feedback.captureWindow
import com.hinata.fitlog.ui.home.HomeScreen
import com.hinata.fitlog.ui.meal.MealScreen
import com.hinata.fitlog.ui.navigation.ConstellationDockHeight
import com.hinata.fitlog.ui.navigation.ConstellationTriangleDock
import com.hinata.fitlog.ui.navigation.Destination
import com.hinata.fitlog.ui.running.RunningScreen
import com.hinata.fitlog.ui.settings.SettingsScreen
import com.hinata.fitlog.ui.strength.StrengthScreen
import com.hinata.fitlog.ui.theme.WhimsicalBackdropHost
import com.hinata.fitlog.ui.weight.WeightScreen
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val FeedbackButtonMargin = 16.dp

// 初期位置（右上）をホーム画面ヘッダーの高さに合わせるための、ステータスバーからの追加余白
private val FeedbackButtonInitialTopMargin = 40.dp

private fun Context.findActivity(): Activity {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    throw IllegalStateException("画面キャプチャに必要な Activity が見つかりません")
}

/**
 * アプリのルート。
 *
 * 背景写真・動的幾何学ライン（[WhimsicalBackdropHost]）と、
 * 動的な三角ナビゲーション（[ConstellationTriangleDock]）を外殻として一括管理し、
 * 各画面（[NavHost] 内）はその中身だけに集中できる構造にしている。
 * 設定で非表示にしたタブは三角ノードから自動除外される（ホームと設定は常に表示）。
 */
@Composable
fun FitLogAppRoot() {
    val navController = rememberNavController()
    val activity = LocalContext.current.findActivity()
    val app = LocalContext.current.applicationContext as FitLogApp
    val scope = rememberCoroutineScope()
    var captured by remember { mutableStateOf<ImageBitmap?>(null) }
    val visibleTabs by app.tabVisibilityStore.visibleTabs.collectAsState()

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentNavDestination = navBackStackEntry?.destination
    val activeDestination = remember(currentNavDestination) {
        Destination.entries.firstOrNull { dest ->
            currentNavDestination?.hierarchy?.any { it.route == dest.route } == true
        } ?: Destination.HOME
    }

    // 非表示に設定されたタブは三角ナビゲーションから外す。ホーム・設定は常に残す
    val shownDestinations = remember(visibleTabs) {
        Destination.entries.filter { !it.toggleable || it in visibleTabs }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        WhimsicalBackdropHost(activeDestination = activeDestination) {
            // 三角ドックとシステムバー分の安全余白をコンテンツ領域へ渡すことで、
            // 今後の画面改修で項目が増えても三角ボタンと重ならないようにする
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(PaddingValues(bottom = ConstellationDockHeight)),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = Destination.HOME.route,
                    enterTransition = {
                        fadeIn(animationSpec = tween(360)) +
                            scaleIn(initialScale = 0.975f, animationSpec = tween(360))
                    },
                    exitTransition = {
                        fadeOut(animationSpec = tween(220))
                    },
                    popEnterTransition = {
                        fadeIn(animationSpec = tween(320)) +
                            scaleIn(initialScale = 0.98f, animationSpec = tween(320))
                    },
                    popExitTransition = {
                        fadeOut(animationSpec = tween(200))
                    },
                ) {
                    composable(Destination.HOME.route) { HomeScreen() }
                    composable(Destination.WEIGHT.route) { WeightScreen() }
                    composable(Destination.STRENGTH.route) { StrengthScreen() }
                    composable(Destination.RUNNING.route) { RunningScreen() }
                    composable(Destination.MEAL.route) { MealScreen() }
                    composable(Destination.DATA.route) { DataScreen() }
                    composable(Destination.SETTINGS.route) { SettingsScreen() }
                }
            }

            ConstellationTriangleDock(
                destinations = shownDestinations,
                selectedDestination = activeDestination,
                onSelect = { dest ->
                    navController.navigate(dest.route) {
                        // バックスタックが積み上がらないようホームまで戻す
                        popUpTo(Destination.HOME.route) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        var grabbed by remember { mutableStateOf(false) }
        // キャプチャ画像にボタン自身が写り込まないよう、撮影中だけ非表示にする
        var feedbackButtonVisible by remember { mutableStateOf(true) }

        // 既定位置（右端の垂直中央）からの相対移動量で持つので、画面内に収まる範囲もそこからの差分で求める
        val density = LocalDensity.current
        val maxX = with(density) { FeedbackButtonMargin.toPx() }
        val minX = with(density) {
            -(maxWidth - FeedbackButtonMargin - FeedbackButtonSize).toPx()
        }.coerceAtMost(maxX)
        val maxY = with(density) { ((maxHeight - FeedbackButtonSize) / 2).toPx() }
            .coerceAtLeast(0f)
        val minY = -maxY

        // 初期位置は右上（ステータスバーの下、ホーム画面ヘッダーと同じ高さ付近）。中央からの
        // 相対値で持っているため、最上部（minY）にステータスバー分と見た目の余白を足して求める
        val statusBarTopPx = WindowInsets.statusBars.getTop(density)
        var dragOffset by remember {
            mutableStateOf(
                Offset(
                    x = 0f,
                    y = (minY + statusBarTopPx + with(density) { FeedbackButtonInitialTopMargin.toPx() })
                        .coerceIn(minY, maxY),
                ),
            )
        }

        if (feedbackButtonVisible) {
            FeedbackButton(
                onClick = {
                    // 長押しで掴んだ直後の指離しでも FAB の onClick は発火するため、掴んでいたら無視する
                    if (!grabbed) {
                        scope.launch {
                            // ボタンを非表示にしてから描画が反映されるのを待ち、写り込まない状態でキャプチャする
                            feedbackButtonVisible = false
                            withFrameNanos {}
                            withFrameNanos {}
                            try {
                                captureWindow(activity)?.let { bitmap -> captured = bitmap.asImageBitmap() }
                            } finally {
                                feedbackButtonVisible = true
                            }
                        }
                    }
                },
                grabbed = grabbed,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
                    .padding(end = FeedbackButtonMargin)
                    .pointerInput(minX, maxX, maxY) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { grabbed = true },
                            onDragEnd = { grabbed = false },
                            onDragCancel = { grabbed = false },
                            onDrag = { change, delta ->
                                change.consume()
                                dragOffset = Offset(
                                    x = (dragOffset.x + delta.x).coerceIn(minX, maxX),
                                    y = (dragOffset.y + delta.y).coerceIn(minY, maxY),
                                )
                            },
                        )
                    },
            )
        }

        captured?.let { bitmap ->
            FeedbackAnnotateScreen(
                screenshot = bitmap,
                onDismiss = { captured = null },
            )
        }
    }
}
