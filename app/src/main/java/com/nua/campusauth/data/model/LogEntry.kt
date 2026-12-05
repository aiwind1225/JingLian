package com.nua.campusauth.data.model

/**
 * 一条运行日志。
 * @param timestamp 时间戳（毫秒）
 * @param action 动作描述
 * @param message 详细信息（如网关返回 msg）
 * @param level 级别：INFO / SUCCESS / ERROR
 */
data class LogEntry(
    val timestamp: Long,
    val action: String,
    val message: String,
    val level: LogLevel = LogLevel.INFO,
)

enum class LogLevel { INFO, SUCCESS, ERROR }
