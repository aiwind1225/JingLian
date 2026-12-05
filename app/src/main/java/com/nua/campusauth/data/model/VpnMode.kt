package com.nua.campusauth.data.model

/**
 * VPN 联动的执行方式（二选一）。
 *
 * - [NOTIFY] 提醒模式：不依赖 Shizuku，只发通知提醒用户手动开关 Wi-Fi。
 * - [AUTO] 自动模式：需要 Shizuku 运行且已授权，静默执行 svc wifi disable/enable 并回连。
 *
 * 注意：这是「用户偏好」，实际生效模式还要看无感增强是否可用（见 MonitorForegroundService）。
 */
enum class VpnMode {
    NOTIFY,
    AUTO;

    companion object {
        fun fromName(name: String?): VpnMode =
            entries.firstOrNull { it.name == name } ?: NOTIFY
    }
}
