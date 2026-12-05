package com.nua.campusauth.data.model

import com.nua.campusauth.data.profile.SchoolProfiles

/**
 * 认证结果。
 * @param success 是否认证成功（result == 1，或设备已在线）
 * @param message 网关返回的 msg 原文
 * @param retCode 网关返回的 ret_code，0 表示正常
 * @param alreadyOnline 是否属于「设备已在线」等价成功状态
 * @param credentialError 是否为凭证错误（密码/账号错误），此类错误禁止自动重试
 */
data class AuthResult(
    val success: Boolean,
    val message: String,
    val retCode: Int = 0,
    val alreadyOnline: Boolean = SchoolProfiles.default.alreadyOnlineKeywords.any { message.contains(it) },
    val credentialError: Boolean = !success && (
        SchoolProfiles.default.credentialErrorKeywords.any { message.contains(it) } ||
            retCode in SchoolProfiles.default.credentialErrorRetCodes
        ),
) {
    /**
     * 展示用文案：网关「已在线」类提示（如"校园网报错：终端IP已在线！"）统一清洗为
     * 「终端已在线」，避免日志栏出现「认证成功 校园网报错…」的割裂观感。
     */
    val displayMessage: String
        get() = if (alreadyOnline) "终端已在线" else message
}
