package com.hinata.fitlog.ui.strength

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hinata.fitlog.domain.RPE_GUIDE
import com.hinata.fitlog.ui.theme.EspressoNestedPanel

/** RPE の早見表。入力しながら見比べられるよう、折りたたまずにセットの行のすぐ上へ出す */
@Composable
fun RpeGuideBar(modifier: Modifier = Modifier) {
    EspressoNestedPanel(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "RPE（きつさ）＝ セットの終わりに、あと何回できたか",
                style = MaterialTheme.typography.labelMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RPE_GUIDE.forEach { item ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            // 読み上げで「10 もう無理」と続けて読ませる
                            .semantics(mergeDescendants = true) {},
                    ) {
                        Text(
                            item.rpe,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            item.short,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            Text(
                "迷ったら 8.5 のように間の数字も使えます（あと1〜2回）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
