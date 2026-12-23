package com.hinata.fitlog.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.navigation.NavController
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
import com.hinata.fitlog.ui.navigation.Destination
import com.hinata.fitlog.ui.running.RunningScreen
import com.hinata.fitlog.ui.settings.SettingsScreen
import com.hinata.fitlog.ui.strength.StrengthInputRequest
import com.hinata.fitlog.ui.strength.StrengthScreen
import com.hinata.fitlog.ui.strength.strengthInputRequestOf
import com.hinata.fitlog.ui.theme.EspressoColors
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
 * 下部ナビゲーションのタブへ移る。ホームのおすすめから筋トレタブへ移るときも同じ動きにする
 * （戻るボタンでホームに戻れ、タブを行き来しても各タブの入力途中の状態が残る）。
 */
private fun NavController.navigateToTab(dest: Destination) {
    navigate(dest.route) {
        // バックスタックが積み上がらないようホームまで戻す
        popUpTo(Destination.HOME.route) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * アプリのルート。下部ナビゲーションで画面を切り替える。設定で非表示にしたタブは除外される
 * （ホームと設定は常に表示）。全画面共通のフィードバックボタンもここでオーバーレイ表示する。
 */
@Composable
fun FitLogAppRoot() {
    val navController = rememberNavController()
    val activity = LocalContext.current.findActivity()
    val app = LocalContext.current.applicationContext as FitLogApp
    val scope = rememberCoroutineScope()
    var captured by remember { mutableStateOf<ImageBitmap?>(null) }
    val visibleTabs by app.tabVisibilityStore.visibleTabs.collectAsState()

    // ホームの「今日のおすすめ」から筋トレタブへ渡す頼み（この種目の記録画面を、おすすめを入れて開く）。
    // ホームと筋トレタブは別の画面なので、ここで受け渡し、筋トレタブが受け取ったら消す
    var strengthInputRequest by remember { mutableStateOf<StrengthInputRequest?>(null) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = EspressoColors.Background,
            bottomBar = {
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentDestination = navBackStackEntry?.destination

                Column {
                    HorizontalDivider(color = EspressoColors.Border, thickness = 1.dp)
                    NavigationBar(
                        containerColor = EspressoColors.NavBarBackground,
                        tonalElevation = 0.dp,
                    ) {
                        // 非表示に設定されたタブは下部ナビゲーションから外す。ホーム・設定は常に残す
                        val shownDestinations = Destination.entries.filter {
                            !it.toggleable || it in visibleTabs
                        }
                        shownDestinations.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == dest.route
                            } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navController.navigateToTab(dest) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = EspressoColors.SandGold,
                                    selectedTextColor = EspressoColors.SandGold,
                                    indicatorColor = EspressoColors.SandGoldSoft,
                                    unselectedIconColor = EspressoColors.StoneMutedText,
                                    unselectedTextColor = EspressoColors.StoneMutedText,
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Destination.HOME.route,
                modifier = Modifier.padding(innerPadding),
            ) {
                composable(Destination.HOME.route) {
                    HomeScreen(
                        onRecordExercise = { advice ->
                            strengthInputRequest = strengthInputRequestOf(advice)
                            navController.navigateToTab(Destination.STRENGTH)
                        },
                    )
                }
                composable(Destination.WEIGHT.route) { WeightScreen() }
                composable(Destination.STRENGTH.route) {
                    StrengthScreen(
                        inputRequest = strengthInputRequest,
                        onInputRequestHandled = { strengthInputRequest = null },
                        // おすすめから開いた記録画面の「戻る」と保存。筋トレタブのカレンダーで「戻る」を押したときと同じく、
                        // ひとつ前（ホーム）へ戻す。ホームが下に無いときだけ、ホームのタブへ移る
                        onBackToHome = {
                            if (!navController.popBackStack()) navController.navigateToTab(Destination.HOME)
                        },
                    )
                }
                composable(Destination.RUNNING.route) { RunningScreen() }
                composable(Destination.MEAL.route) { MealScreen() }
                composable(Destination.DATA.route) { DataScreen() }
                composable(Destination.SETTINGS.route) { SettingsScreen() }
            }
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
