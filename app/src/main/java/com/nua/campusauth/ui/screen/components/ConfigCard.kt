package com.nua.campusauth.ui.screen.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nua.campusauth.ui.theme.CampusColors
import com.nua.campusauth.ui.theme.CampusTheme

/**
 * 账号配置区（去卡片化）：
 * 已配置时折叠为单行摘要（学号 + 右侧「修改」），点修改展开填写。
 * 高级网关与多校配置收进二级设置页（由 HomeScreen 的设置图标进入）。
 */
@Composable
fun ConfigCard(
    account: String,
    carrier: String,
    password: String,
    onAccountChange: (String) -> Unit,
    onCarrierChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSave: () -> Unit,
    // 首次引导完成后强制展开，引导用户完成首次认证测试
    forceExpand: Boolean = false,
) {
    val colors = CampusTheme.colors
    // 不把 forceExpand 作为 remember 的 key，避免输入首字符时 forceExpand 从 true 变 false 导致编辑区自动收起
    var editing by remember { mutableStateOf(account.isBlank() || forceExpand) }
    var passwordVisible by remember { mutableStateOf(false) }

    LaunchedEffect(forceExpand) {
        if (forceExpand) editing = true
    }

    if (!editing && account.isNotBlank()) {
        // 折叠单行摘要：认证账号 + 大字内容 + 右侧「修改」
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "认证账号",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.secondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (carrier.isNotBlank()) "$account · @$carrier" else account,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onBackground,
                )
            }
            Text(
                text = "修改",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onBackground,
                modifier = Modifier.clickable { editing = true },
            )
        }
    } else {
        // 展开填写
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "账号配置",
                style = MaterialTheme.typography.titleSmall,
                color = colors.secondary,
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = account,
                onValueChange = onAccountChange,
                label = { Text("学号") },
                singleLine = true,
                // 学号支持字母开头（如 B...），改用 Ascii 键盘
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                colors = outlineFieldColors(colors),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = carrier,
                onValueChange = onCarrierChange,
                label = { Text("运营商后缀（留空不启用）") },
                singleLine = true,
                colors = outlineFieldColors(colors),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                label = { Text("密码") },
                singleLine = true,
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = outlineFieldColors(colors),
                trailingIcon = {
                    TextButton(onClick = { passwordVisible = !passwordVisible }) {
                        Text(if (passwordVisible) "隐藏" else "显示", color = colors.secondary)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    onClick = {
                        onSave()
                        editing = false
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("保存", color = colors.onBackground)
                }
                if (account.isNotBlank()) {
                    TextButton(onClick = { editing = false }) {
                        Text("取消", color = colors.secondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun outlineFieldColors(colors: CampusColors) =
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.onBackground,
        unfocusedTextColor = colors.onBackground,
        focusedBorderColor = colors.onBackground,
        unfocusedBorderColor = colors.divider,
        focusedLabelColor = colors.secondary,
        unfocusedLabelColor = colors.secondary,
        cursorColor = colors.onBackground,
    )
