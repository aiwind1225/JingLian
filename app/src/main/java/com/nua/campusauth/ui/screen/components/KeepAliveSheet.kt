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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nua.campusauth.ui.theme.CampusTheme
import com.nua.campusauth.util.BrandDetector
import com.nua.campusauth.util.KeepAliveHelper
import com.nua.campusauth.util.PhoneBrand

/**
 * 分品牌自适应「后台保活向导」（BottomSheet）。
 *
 * 每一项都有自己的跳转目标，不再共用同一个入口：
 * - 能直达的（电池优化 / 通知 / 厂商自启动页）→ 点「去设置」直达
 * - 只能到上级页面的（后台高耗电 / 省电策略等）→ 打开本应用详情页，并提示按路径找
 * - 完全跳不了的（锁定后台卡片等）→ 不给按钮，直接给手动路径
 *
 * 状态显示分两种，诚实区分：
 * - 系统可读（电池优化 / 通知）→ 自动检测，返回页面时自动刷新
 * - 厂商私有开关（自启动 / 后台高耗电 / 锁定卡片）→ 系统不开放读取，改为用户手动打勾确认，
 *   结果持久化，下次打开还在。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeepAliveSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    batteryIgnored: Boolean,
    notificationGranted: Boolean,
    onRefresh: () -> Unit,
    onFallbackShown: () -> Unit,
) {
    if (!show) return
    val colors = CampusTheme.colors
    val context = LocalContext.current
    val brand = BrandDetector.brand

    val steps = remember(brand) { buildSteps(brand) }

    // 手动确认状态（厂商私有开关读不到，只能记住用户自己的勾选）
    val manualConfirmed = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(steps) {
        steps.forEach { step ->
            if (step.detect == StepDetect.SELF_REPORT) {
                manualConfirmed[step.key] = KeepAliveHelper.isManuallyConfirmed(context, step.key)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = colors.background,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "后台保活配置",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "当前机型：${brand.displayName}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "识别自 ${BrandDetector.rawInfo()}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )

            Spacer(modifier = Modifier.height(20.dp))

            steps.forEachIndexed { index, step ->
                if (index > 0) DividerLine()

                val autoDone = when (step.action) {
                    StepAction.BATTERY -> batteryIgnored
                    StepAction.NOTIFICATION -> notificationGranted
                    else -> false
                }
                val selfDone = manualConfirmed[step.key] == true
                val done = if (step.detect == StepDetect.AUTO) autoDone else selfDone

                StepRow(
                    step = step,
                    done = done,
                    onAction = {
                        val result = when (step.action) {
                            StepAction.BATTERY -> KeepAliveHelper.openBatteryOptimization(context)
                            StepAction.NOTIFICATION -> KeepAliveHelper.openNotificationSettings(context)
                            StepAction.AUTO_START -> KeepAliveHelper.openAutoStart(context)
                            StepAction.APP_DETAILS ->
                                if (KeepAliveHelper.openAppDetails(context)) {
                                    KeepAliveHelper.JumpResult.INDIRECT
                                } else {
                                    KeepAliveHelper.JumpResult.MANUAL_ONLY
                                }
                            StepAction.MANUAL -> KeepAliveHelper.JumpResult.MANUAL_ONLY
                        }
                        if (result == KeepAliveHelper.JumpResult.INDIRECT) {
                            onFallbackShown()
                        }
                        onRefresh()
                    },
                    onToggleConfirm = {
                        val next = !(manualConfirmed[step.key] == true)
                        manualConfirmed[step.key] = next
                        KeepAliveHelper.setManuallyConfirmed(context, step.key, next)
                    },
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 手动路径提示：每一项都给出精确文字路径，跳转失败时照着做即可
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                    .padding(14.dp),
            ) {
                Column {
                    Text(
                        text = "手动路径",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onBackground,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    steps.forEach { step ->
                        Text(
                            text = "· ${step.title}：${step.manual}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    Text(
                        text = "「去设置」未能直达时，会自动打开本应用详情页，按上面路径手动开启即可。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

/** 单步：状态指示 + 标题 + 说明 + 动作 */
@Composable
private fun StepRow(
    step: KeepAliveStep,
    done: Boolean,
    onAction: () -> Unit,
    onToggleConfirm: () -> Unit,
) {
    val colors = CampusTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        // 状态指示：● 已完成（实心）/ ○ 待设置（描边）
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .then(
                    if (done) {
                        Modifier.background(colors.onBackground)
                    } else {
                        Modifier.border(1.dp, colors.secondary, CircleShape)
                    },
                ),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onBackground,
                    // 标题过长时自己换行，把状态文字挤成两行很难看
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = statusText(step, done),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (done) colors.secondary else colors.muted,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = step.desc,
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondary,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))

        when {
            // 完全跳不了的项：不给按钮，避免"点了没反应"
            step.action == StepAction.MANUAL -> Text(
                text = "需手动",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )

            // 已完成且系统能自动检测：按钮置灰不可点（没必要再进设置）
            done && step.detect == StepDetect.AUTO -> Text(
                text = "去设置 →",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )

            else -> Text(
                text = "去设置 →",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onBackground,
                modifier = Modifier.clickable { onAction() },
            )
        }
    }

    // 厂商私有开关：系统读不到状态，给一个用户自己打勾的入口
    if (step.detect == StepDetect.SELF_REPORT) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleConfirm() }
                .padding(start = 24.dp, top = 2.dp, bottom = 2.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .border(1.dp, colors.onBackground, RoundedCornerShape(3.dp))
                    .then(
                        if (done) Modifier.background(colors.onBackground) else Modifier,
                    ),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (done) "已确认设置完成（点击取消）" else "我已设置完成（系统无法自动识别）",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
            )
        }
    }
}

private fun statusText(step: KeepAliveStep, done: Boolean): String = when {
    done && step.detect == StepDetect.AUTO -> "已完成"
    done -> "已确认"
    step.detect == StepDetect.AUTO -> "待设置"
    else -> "待确认"
}

@Composable
private fun DividerLine() {
    val colors = CampusTheme.colors
    Spacer(modifier = Modifier.height(14.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(colors.divider),
    )
    Spacer(modifier = Modifier.height(14.dp))
}

// ------------------------------------------------------------------
// 步骤定义
// ------------------------------------------------------------------

/** 跳转动作类型 */
private enum class StepAction {
    /** 系统电池优化授权 */
    BATTERY,

    /** 本应用通知设置页 */
    NOTIFICATION,

    /** 厂商自启动管理页 */
    AUTO_START,

    /** 只能打开本应用详情页 */
    APP_DETAILS,

    /** 无法跳转，只能手动 */
    MANUAL,
}

/** 状态识别方式 */
private enum class StepDetect {
    /** 系统公开 API 可读，自动检测 */
    AUTO,

    /** 厂商私有开关读不到，由用户手动确认 */
    SELF_REPORT,
}

private data class KeepAliveStep(
    val key: String,
    val title: String,
    val desc: String,
    val manual: String,
    val action: StepAction,
    val detect: StepDetect,
)

/** 通用项 + 当前品牌的专属项 */
private fun buildSteps(brand: PhoneBrand): List<KeepAliveStep> = listOf(
    KeepAliveStep(
        key = "battery",
        title = "忽略电池优化",
        desc = "系统通用项，所有品牌都需要",
        manual = "设置 → 应用 → 本应用 → 电池 → 允许后台高耗电 / 无限制",
        action = StepAction.BATTERY,
        detect = StepDetect.AUTO,
    ),
    KeepAliveStep(
        key = "notification",
        title = "允许通知",
        desc = "前台服务常驻需要，关闭后可能无法自动认证",
        manual = "设置 → 通知与状态栏 → 本应用 → 允许通知",
        action = StepAction.NOTIFICATION,
        detect = StepDetect.AUTO,
    ),
) + brandSteps(brand)

private fun brandSteps(brand: PhoneBrand): List<KeepAliveStep> = when (brand) {
    PhoneBrand.VIVO -> listOf(
        KeepAliveStep(
            key = "vivo_autostart",
            title = "开启自启动",
            desc = "允许本应用开机自启",
            manual = "设置 → 应用与权限 → 权限管理 → 自启动 → 找到本应用开启",
            action = StepAction.AUTO_START,
            detect = StepDetect.SELF_REPORT,
        ),
        KeepAliveStep(
            key = "vivo_high_power",
            title = "电池设为允许高耗电",
            desc = "关闭省电限制，避免后台被冻结",
            manual = "设置 → 电池 → 后台高耗电 → 允许本应用后台高耗电",
            action = StepAction.APP_DETAILS,
            detect = StepDetect.SELF_REPORT,
        ),
        KeepAliveStep(
            key = "vivo_lock_card",
            title = "锁定后台卡片",
            desc = "防止划掉后台时被清理",
            manual = "多任务界面 → 下拉本应用卡片 → 点击锁定图标",
            action = StepAction.MANUAL,
            detect = StepDetect.SELF_REPORT,
        ),
    )

    PhoneBrand.HUAWEI -> listOf(
        KeepAliveStep(
            key = "huawei_autostart",
            title = "关闭自动管理",
            desc = "应用启动管理里改为手动",
            manual = "设置 → 应用 → 应用启动管理 → 找到本应用 → 关闭「自动管理」",
            action = StepAction.AUTO_START,
            detect = StepDetect.SELF_REPORT,
        ),
        KeepAliveStep(
            key = "huawei_three_switches",
            title = "手动全开三项",
            desc = "允许自启动 / 允许关联启动 / 允许后台活动",
            manual = "同一页面把「允许自启动」「允许关联启动」「允许后台活动」三个开关全部打开",
            action = StepAction.AUTO_START,
            detect = StepDetect.SELF_REPORT,
        ),
        KeepAliveStep(
            key = "huawei_wlan_plus",
            title = "建议关闭 WLAN+",
            desc = "避免 Wi-Fi 与移动数据频繁切换导致断网",
            manual = "设置 → 移动网络 → 移动数据 → 关闭「WLAN+」",
            action = StepAction.MANUAL,
            detect = StepDetect.SELF_REPORT,
        ),
    )

    PhoneBrand.XIAOMI -> listOf(
        KeepAliveStep(
            key = "xiaomi_power_policy",
            title = "省电策略设为无限制",
            desc = "避免后台被系统冻结",
            manual = "设置 → 应用设置 → 应用管理 → 本应用 → 省电策略 → 无限制",
            action = StepAction.APP_DETAILS,
            detect = StepDetect.SELF_REPORT,
        ),
        KeepAliveStep(
            key = "xiaomi_autostart",
            title = "开启自启动",
            desc = "允许本应用开机自启",
            manual = "设置 → 应用设置 → 应用管理 → 本应用 → 自启动 → 开启",
            action = StepAction.AUTO_START,
            detect = StepDetect.SELF_REPORT,
        ),
    )

    PhoneBrand.OPPO -> listOf(
        KeepAliveStep(
            key = "oppo_background",
            title = "允许完全后台行为",
            desc = "耗电管理里放开后台限制",
            manual = "设置 → 电池 → 耗电管理 → 本应用 → 允许完全后台行为",
            action = StepAction.APP_DETAILS,
            detect = StepDetect.SELF_REPORT,
        ),
        KeepAliveStep(
            key = "oppo_autostart",
            title = "允许自启动",
            desc = "允许本应用开机自启",
            manual = "设置 → 应用管理 → 自启动 → 找到本应用开启",
            action = StepAction.AUTO_START,
            detect = StepDetect.SELF_REPORT,
        ),
    )

    PhoneBrand.OTHER -> listOf(
        KeepAliveStep(
            key = "other_background",
            title = "允许后台运行",
            desc = "在系统应用设置里放开后台限制",
            manual = "设置 → 应用 → 本应用 → 电池 → 允许后台活动（不同机型名称略有差异）",
            action = StepAction.APP_DETAILS,
            detect = StepDetect.SELF_REPORT,
        ),
    )
}
