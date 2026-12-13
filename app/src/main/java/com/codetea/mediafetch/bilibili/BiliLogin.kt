package com.codetea.mediafetch.bilibili

import android.net.Uri
import com.codetea.mediafetch.core.Cookies
import com.codetea.mediafetch.core.Http
import com.codetea.mediafetch.core.Logs
import com.codetea.mediafetch.core.QrLoginFlow
import com.codetea.mediafetch.core.QrPoll
import com.codetea.mediafetch.core.QrStart
import com.codetea.mediafetch.core.Sources

/**
 * B 站扫码登录。README 里对应「扫码登录」按钮。
 * 构造：Cookies.jar("bilibili") 由 DSH core 提供，SESSDATA 等由本类写入。
 */
object BiliLogin : QrLoginFlow {
    private const val GEN = "${BiliApi.PASSPORT}/x/passport-login/web/qrcode/generate"

    private fun pollUrl(key: String) =
        "${BiliApi.PASSPORT}/x/passport-login/web/qrcode/poll?qrcode_key=${BiliApi.urlEncode(key)}"

    override suspend fun qrStart(): QrStart {
        val resp = BiliApi.json(GEN)
        if (BiliApi.codeOf(resp) != 0) {
            throw IllegalStateException("二维码生成失败: ${BiliApi.messageOf(resp)}")
        }
        val data = BiliApi.dataOf(resp)
            ?: throw IllegalStateException("二维码生成失败: 响应缺少 data")
        val url = data.optString("url")
        val key = data.optString("qrcode_key")
        if (url.isBlank() || key.isBlank()) {
            throw IllegalStateException("二维码生成失败: url/qrcode_key 为空")
        }
        Logs.i("B站二维码已生成")
        return QrStart(url, key)
    }

    override suspend fun qrPoll(start: QrStart): QrPoll {
        val resp = try {
            BiliApi.json(pollUrl(start.key))
        } catch (e: Throwable) {
            return QrPoll.Failed("轮询失败: ${e.message}")
        }
        val data = BiliApi.dataOf(resp)
            ?: return QrPoll.Failed("二维码状态异常: ${BiliApi.messageOf(resp)}")
        return when (data.optInt("code", -1)) {
            0 -> {
                val cross = data.optString("url")
                if (cross.isBlank()) {
                    Logs.e("扫码成功但未返回跳转链接")
                    return QrPoll.Failed("登录未拿到 Cookie，请重试")
                }
                if (!saveCrossDomain(cross)) {
                    return QrPoll.Failed("Cookie 解析失败，请重试")
                }
                Logs.i("B站登录成功")
                QrPoll.Done(afterSuccess())
            }
            86101 -> QrPoll.Wait
            86090 -> QrPoll.Scanned
            86038 -> QrPoll.Expired
            else -> QrPoll.Failed(data.optString("message").ifBlank { "登录状态码 ${data.optInt("code", -1)}" })
        }
    }

    /** 从 crossDomain 链接抠出四个关键 cookie 写进 jar，域名必须挂 .bilibili.com */
    private fun saveCrossDomain(crossUrl: String): Boolean = try {
        val uri = Uri.parse(crossUrl)
        val sessdata = uri.getQueryParameter("SESSDATA")
        val biliJct = uri.getQueryParameter("bili_jct")
        val dedeUserId = uri.getQueryParameter("DedeUserID")
        val ckMd5 = uri.getQueryParameter("DedeUserID__ckMd5")
        if (sessdata.isNullOrBlank() || biliJct.isNullOrBlank()) {
            false
        } else {
            val raw = buildString {
                append("SESSDATA=").append(sessdata)
                append("; bili_jct=").append(biliJct)
                append("; DedeUserID=").append(dedeUserId.orEmpty())
                append("; DedeUserID__ckMd5=").append(ckMd5.orEmpty())
            }
            Cookies.jar(Sources.BILIBILI).putRaw(raw, ".bilibili.com")
            true
        }
    } catch (e: Throwable) {
        Logs.e("解析登录 Cookie 失败: ${e.message}")
        false
    }

    override suspend fun afterSuccess(): String? = BiliApi.loginName()

    /** 退出登录：清空该音源 Jar */
    suspend fun logout() {
        Cookies.clear(Sources.BILIBILI)
        Logs.i("B站已退出登录")
    }
}
