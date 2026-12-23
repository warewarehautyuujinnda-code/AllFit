package com.hinata.fitlog.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hinata.fitlog.ui.theme.EspressoCard

/**
 * 履歴一覧の1行（FR-09）と、その削除操作（FR-05）。
 * 4種別の履歴で共通に使う。削除は取り消せないため、押し間違い対策に確認を挟む。
 *
 * @param summary ダイアログに出す「何を消すのか」の1行説明
 * @param onDelete 削除するとき。null なら削除ボタンを出さない（Google Health の写しなど、FitLog では消せない記録）
 * @param onEdit 編集するとき。null なら編集ボタンを出さない
 * @param content カード左側に表示する記録の中身
 */
@Composable
fun RecordCard(
    summary: String,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onEdit: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var showConfirm by remember { mutableStateOf(false) }

    EspressoCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 削除ボタンが無いときは、右の余白を左とそろえる
                .padding(start = 16.dp, end = if (onDelete != null) 4.dp else 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 記録の中身が伸び縮みし、削除ボタンは常に右端の固定幅を保つ
            Box(modifier = Modifier.weight(1f)) { content() }
            if (onEdit != null) {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = "この記録を編集",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onDelete != null) {
                IconButton(onClick = { showConfirm = true }) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "この記録を削除",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    if (showConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("記録を削除しますか？") },
            text = { Text("$summary\n\n削除すると元に戻せません。") },
            confirmButton = {
                TextButton(onClick = {
                    showConfirm = false
                    onDelete()
                }) { Text("削除") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("キャンセル") }
            },
        )
    }
}
