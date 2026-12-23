package com.hinata.fitlog.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.hinata.fitlog.domain.RecordDate

/**
 * 今日の日付（yyyy-MM-dd）。日をまたぐと変わる。
 * スマホが眠っているあいだは深夜までの待ち時間が進まないので、アプリを開き直すたびにも確かめる。
 */
@Composable
fun rememberToday(): State<String> {
    val owner = LocalLifecycleOwner.current
    val today = remember { mutableStateOf(DateUtil.today()) }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            currentDateFlow().collect { today.value = it.toString() }
        }
    }
    return today
}

/** 記録画面の日付欄の状態。自分で選ぶまでは今日に追従する（[RecordDate]） */
@Composable
fun rememberRecordDate(): MutableState<String> {
    val today = rememberToday()
    val picked = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(today, picked) {
        object : MutableState<String> {
            override var value: String
                get() = RecordDate(picked.value).on(today.value)
                set(date) {
                    picked.value = RecordDate.pick(date, today.value).picked
                }

            override fun component1(): String = value
            override fun component2(): (String) -> Unit = { value = it }
        }
    }
}
