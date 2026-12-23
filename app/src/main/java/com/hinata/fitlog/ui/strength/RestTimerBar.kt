package com.hinata.fitlog.ui.strength

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hinata.fitlog.data.RestTimer
import com.hinata.fitlog.domain.REST_SECONDS
import com.hinata.fitlog.domain.formatRest
import com.hinata.fitlog.domain.restRemainingSec
import kotlinx.coroutines.delay

/** 休憩時間の選択と、計っているあいだの残り時間 */
@Composable
fun RestTimerBar(timer: RestTimer, modifier: Modifier = Modifier) {
    val endsAt by timer.endsAt.collectAsState()
    val seconds by timer.seconds.collectAsState()

    Column(modifier = modifier.fillMaxWidth()) {
        endsAt?.let { end ->
            var remaining by remember(end) { mutableIntStateOf(restRemainingSec(end, SystemClock.elapsedRealtime())) }
            LaunchedEffect(end) {
                while (remaining > 0) {
                    delay(200)
                    remaining = restRemainingSec(end, SystemClock.elapsedRealtime())
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (remaining > 0) "休憩 ${formatRest(remaining)}" else "✓ 休憩おわり",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { timer.extend(30) }) { Text("+30秒") }
                TextButton(onClick = timer::stop) { Text(if (remaining > 0) "止める" else "閉じる") }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("休憩", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            REST_SECONDS.forEach { option ->
                FilterChip(
                    selected = option == seconds,
                    onClick = { timer.setSeconds(option) },
                    label = { Text(formatRest(option)) },
                )
            }
        }
    }
}
