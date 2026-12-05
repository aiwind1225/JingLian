package com.nua.campusauth.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * 后台保活相关：状态检测 + 跳转 + 手动确认记录。
 *
 * 设计前提：**不依赖 Shizuku / root**，普通用户装上就能用。
 * 因此状态识别只做系统公开 API 能读到的两项（电池优化、通知权限），
 * 厂商私有开关（自启动 / 后台高耗电 / 锁定卡片）读不到，
 * 统一改为「手动确认」——用户自己打勾，勾选结果持久化，不再假装能自动识别。
 *
 * 跳转策略：按候选顺序逐个尝试直达；全部失败则退回本应用详情页，并明确告知用户需要手动找。
 */
object KeepAliveHelper {

    /** 跳转结果 */
    enum class JumpResult {
        /** 直达目标页，用户可直接操作 */
        DIRECT,

        /** 只能打开上级列表页或本应用详情页，需要用户自己找到本应用 */
        INDIRECT,

        /** 没有任何可跳的页面，只能按文字路径手动操作 */
        MANUAL_ONLY,
    }

    // ------------------------------------------------------------------
    // 状态检测（系统公开 API，普通应用可读）
    // ------------------------------------------------------------------

    /** 是否已忽略电池优化 */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean = try {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    } catch (_: Exception) {
        false
    }

    /** 通知权限是否已授予（Android 13+ 需要） */
    fun isNotificationGranted(context: Context): Boolean = try {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            true
        } else {
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    } catch (_: Exception) {
        false
    }

    // ------------------------------------------------------------------
    // 手动确认记录（厂商私有开关读不到，让用户自己打勾）
    // ------------------------------------------------------------------

    private const val PREFS_MANUAL = "keep_alive_manual"
    private const val KEY_PREFIX = "confirmed_"

    /** 某一项是否已被用户手动确认 */
    fun isManuallyConfirmed(context: Context, stepKey: String): Boolean = try {
        context.getSharedPreferences(PREFS_MANUAL, Context.MODE_PRIVATE)
            .getBoolean(KEY_PREFIX + stepKey, false)
    } catch (_: Exception) {
        false
    }

    /** 记录/取消用户的手动确认 */
    fun setManuallyConfirmed(context: Context, stepKey: String, confirmed: Boolean) {
        try {
            context.getSharedPreferences(PREFS_MANUAL, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PREFIX + stepKey, confirmed)
                .apply()
        } catch (_: Exception) {
            // 写不进去也不影响主流程
        }
    }

    // ------------------------------------------------------------------
    // 跳转
    // ------------------------------------------------------------------

    /**
     * 忽略电池优化。
     * 优先拉起「直接授权本应用」的系统弹窗（需要 manifest 里的
     * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS 权限）；
     * 失败则退到电池优化列表页，再失败退到本应用详情页。
     */
    fun openBatteryOptimization(context: Context): JumpResult {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${context.packageName}"))
        if (start(context, direct)) return JumpResult.DIRECT

        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        if (start(context, list)) return JumpResult.INDIRECT

        return if (openAppDetails(context)) JumpResult.INDIRECT else JumpResult.MANUAL_ONLY
    }

    /** 打开本应用的通知设置页 */
    fun openNotificationSettings(context: Context): JumpResult {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        if (start(context, intent)) return JumpResult.DIRECT
        return if (openAppDetails(context)) JumpResult.INDIRECT else JumpResult.MANUAL_ONLY
    }

    /**
     * 尝试直达厂商「自启动管理」页。
     * 先试当前品牌的候选，再试通用厂商候选（覆盖三星/华硕/乐视/诺基亚等未单独建模的品牌），
     * 全部不可用时退回本应用详情页。
     */
    fun openAutoStart(context: Context): JumpResult {
        val candidates = autoStartComponents(BrandDetector.brand) + genericVendorComponents
        for (component in candidates) {
            val intent = Intent().setComponent(component)
            if (start(context, intent)) return JumpResult.DIRECT
        }
        return if (openAppDetails(context)) JumpResult.INDIRECT else JumpResult.MANUAL_ONLY
    }

    /** 打开本应用详情页（通用兜底入口） */
    fun openAppDetails(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:${context.packageName}"))
        return start(context, intent)
    }

    // ------------------------------------------------------------------
    // 内部实现
    // ------------------------------------------------------------------

    /** 尝试启动；失败一律返回 false，绝不抛异常 */
    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        // ActivityNotFoundException / SecurityException / 厂商拦截等，都当作"这条路走不通"
        false
    }

    /** 各品牌自启动管理页候选（按命中可能性排序） */
    private fun autoStartComponents(brand: PhoneBrand): List<ComponentName> = when (brand) {
        PhoneBrand.VIVO -> listOf(
            // 实测在 vivo V2548A / OriginOS 上可直达
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity"),
        )

        PhoneBrand.HUAWEI -> listOf(
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.optimize.process.ProtectActivity"),
        )

        PhoneBrand.XIAOMI -> listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.xiaomi.mipicks", "com.xiaomi.mipicks.ui.autostart.AutoStartManagementActivity"),
        )

        PhoneBrand.OPPO -> listOf(
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
        )

        PhoneBrand.OTHER -> emptyList()
    }

    /**
     * 通用厂商候选：BrandDetector 未单独建模的品牌（三星 / 华硕 / 乐视 / 诺基亚等）也能试一把。
     * 这些组件在别的机器上不存在，startActivity 会直接失败，不影响当前品牌的结果。
     */
    private val genericVendorComponents: List<ComponentName> = listOf(
        // 三星
        ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
        ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
        ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.usage.CheckableAppListActivity"),
        // 华硕
        ComponentName("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
        ComponentName("com.asus.mobilemanager", "com.asus.mobilemanager.powersaver.PowerSaverSettings"),
        // 乐视
        ComponentName("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity"),
        // 诺基亚
        ComponentName("com.evenwell.powersaving.g3", "com.evenwell.powersaving.g3.exception.PowerSaverExceptionActivity"),
    )
}
