package com.nua.campusauth.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nua.campusauth.data.model.LogEntry
import com.nua.campusauth.ui.theme.CampusTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 底部日志栏（去卡片化）：默认折叠为单行等宽状态栏（最新一条 + 右侧上拉箭头），
 * 点击展开 BottomSheet 查看完整日志与复制/清空按钮。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogCard(
    logs: List<LogEntry>,
    onClear: () -> Unit,
    onCopy: () -> Unit,
) {
    val colors = CampusTheme.colors
    var expanded by remember { mutableStateOf(false) }
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    // 折叠单行状态栏（描边胶囊）
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, colors.divider, RoundedCornerShape(8.dp))
            .clickable { expanded = true }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        val latest = logs.lastOrNull()
        Text(
            text = if (latest != null) {
                val time = timeFormat.format(Date(latest.timestamp))
                "$time  ${latest.action}  ${latest.message}"
            } else {
                "暂无日志"
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (latest == null) colors.muted else colors.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "↑",
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondary,
        )
    }

    // 展开的 BottomSheet
    if (expanded) {
        ModalBottomSheet(
            onDismissRequest = { expanded = false },
            sheetState = rememberModalBottomSheetState(),
            containerColor = colors.background,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "诊断日志",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCopy) {
                        Text("复制", color = colors.onBackground)
                    }
                    TextButton(onClick = onClear) {
                        Text("清空", color = colors.onBackground)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.divider),
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (logs.isEmpty()) {
                    Text(
                        text = "暂无日志",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        logs.takeLast(50).forEach { entry ->
                            val time = timeFormat.format(Date(entry.timestamp))
                            val color = when (entry.level) {
                                com.nua.campusauth.data.model.LogLevel.SUCCESS -> colors.statusSuccess
                                com.nua.campusauth.data.model.LogLevel.ERROR -> colors.statusError
                                else -> colors.secondary
                            }
                            Text(
                                text = "$time  ${entry.action}  ${entry.message}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = color,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}
