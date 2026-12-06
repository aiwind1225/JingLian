package com.nua.campusauth.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nua.campusauth.data.profile.AuthProtocol
import com.nua.campusauth.data.profile.IspOption
import com.nua.campusauth.data.profile.SchoolProfile
import com.nua.campusauth.data.profile.SchoolProfiles
import com.nua.campusauth.ui.theme.CampusColors
import com.nua.campusauth.ui.theme.CampusTheme

/**
 * 账号配置区（去卡片化）：
 * - 已配置时折叠为单行摘要（学号 · @后缀，无后缀时仅显示学号 + 右侧「修改」）。
 * - 编辑态支持选择运营商预设（中国电信 / 中国移动 / 中国联通 / 校园网无后缀）与折叠的自定义后缀。
 */
@Composable
fun ConfigCard(
    schoolId: String,
    onSchoolChange: (String) -> Unit,
    campusSsid: String,
    onCampusSsidChange: (String) -> Unit,
    account: String,
    carrier: String,
    password: String,
    onAccountChange: (String) -> Unit,
    onCarrierChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSave: () -> Unit,
    // 首次引导完成后强制展开，引导用户完成首次认证测试
    forceExpand: Boolean = false,
    onOpenProtocolProbe: () -> Unit = {},
) {
    val colors = CampusTheme.colors
    val profile = SchoolProfiles.byId(schoolId)
    // 不把 forceExpand 作为 remember 的 key，避免输入首字符时 forceExpand 从 true 变 false 导致编辑区自动收起
    var editing by remember { mutableStateOf(account.isBlank() || forceExpand) }
    var passwordVisible by remember { mutableStateOf(false) }

    val matchedPreset = profile.matchIspByCarrier(carrier)
    var customExpanded by remember(schoolId) { mutableStateOf(matchedPreset == null) }

    LaunchedEffect(forceExpand) {
        if (forceExpand) editing = true
    }

    if (!editing && account.isNotBlank()) {
        // 折叠单行摘要：认证账号 · 校名简称 + 大字内容 + 右侧「修改」
        val suffix = SchoolProfiles.normalizeSuffix(carrier)
        val displayAccount = if (suffix.isNotEmpty()) "$account · $suffix" else account
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "认证账号 · ${profile.shortName}",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.secondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = displayAccount,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onBackground,
                )
            }
            Text(
                text = "修改",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onBackground,
                modifier = Modifier.clickable {
                    customExpanded = profile.matchIspByCarrier(carrier) == null
                    editing = true
                },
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
            Spacer(modifier = Modifier.height(10.dp))

            // 学校选择（极简黑白 2 列单选）
            Text(
                text = "学校",
                style = MaterialTheme.typography.titleSmall,
                color = colors.secondary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            SchoolProfiles.all.chunked(2).forEachIndexed { rowIdx, rowSchools ->
                if (rowIdx > 0) Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rowSchools.forEach { item ->
                        SchoolOptionChip(
                            profile = item,
                            selected = item.schoolId == profile.schoolId,
                            onClick = { onSchoolChange(item.schoolId) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowSchools.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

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
            Spacer(modifier = Modifier.height(14.dp))

            // 运营商选择（极简黑白 2x2 单选 + 可折叠自定义后缀）
            Text(
                text = "运营商",
                style = MaterialTheme.typography.titleSmall,
                color = colors.secondary,
            )
            Spacer(modifier = Modifier.height(8.dp))

            val options = profile.ispOptions
            options.chunked(2).forEachIndexed { rowIdx, rowItems ->
                if (rowIdx > 0) Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rowItems.forEach { option ->
                        val selected = !customExpanded && matchedPreset?.id == option.id
                        IspOptionChip(
                            option = option,
                            selected = selected,
                            onClick = {
                                customExpanded = false
                                onCarrierChange(option.suffix)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 可选折叠项：自定义后缀
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .border(
                        width = 1.dp,
                        color = if (customExpanded) colors.onBackground else colors.divider,
                        shape = RoundedCornerShape(6.dp),
                    )
                    .background(if (customExpanded) colors.onBackground else colors.background)
                    .clickable { customExpanded = !customExpanded }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(
                    text = "自定义后缀",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (customExpanded) colors.background else colors.secondary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (customExpanded) "收起" else "展开",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                    color = if (customExpanded) colors.background else colors.muted,
                )
            }

            if (customExpanded) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = carrier,
                    onValueChange = onCarrierChange,
                    label = { Text("自定义后缀（如 @ctcc，留空则无后缀）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    colors = outlineFieldColors(colors),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (profile.ssidPrefixes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                val prefixSample = profile.ssidPrefixes.first()
                OutlinedTextField(
                    value = campusSsid,
                    onValueChange = onCampusSsidChange,
                    label = { Text("宿舍 Wi-Fi 名称（选填，如 ${prefixSample}01-424）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    colors = outlineFieldColors(colors),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(4.dp))
                val builtInHint = profile.presetSsids.firstOrNull()?.let { "教学楼 $it 已内置；" } ?: ""
                Text(
                    text = "${builtInHint}留空也能自动识别附近已连过的 $prefixSample 宿舍网",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenProtocolProbe() }
                    .padding(vertical = 4.dp),
            ) {
                Text(
                    text = "找不到学校或连不上？适配其他学校 · 协议探测 →",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondary,
                )
            }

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
private fun SchoolOptionChip(
    profile: SchoolProfile,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CampusTheme.colors
    val protoLabel = if (profile.protocol == AuthProtocol.SRUN) "深澜 Srun" else "Dr.COM"
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .border(
                width = 1.dp,
                color = if (selected) colors.onBackground else colors.divider,
                shape = RoundedCornerShape(6.dp),
            )
            .background(if (selected) colors.onBackground else colors.background)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 9.dp),
    ) {
        Text(
            text = profile.schoolName,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) colors.background else colors.onBackground,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = protoLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = if (selected) colors.background else colors.muted,
            maxLines = 1,
        )
    }
}

@Composable
private fun IspOptionChip(
    option: IspOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CampusTheme.colors
    val suffixText = option.suffix.ifEmpty { "无后缀" }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .border(
                width = 1.dp,
                color = if (selected) colors.onBackground else colors.divider,
                shape = RoundedCornerShape(6.dp),
            )
            .background(if (selected) colors.onBackground else colors.background)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 9.dp),
    ) {
        Text(
            text = option.displayName,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) colors.background else colors.onBackground,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = suffixText,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = if (selected) colors.background else colors.muted,
            maxLines = 1,
        )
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
