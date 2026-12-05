package com.nua.campusauth.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address

/**
 * 网卡绑定与 IPv4 提取工具。
 * 负责从系统拿到 Wi-Fi 对应的 Network 对象，以及从链路属性里提取本机内网 IPv4。
 */
object NetworkBinder {

    /**
     * 遍历当前所有网络，找到 Wi-Fi 对应的 Network 对象。
     * Phase 2 用此方式；Phase 3 起改由前台服务的 NetworkCallback 提供。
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
