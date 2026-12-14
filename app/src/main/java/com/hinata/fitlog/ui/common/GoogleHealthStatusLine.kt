package com.hinata.fitlog.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.hinata.fitlog.data.GoogleHealthStatusUi
import com.hinata.fitlog.ui.theme.EspressoColors

/**
 * 食事タブ・ランニングタブに出す「Google Health の記録がいつ時点のものか」と「更新」。
 * ラズパイは家の Wi-Fi でしかつながらないので、家の外では最後に取れた時点の内容が出ていることを分かるようにする。
 */
@Composable
fun GoogleHealthStatusLine(
    status: GoogleHealthStatusUi,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!status.configured) {
        Text(
            "設定タブでラズパイの送り先を設定すると、Google Health の記録もここに出ます",
            style = MaterialTheme.typography.bodySmall,
            color = EspressoColors.StoneMutedText,
            modifier = modifier,
        )
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                status.fetchedAtLabel?.let { "Google Health: $it 時点" } ?: "Google Health: まだ取れていません",
                style = MaterialTheme.typography.bodySmall,
                color = EspressoColors.StoneMutedText,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRefresh, enabled = !status.refreshing) {
                Text(if (status.refreshing) "更新中…" else "更新")
            }
        }
        status.message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = EspressoColors.StoneMutedText,
            )
        }
    }
}
