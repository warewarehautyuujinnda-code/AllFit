package com.hinata.fitlog.ui.home

import com.hinata.fitlog.ui.navigation.Destination

/**
 * ホームに出すカードのうち、表示するタブに連動させるもの。
 * FitLog ではラン・食事を記録しない使い方もある（ラン・食事は Fitbit / Google Health で記録し、
 * ラズパイの判定もそちらを使う）。タブを隠したなら、その記録から集計するカードも出さない。
 * 記録や機能は消さないので、タブを表示に戻せば元どおり出る。
 */
data class HomeSections(
    /** 「摂取カロリー」（FitLog の食事の記録から集計）を出すか */
    val showMeal: Boolean = true,
    /** 「今週の目標」の「ラン」（FitLog のランの記録から集計）を出すか */
    val showRunning: Boolean = true,
) {
    companion object {
        fun of(visibleTabs: Set<Destination>): HomeSections = HomeSections(
            showMeal = Destination.MEAL in visibleTabs,
            showRunning = Destination.RUNNING in visibleTabs,
        )
    }
}
