package com.nua.campusauth.network

import com.nua.campusauth.data.model.AuthResult
import org.json.JSONObject

/**
 * Dr.COM 网关响应解析器。
 * 网关返回 JSONP（如 dr1003({"result":1,"msg":"..."});），需剥离外层函数再解析。
 */
object DrComClient {

    fun parseJsonp(raw: String): AuthResult {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) {
            return AuthResult(
                success = false,
                message = "网关响应格式异常：$raw",
            )
        }
        return try {
            val json = JSONObject(raw.substring(start, end + 1))
            val resultValue = json.opt("result")
            val msg = json.optString("msg", "")
            val retCode = json.optInt("ret_code", 0)
            // result == 1 直接算成功；result == 0 但 msg 表示"已在线"也算成功（设备已在网，无需重复认证）
            val resultSuccess = when (resultValue) {
                1 -> true
                "1" -> true
                else -> false
            }
            // 只认「已在线」（如"终端IP已在线"）。不能用裸的"在线"：
            // "运营商账号在线数超出限制"也含"在线"，会被误判为成功，导致界面显示已认证但实际没网。
            val alreadyOnline = msg.contains("已在线")
            AuthResult(
                success = resultSuccess || alreadyOnline,
                message = msg,
                retCode = retCode,
            )
        } catch (e: Exception) {
            AuthResult(success = false, message = "解析网关响应失败：${e.message}")
        }
    }
}
