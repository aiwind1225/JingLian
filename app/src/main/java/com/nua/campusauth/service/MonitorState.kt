package com.nua.campusauth.service

import android.content.Context
import com.nua.campusauth.data.model.LogEntry
import com.nua.campusauth.data.model.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 前台服务与 UI 共享的状态持有者（单例）。
 * 服务向这里写入网络状态、认证状态、日志；UI 从这里读取展示。
 */
object MonitorState {

    /** 当前网络状态文字，如 "运行中" / "已认证 10.x.x.x" */
    private val _status = MutableStateFlow("未启动")
    val status: StateFlow<String> = _status.asStateFlow()

    /** 本机内网 IPv4 */
    private val _localIp = MutableStateFlow<String?>(null)
    val localIp: StateFlow<String?> = _localIp.asStateFlow()

    /** 当前已连接的真实 Wi-Fi SSID（无定位权限无法获取时为 null） */
    private val _connectedSsid = MutableStateFlow<String?>(null)
    val connectedSsid: StateFlow<String?> = _connectedSsid.asStateFlow()

    /** 服务是否正在运行 */
    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    /** 日志列表 */
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    fun setStatus(text: String) { _status.value = text }

    fun setLocalIp(ip: String?) { _localIp.value = ip }

    fun setConnectedSsid(ssid: String?) { _connectedSsid.value = ssid }

    fun setServiceRunning(running: Boolean) { _serviceRunning.value = running }

    fun addLog(action: String, message: String, level: LogLevel = LogLevel.INFO) {
        _logs.value = (_logs.value + LogEntry(
            timestamp = System.currentTimeMillis(),
            action = action,
            message = message,
            level = level,
        )).takeLast(100)
    }

    fun clearLogs() { _logs.value = emptyList() }

    fun copyLogs(): String = _logs.value.takeLast(20).joinToString("\n") {
        "${it.timestamp}  ${it.action}  ${it.message}"
    }
}
