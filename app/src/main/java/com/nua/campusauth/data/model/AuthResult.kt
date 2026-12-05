package com.nua.campusauth.data.model

/**
 * 认证结果。
 * @param success 是否认证成功（result == 1，或设备已在线）
 * @param message 网关返回的 msg 原文
 * @param retCode 网关返回的 ret_code，0 表示正常
 * @param credentialError 是否为凭证错误（密码/账号错误），此类错误禁止自动重试
 */
data class AuthResult(
    val success: Boolean,
    val message: String,
    val retCode: Int = 0,
) {
    val credentialError: Boolean
        get() = !success && (message.contains("密码错误") ||
            message.contains("账号错误") ||
            retCode == 1)

    /** 设备已在线：网关返回 result=0 但 msg 表示"已在线"，本质是成功状态 */
    val alreadyOnline: Boolean
        get() = message.contains("已在线")

    /**
     * 展示用文案：网关「已在线」类提示（如"校园网报错：终端IP已在线！"）统一清洗为
     * 「终端已在线」，避免日志栏出现「认证成功 校园网报错…」的割裂观感。
     */
    val displayMessage: String
        get() = if (alreadyOnline) "终端已在线" else message
}
