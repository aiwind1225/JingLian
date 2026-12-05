package com.nua.campusauth.util

import android.os.Build

/**
 * 手机品牌识别：用于「后台保活向导」只展示当前品牌的精确路径，避免信息干扰。
 *
 * 判定顺序：先看 BRAND（厂商子品牌更准，如 iQOO / Redmi / 荣耀），
 * 再看 MANUFACTURER。
 */
enum class PhoneBrand(val displayName: String) {
    VIVO("vivo / iQOO（OriginOS）"),
    HUAWEI("华为 / 荣耀（HarmonyOS / MagicOS）"),
    XIAOMI("小米 / Redmi（HyperOS / MIUI）"),
    OPPO("OPPO / 一加 / 真我（ColorOS）"),
    OTHER("原生 Android / 其他品牌"),
}

object BrandDetector {

    val brand: PhoneBrand by lazy { detect() }

    private fun detect(): PhoneBrand {
        val brand = Build.BRAND.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()

        fun matches(vararg keys: String) =
            keys.any { brand.contains(it) || manufacturer.contains(it) }

        return when {
            matches("vivo", "iqoo") -> PhoneBrand.VIVO
            matches("huawei", "honor", "hihonor") -> PhoneBrand.HUAWEI
            matches("xiaomi", "redmi", "miui", "poco") -> PhoneBrand.XIAOMI
            matches("oppo", "oneplus", "realme") -> PhoneBrand.OPPO
            else -> PhoneBrand.OTHER
        }
    }

    /** 便于日志/界面展示的原始标识 */
    fun rawInfo(): String = "${Build.MANUFACTURER} / ${Build.BRAND}"
}
