package com.hinata.fitlog.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hinata.fitlog.data.ServerSettings
import com.hinata.fitlog.data.ServerSyncStatus
import com.hinata.fitlog.ui.navigation.Destination
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 設定画面。下部ナビゲーションに表示するタブを選べるほか、
 * 自宅のラズパイ（FitLog サーバー）への送信の設定と、
 * 「どのタブにどんな機能がほしいか」を送れるフィードバック欄（FeedbackSurveySection）を置く。
 * ホームと設定自体は常に表示されるためタブの一覧には出さない。
 */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel = viewModel()) {
    val visibleTabs by viewModel.visibleTabs.collectAsState()
    val serverSettings by viewModel.serverSettings.collectAsState()
    val serverStatus by viewModel.serverStatus.collectAsState()
    val sending by viewModel.sending.collectAsState()
    val toggleableTabs = Destination.entries.filter { it.toggleable }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("設定", style = MaterialTheme.typography.titleLarge)

            Text("表示するタブ", style = MaterialTheme.typography.titleMedium)
            Text(
                "下部ナビゲーションに表示するタブを選べます。使わないタブは非表示にでき、" +
                    "後からいつでもここで表示に戻せます。ホームと設定は常に表示されます。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Column {
                    toggleableTabs.forEachIndexed { index, destination ->
                        TabVisibilityRow(
                            destination = destination,
                            checked = destination in visibleTabs,
                            onCheckedChange = { checked ->
                                viewModel.setTabVisible(destination, checked)
                            },
                        )
                        if (index != toggleableTabs.lastIndex) {
                            HorizontalDivider()
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            ServerSyncSection(
                settings = serverSettings,
                status = serverStatus,
                sending = sending,
                onSave = viewModel::saveServerSettings,
                onSendNow = viewModel::sendNow,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            FeedbackSurveySection()
        }
    }
}

@Composable
private fun TabVisibilityRow(
    destination: Destination,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(destination.icon, contentDescription = null)
            Text(destination.label, style = MaterialTheme.typography.bodyLarge)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * 自宅のラズパイへの送信の設定。送り先と合言葉を入れて保存すると、
 * 以後は画面を開いたとき・閉じたときに自動で送る（Wi-Fi で、前回から記録が変わったときだけ）。
 */
@Composable
private fun ServerSyncSection(
    settings: ServerSettings,
    status: ServerSyncStatus,
    sending: Boolean,
    onSave: (String, String) -> Unit,
    onSendNow: () -> Unit,
) {
    // 入力中の値。保存した値が変わったら（保存し直したら）その値で入れ直す
    var url by rememberSaveable(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var token by rememberSaveable(settings.token) { mutableStateOf(settings.token) }
    val edited = url.trim() != settings.baseUrl || token.trim() != settings.token

    Text("ラズパイへの送信", style = MaterialTheme.typography.titleMedium)
    Text(
        "体重と筋トレの記録の写しを、自宅のラズパイ（FitLog サーバー）へ送ります。" +
            "家の Wi-Fi につながっているとき、アプリを開いたときと閉じたときに自動で送ります。" +
            "端末の記録はそのまま残ります。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("送り先（例: http://192.168.11.6:5001）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("合言葉（APIトークン）") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onSave(url, token) }, enabled = edited) {
                    Text("保存")
                }
                Button(onClick = onSendNow, enabled = settings.isConfigured && !edited && !sending) {
                    Text(if (sending) "送信中…" else "今すぐ送る")
                }
            }
            Text(
                "最後に送れた日時: " + (status.lastSuccessAt?.let(::formatSyncTime) ?: "まだありません"),
                style = MaterialTheme.typography.bodySmall,
            )
            status.lastMessage?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 保存してある UTC の日時を、端末の時刻で「12月13日 21:05」の形にする */
private fun formatSyncTime(iso: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(Instant.parse(iso))
}.getOrDefault(iso)
