package com.nua.campusauth.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import com.nua.campusauth.service.MonitorState
import moe.shizuku.server.IRemoteProcess
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Shizuku 辅助类：负责连接、授权检测、以及以 shell 方式执行系统命令。
 * 所有方法都做了降级保护——Shizuku 不可用时返回 false，绝不抛异常导致崩溃。
 */
object ShizukuHelper {

    /** Shizuku 是否运行（服务端存活） */
    fun isRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    /** Shizuku App（服务端）是否已安装 */
    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0) != null
    } catch (_: Exception) {
        false
    }

    /** 打开国内高速镜像（蓝奏云），自动复制提取码并提示 */
    fun openShizukuMirror(context: Context) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Shizuku提取码", SHIZUKU_MIRROR_PWD))
            android.widget.Toast.makeText(
                context,
                "已复制提取码 $SHIZUKU_MIRROR_PWD，正在打开蓝奏云",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        } catch (_: Exception) {
        }
        openUrl(context, SHIZUKU_MIRROR_URL)
    }

    /** 打开 Shizuku 下载页（官方，兜底） */
    fun openShizukuDownload(context: Context) {
        openUrl(context, SHIZUKU_DOWNLOAD_URL)
    }

    /** 打开 IzzyOnDroid 仓库的 Shizuku 页面（官方下载页列出的分发渠道，可直接下 APK） */
    fun openShizukuRepo(context: Context) {
        openUrl(context, SHIZUKU_REPO_URL)
    }

    private fun openUrl(context: Context, url: String) {
        try {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(url),
            )
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    /** 尝试打开 Shizuku App（已安装但未运行时引导用户手动启动） */
    fun openShizukuApp(context: Context) {
        try {
            val intent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            if (intent != null) {
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        } catch (_: Exception) {
        }
    }

    /** 本 App 是否已获得 Shizuku 授权 */
    fun hasPermission(): Boolean = try {
        isRunning() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    /** 发起授权请求（会弹出 Shizuku 授权框） */
    fun requestPermission() {
        try {
            if (isRunning() && !hasPermission()) {
                Shizuku.requestPermission(REQUEST_CODE)
            }
        } catch (_: Throwable) {
        }
    }

    /** 获取 Shizuku 服务接口 */
    private fun getService(): IShizukuService? = try {
        val binder: IBinder = Shizuku.getBinder() ?: return null
        IShizukuService.Stub.asInterface(binder)
    } catch (_: Throwable) {
        null
    }

    /**
     * 以 shell 方式执行命令（通过 Shizuku）。
     * @return 命令输出（合并 stdout+stderr）；失败返回 null
     */
    fun exec(command: String): String? {
        if (!hasPermission()) return null
        return try {
            val service = getService() ?: return null
            val process: IRemoteProcess = service.newProcess(
                arrayOf("/system/bin/sh", "-c", command),
                null,
                null,
            )
            val fd: ParcelFileDescriptor = process.inputStream
            val reader = BufferedReader(
                InputStreamReader(ParcelFileDescriptor.AutoCloseInputStream(fd))
            )
            val output = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                output.append(line).append('\n')
            }
            reader.close()
            process.destroy()
            output.toString().trim()
        } catch (e: RemoteException) {
            MonitorState.addLog("Shizuku 执行失败", e.message ?: "RemoteException")
            null
        } catch (e: Throwable) {
            MonitorState.addLog("Shizuku 执行失败", e.message ?: "未知错误")
            null
        }
    }

    /**
     * 设置 captive_portal_mode。
     * @param mode 0=屏蔽系统认证弹窗，1=系统默认
     * @return 是否真正生效
     *
     * 注意：必须写后读回校验。实测部分高版本 ROM（vivo OriginOS / Android 17）
     * 已移除该键或将其写保护，`settings put` 返回成功但值根本没写进去，
     * 不校验会导致「假成功」——日志显示已屏蔽，实际毫无作用。
     */
    fun setCaptivePortalMode(mode: Int): Boolean {
        exec("settings put global captive_portal_mode $mode")
        return getCaptivePortalMode() == mode
    }

    /** 读取当前 captive_portal_mode，-1 表示键不存在或读取失败 */
    fun getCaptivePortalMode(): Int {
        val result = exec("settings get global captive_portal_mode") ?: return -1
        return result.trim().toIntOrNull() ?: -1
    }

    /**
     * 当前系统是否支持通过 settings 修改 captive portal 行为。
     * 部分 ROM 上该键不存在（get 返回 null），此时无论如何 put 都无效。
     */
    fun isCaptivePortalControllable(): Boolean = getCaptivePortalMode() != -1

    /** 关闭 Wi-Fi（svc wifi disable） */
    fun disableWifi(): Boolean = exec("svc wifi disable") != null

    /** 开启 Wi-Fi（svc wifi enable） */
    fun enableWifi(): Boolean = exec("svc wifi enable") != null

    /** 查询 Wi-Fi 是否已启用（cmd wifi status 输出含 "Wifi is enabled"） */
    fun isWifiEnabled(): Boolean {
        // cmd wifi status 在多数厂商 ROM 上都可用，比 svc wifi status 更通用
        val out = exec("cmd wifi status") ?: return false
        if (out.contains("is enabled", ignoreCase = true)) return true
        // 兜底：读系统设置 wifi_on
        val wifiOn = exec("settings get global wifi_on") ?: return false
        return wifiOn.trim() == "1"
    }

    /**
     * 获取当前连接的 SSID。
     * 返回 null 表示未连接任何 Wi-Fi 或获取失败。
     */
    fun getCurrentSsid(): String? {
        // 优先用 cmd wifi status（输出 "Wifi is connected to \"SSID\""，唯一且准确），
        // 避免 dumpsys wifi 里扫描列表/已保存网络的多条 SSID 误匹配。
        val status = exec("cmd wifi status") ?: return null
        val mQuoted = Regex("""Wifi is connected to\s*"([^"]+)"""").find(status)
        if (mQuoted != null) {
            val ssid = mQuoted.groupValues[1].trim()
            if (ssid.isNotBlank() && !ssid.startsWith("<unknown", ignoreCase = true)) return ssid
        }
        val mPlain = Regex("""Wifi is connected to\s*(\S+)""").find(status)
        if (mPlain != null) {
            val ssid = mPlain.groupValues[1].trim().removeSurrounding("\"")
            if (ssid.isNotBlank() && !ssid.startsWith("<unknown", ignoreCase = true)) return ssid
        }
        // 兜底：dumpsys wifi 的 mWifiInfo 当前网络
        val out = exec("dumpsys wifi | grep -i \"mWifiInfo\"") ?: return null
        val regex = Regex("""SSID:\s*"?([^",\r\n]+)"?""")
        val match = regex.find(out) ?: return null
        val ssid = match.groupValues[1].trim().removeSurrounding("\"")
        return if (ssid.isBlank() || ssid.startsWith("<unknown", ignoreCase = true)) null else ssid
    }

    /** 连接指定 SSID（开放网络），解决系统不自动回连问题 */
    fun connectWifi(ssid: String): Boolean =
        exec("cmd wifi connect-network \"$ssid\" open") != null

    /** 是否为 vivo / iQOO 机型（走私有 vivoAutoLogin 开关屏蔽认证弹窗） */
    fun isVivoDevice(): Boolean =
        Build.MANUFACTURER.contains("vivo", ignoreCase = true) ||
            Build.BRAND.contains("vivo", ignoreCase = true) ||
            Build.MANUFACTURER.contains("iqoo", ignoreCase = true) ||
            Build.BRAND.contains("iqoo", ignoreCase = true)

    /**
     * vivo 私有接口：设置某个已保存网络的 vivoAutoLogin 值。
     * 0 = 关闭系统「认证弹窗自动拉起」（从源头屏蔽），2 = 默认（允许自动弹出）。
     * 通过 `service call wifi 236` 调用，返回 Parcel 第二个 int 为结果（1=true）。
     */
    fun setAutoLoginVariable(netId: Int, value: Int): Boolean {
        val out = exec("service call wifi 236 i32 $netId i32 $value") ?: return false
        return parseServiceCallInt(out) == 1
    }

    /** vivo 私有接口：读取某个已保存网络的 vivoAutoLogin 值，失败返回 -1 */
    fun getAutoLoginVariable(netId: Int): Int {
        val out = exec("service call wifi 237 i32 $netId") ?: return -1
        return parseServiceCallInt(out)
    }

    /** 从 `cmd wifi list-networks` 解析指定 SSID 对应的 Network Id（取首个匹配） */
    fun findNetworkId(ssid: String): Int? {
        val out = exec("cmd wifi list-networks") ?: return null
        for (line in out.lineSequence()) {
            if (!line.contains(ssid)) continue
            val m = Regex("""^\s*(\d+)\s+""").find(line) ?: continue
            return m.groupValues[1].toInt()
        }
        return null
    }

    /** 已保存 Wi-Fi 网络条目 */
    data class SavedWifiNetwork(
        val netId: Int,
        val ssid: String,
        val isOpen: Boolean,
    )

    /** 触发一次 Wi-Fi 扫描（供刚开 Wi-Fi 后快速发现附近宿舍/教学楼 AP） */
    fun startWifiScan(): Boolean = exec("cmd wifi start-scan") != null

    /**
     * 获取当前扫描到的周围可见 Wi-Fi SSID（按信号强弱降序去重，零定位权限）。
     */
    fun listVisibleSsids(): List<String> {
        val out = exec("cmd wifi list-scan-results") ?: return emptyList()
        val scanRegex = Regex("""^\s*[0-9a-fA-F:]{17}\s+\d+\s+(-?\d+)\s+[0-9.]+\s+(.+?)\s+\[.*$""")
        val hits = mutableListOf<Pair<Int, String>>()
        for (line in out.lineSequence()) {
            val m = scanRegex.find(line) ?: continue
            val rssi = m.groupValues[1].toIntOrNull() ?: -100
            val ssid = m.groupValues[2].trim().removeSurrounding("\"")
            if (ssid.isBlank() || ssid.startsWith("<unknown", ignoreCase = true)) continue
            hits.add(rssi to ssid)
        }
        return hits
            .sortedByDescending { it.first }
            .map { it.second }
            .distinct()
    }

    /**
     * 从 `cmd wifi list-networks` 查找匹配精确 SSID 列表或前缀列表（如 `CUZ-`）的
     * 所有已保存网络，包含其安全类型（open/owe 还是加密网络）。
     */
    fun listMatchingSavedNetworks(
        exactSsids: List<String>,
        prefixes: List<String>,
    ): List<SavedWifiNetwork> {
        val out = exec("cmd wifi list-networks") ?: return emptyList()
        val results = linkedMapOf<String, SavedWifiNetwork>()
        val lineRegex = Regex("""^\s*(\d+)\s+(.+?)\s{2,}(\S+)\s*$""")
        for (line in out.lineSequence()) {
            val match = lineRegex.find(line)
            val netId: Int
            val ssid: String
            val sec: String
            if (match != null) {
                netId = match.groupValues[1].toIntOrNull() ?: continue
                ssid = match.groupValues[2].trim().removeSurrounding("\"")
                sec = match.groupValues[3].trim().lowercase()
            } else {
                val idMatch = Regex("""^\s*(\d+)\s+(\S+)(?:\s+(\S+))?""").find(line) ?: continue
                netId = idMatch.groupValues[1].toIntOrNull() ?: continue
                ssid = idMatch.groupValues[2].trim().removeSurrounding("\"")
                sec = idMatch.groupValues[3].trim().lowercase()
            }
            if (ssid.isEmpty()) continue
            val hitExact = exactSsids.any { it.equals(ssid, ignoreCase = true) }
            val hitPrefix = prefixes.any { p -> p.isNotBlank() && ssid.startsWith(p, ignoreCase = true) }
            if (!hitExact && !hitPrefix) continue

            val isOpen = sec.isEmpty() || sec == "open" || sec.startsWith("owe")
            val key = ssid.lowercase()
            val prev = results[key]
            // 若同 SSID 同时存在 open 与 owe/psk 条目，保留最保守信息（有 open 则视为开放认证网）
            if (prev == null || isOpen) {
                results[key] = SavedWifiNetwork(netId = netId, ssid = ssid, isOpen = isOpen)
            }
        }
        return results.values.toList()
    }

    /**
     * 从 `cmd wifi list-networks` 查找匹配精确 SSID 列表或前缀列表（如 `CUZ-`）的
     * 所有已保存网络，返回 `(networkId, ssid)` 列表。
     */
    fun findMatchingNetworkIds(
        exactSsids: List<String>,
        prefixes: List<String>,
    ): List<Pair<Int, String>> =
        listMatchingSavedNetworks(exactSsids, prefixes).map { it.netId to it.ssid }

    /**
     * 解析 `service call` 返回的 `Result: Parcel( 00000000 000000XX ... )`。
     * 第一个 8 位十六进制组是异常码（0=无异常），第二个是返回 int。
     */
    private fun parseServiceCallInt(out: String): Int {
        val m = Regex("""([0-9a-fA-F]{8})\s+([0-9a-fA-F]{8})""").find(out) ?: return -1
        if (m.groupValues[1].toLong(16) != 0L) return -1
        return m.groupValues[2].toLong(16).toInt()
    }

    private const val REQUEST_CODE = 1000
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val SHIZUKU_MIRROR_URL = "https://wwbfv.lanzouu.com/iYMVz4ile43a"
    private const val SHIZUKU_MIRROR_PWD = "1234"
    private const val SHIZUKU_DOWNLOAD_URL = "https://shizuku.rikka.app/zh-hans/download.html"
    private const val SHIZUKU_REPO_URL = "https://apt.izzysoft.de/fdroid/index/apk/moe.shizuku.privileged.api"
}
