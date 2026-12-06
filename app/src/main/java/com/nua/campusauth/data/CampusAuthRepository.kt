package com.nua.campusauth.data

import android.content.Context
import com.nua.campusauth.data.model.AuthConfig
import com.nua.campusauth.data.model.AuthResult
import com.nua.campusauth.data.profile.AuthProtocol
import com.nua.campusauth.data.profile.SchoolProfile
import com.nua.campusauth.data.profile.SchoolProfiles
import com.nua.campusauth.network.DrComClient
import com.nua.campusauth.network.NetworkBinder
import com.nua.campusauth.network.SrunClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 核心认证引擎。
 * - 强制把认证请求绑定在 Wi-Fi 网卡上（socketFactory），无需关闭移动数据。
 * - 动态提取本机 IPv4（LinkProperties 主路径 + Dr.COM 网关探测页兜底）。
 * - 按 [SchoolProfile.protocol] 自动路由到 Dr.COM 或深澜（Srun）协议客户端。
 */
class CampusAuthRepository(
    private val context: Context,
) {

    /** 日志回调：(动作, 详情) */
    fun interface LogCallback {
        fun onLog(action: String, message: String)
    }

    /**
     * 执行一次认证。返回结果含网关 msg 原文。
     * @param config 认证配置（账号/密码/网关/所属学校模板等）
     * @param log 日志回调
     */
    suspend fun authenticate(config: AuthConfig, log: LogCallback): AuthResult =
        withContext(Dispatchers.IO) {
            val profile = SchoolProfiles.byId(config.schoolId)

            // 1. 拿到 Wi-Fi 对应的 Network 对象，强制请求走 Wi-Fi 网卡
            val wifiNetwork = NetworkBinder.getWifiNetwork(context)
            if (wifiNetwork == null) {
                log.onLog("认证中止", "未检测到已连接的 Wi-Fi 网络")
                return@withContext AuthResult(false, "未检测到 Wi-Fi 网络")
            }

            // 用该 Network 的 socketFactory 构建 OkHttp，绕过系统默认路由（5G 抢占）
            // 超时收紧到 2 秒：抢占系统 captive portal 检测的场景下，快速重试兜底。
            val client = OkHttpClient.Builder()
                .socketFactory(wifiNetwork.socketFactory)
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .build()

            // 2. 提取本机 IPv4：LinkProperties 主路径
            var localIp = NetworkBinder.getIpv4(context, wifiNetwork)
            if (localIp != null) {
                log.onLog("获取 IP", "从链路属性获取到本机 IPv4：$localIp")
            } else if (profile.protocol == AuthProtocol.DRCOM_EPORTAL) {
                log.onLog("获取 IP", "链路属性未取到 IPv4，尝试网关页面兜底")
                localIp = fetchIpFromGateway(client, config, profile, log)
            }
            if (localIp == null) {
                log.onLog("认证中止", "无法获取本机 IPv4")
                return@withContext AuthResult(false, "无法获取本机 IPv4")
            }

            // 3. 按高校协议类型分派认证执行器
            if (profile.protocol == AuthProtocol.SRUN) {
                return@withContext SrunClient.authenticate(
                    client = client,
                    config = config,
                    localIp = localIp,
                    profile = profile,
                    log = log,
                )
            }

            authenticateDrCom(client, config, localIp, profile, log)
        }

    private suspend fun authenticateDrCom(
        client: OkHttpClient,
        config: AuthConfig,
        localIp: String,
        profile: SchoolProfile,
        log: LogCallback,
    ): AuthResult {
        // 通过 HttpUrl.Builder 严格 URL 编码拼装全部 Query 参数
        val url = DrComClient.buildLoginHttpUrl(config, localIp, profile)
        log.onLog("发送认证", "目标网关：${config.gatewayBase}")

        // 快速重试：凭证错误立即熔断，仅网络异常才重试
        // 退避序列 0 / 150 / 300 / 600 / 1000 ms，最坏情况 2 秒内打满 5 次
        val retryDelays = longArrayOf(0L, 150L, 300L, 600L, 1000L)
        var lastNetworkError: String? = null
        for (attempt in retryDelays.indices) {
            if (attempt > 0) {
                log.onLog("快速重试", "第 ${attempt + 1} 次尝试")
                delay(retryDelays[attempt])
            }
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Referer", config.referer.ifBlank { profile.referer })
                    .get()
                    .build()
                val response = client.newCall(request).execute()
                val body = response.body?.string().orEmpty()
                response.close()

                log.onLog("网关响应", body.take(200))
                val result = DrComClient.parseJsonp(body, profile)

                when {
                    result.credentialError -> {
                        // 凭证错误：立即停止，禁止重试，防止 LDAP 锁号
                        log.onLog("凭证错误·已停止", result.message)
                        return result
                    }
                    result.success -> {
                        log.onLog("认证成功", result.displayMessage)
                        return result
                    }
                    else -> {
                        // 其他业务失败（result=0 但非凭证错误），也不重试
                        log.onLog("认证失败", result.message)
                        return result
                    }
                }
            } catch (e: IOException) {
                lastNetworkError = e.message ?: "网络异常"
                log.onLog("网络异常", "第 ${attempt + 1} 次：$lastNetworkError")
            }
        }

        return AuthResult(false, "网络异常（已重试）：$lastNetworkError")
    }

    /**
     * 兜底：从网关探测页（默认 /a79.htm）提取 v46ip='10.x.x.x'。
     * 未认证时该请求会被 302 到 a79.htm，HTML 源码里含本机 IP。
     */
    private fun fetchIpFromGateway(
        client: OkHttpClient,
        config: AuthConfig,
        profile: SchoolProfile,
        log: LogCallback,
    ): String? {
        return try {
            val path = profile.probePath.let { if (it.startsWith("/")) it else "/$it" }
            val probeUrl = "http://${config.gatewayHost}$path"
            val request = Request.Builder()
                .url(probeUrl)
                .header("Referer", config.referer.ifBlank { profile.referer })
                .get()
                .build()
            val response = client.newCall(request).execute()
            val html = response.body?.string().orEmpty()
            response.close()

            // 匹配 v46ip='10.x.x.x'（单引号/双引号/无引号都兼容）
            val regex = Regex("""v46ip\s*=\s*['"]?([\d.]+)['"]?""")
            val ip = regex.find(html)?.groupValues?.get(1)
            if (ip != null) {
                log.onLog("IP 兜底成功", "从网关页面提取到：$ip")
            } else {
                log.onLog("IP 兜底失败", "网关页面未找到 v46ip 字段")
            }
            ip
        } catch (e: Exception) {
            log.onLog("IP 兜底异常", e.message ?: "未知错误")
            null
        }
    }
}
