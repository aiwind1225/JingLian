package com.nua.campusauth.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 守护广播接收器：负责在系统事件发生时把前台服务重新拉起。
 *
 * 监听开机完成事件（BOOT_COMPLETED / LOCKED_BOOT_COMPLETED / QUICKBOOT_POWERON），
 * 设备重启后自动恢复监听。
 *
 * 这是解决"App 进程被杀后服务不再工作"的关键一环。配合前台服务的
 * START_STICKY + 用户白名单（自启动/后台运行/忽略电池优化）实现服务自愈。
 */
class ServiceGuardReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isBoot = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON"

        if (!isBoot) return

        // 只有用户开启了自动认证才需要拉起服务
        val settings = (context.applicationContext as com.nua.campusauth.CampusAuthApp)
            .settingsStore.load()
        if (!settings.autoAuthEnabled) return

        MonitorState.addLog("开机自启", "系统启动完成，恢复自动认证服务")
        MonitorForegroundService.start(context)
    }
}
