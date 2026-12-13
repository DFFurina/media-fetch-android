package com.codetea.mediafetch.netease

import com.codetea.mediafetch.core.Cookies
import com.codetea.mediafetch.core.Logs
import com.codetea.mediafetch.core.PhoneLoginFlow
import com.codetea.mediafetch.core.QrLoginFlow
import com.codetea.mediafetch.core.QrPoll
import com.codetea.mediafetch.core.QrStart
import com.codetea.mediafetch.core.Sources

/**
 * 网易云登录。
 *
 * 扫码是主路径：unikey -> 轮询 client/login，成功后的 MUSIC_U 由 CookieJar 自动落盘。
 * 官方短信接口当前固定返回「参数错误 400」，PhoneLoginFlow 只是尽力而为，
 * 失败时把服务端 msg 原样返回给 UI；推荐用扫码登录。
 */
object NeLogin : QrLoginFlow, PhoneLoginFlow {

    // ---------- 扫码 ----------

    override suspend fun qrStart(): QrStart {
        val o = NeApi.getJson("/api/login/qrcode/unikey", mapOf("type" to "1"), "获取二维码")
        val key = o.str("unikey")
        if (key.isBlank()) throw IllegalStateException("二维码生成失败: ${NeApi.brief(o.toString())}")
        return QrStart("${NeApi.BASE}/login?codekey=$key", key)
    }

    override suspend fun qrPoll(start: QrStart): QrPoll {
        val o = try {
            NeApi.getJson(
                "/api/login/qrcode/client/login",
                mapOf("key" to start.key, "type" to "1"),
                "轮询二维码",
            )
        } catch (e: Throwable) {
            return QrPoll.Failed(e.message ?: "轮询失败")
        }
        return when (NeApi.codeOf(o)) {
            800 -> QrPoll.Expired
            801 -> QrPoll.Wait
            802 -> QrPoll.Scanned
            803 -> QrPoll.Done(afterSuccess())
            else -> QrPoll.Failed(NeApi.messageOf(o))
        }
    }

    override suspend fun afterSuccess(): String? = nickname()

    // ---------- 手机号 ----------

    /** 参数名两套都带：官方文档写 cell，桌面端脚本用的是 cellphone */
    override suspend fun sendSms(phone: String, countryCode: String): String? = send(
        "/api/sms/captcha/sent",
        mapOf("cell" to phone, "cellphone" to phone, "ctcode" to countryCode),
        "发送验证码",
    )

    override suspend fun loginBySms(phone: String, captcha: String, countryCode: String): String? = send(
        "/api/login/cellphone",
        mapOf("phone" to phone, "captcha" to captcha, "countrycode" to countryCode),
        "短信登录",
    )

    /** 成功返回 null，失败返回服务端 msg */
    private suspend fun send(path: String, query: Map<String, String>, what: String): String? {
        val o = try {
            NeApi.postJson(path, query = query, what = what)
        } catch (e: Throwable) {
            Logs.w("$what 失败: ${e.message}")
            return e.message ?: "网络错误"
        }
        return if (NeApi.codeOf(o) == 200) null else NeApi.messageOf(o)
    }

    // ---------- 账号 ----------

    /** 已登录返回昵称，失败或未登录返回 null */
    private suspend fun nickname(): String? = try {
        NeApi.getJson("/api/nuser/account/get", what = "获取账号")
            .obj("profile")?.str("nickname")?.takeIf { it.isNotBlank() }
    } catch (e: Throwable) {
        Logs.w("获取网易云昵称失败: ${e.message}")
        null
    }

    /** 退出登录：清空该音源 cookie，并允许重新写入客户端标识 */
    fun logout() {
        Cookies.clear(Sources.NETEASE)
        NeApi.resetPcCookie()
        Logs.i("网易云已退出登录")
    }
}
