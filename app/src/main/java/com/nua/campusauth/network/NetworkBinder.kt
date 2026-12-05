package com.nua.campusauth.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.Build
import java.net.Inet4Address

/**
 * 网卡绑定、IPv4 提取与零权限网络状态辅助工具。
 */
object NetworkBinder {

    /**
     * 遍历当前所有网络，找到 Wi-Fi 对应的 Network 对象。
     */
    fun getWifiNetwork(context: Context): Network? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        return cm.allNetworks.firstOrNull { network ->
            cm.getNetworkCapabilities(network)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    /**
     * 从 LinkProperties 提取 IPv4，排除回环地址与 link-local（169.254.x.x）。
     */
    fun getIpv4(context: Context, network: Network): String? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val props: LinkProperties = cm.getLinkProperties(network) ?: return null
        return props.linkAddresses
            .map { it.address }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?.hostAddress
    }

    /**
     * 尝试从 TransportInfo 读取当前 Wi-Fi SSID（零定位权限，系统屏蔽时安全返回 null）。
     */
    fun getWifiSsid(context: Context, network: Network?): String? {
        if (network == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val info = cm.getNetworkCapabilities(network)?.transportInfo as? WifiInfo ?: return null
        val raw = info.ssid?.trim()?.removeSurrounding("\"") ?: return null
        if (raw.isBlank() || raw.equals("<unknown ssid>", ignoreCase = true) || raw == "0x") {
            return null
        }
        return raw
    }

    /**
     * 检测当前是否有 VPN 网络（遍历所有网络，查 TRANSPORT_VPN 标记）。
     * 比 NetworkCallback 更可靠：无论 VPN App 何时连接都能检测到。
     */
    fun isVpnActive(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.allNetworks.any { network ->
            cm.getNetworkCapabilities(network)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }
}
