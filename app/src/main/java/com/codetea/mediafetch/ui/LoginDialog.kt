package com.codetea.mediafetch.ui

import android.graphics.Bitmap
import android.view.View
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.codetea.mediafetch.core.Cookies
import com.codetea.mediafetch.core.QrPoll
import com.codetea.mediafetch.core.QrStart
import com.codetea.mediafetch.core.Registry
import com.codetea.mediafetch.core.Sources
import com.codetea.mediafetch.databinding.DialogLoginBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 登录对话框：扫码 / 粘贴 Cookie / 手机验证码 */
object LoginDialog {

    fun forSource(activity: FragmentActivity, source: String) {
        val binding = DialogLoginBinding.inflate(activity.layoutInflater)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle("登录 ${sourceName(source)}")
            .setView(binding.root)
            .create()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        fun tip(text: String) {
            binding.tvQrTip.text = text
        }

        fun toast(text: String) {
            Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
        }

        scope.launch { refreshStatus(binding, source) }

        var qrJob: Job? = null
        binding.btnQr.setOnClickListener {
            qrJob?.cancel()
            tip("正在获取二维码…")
            qrJob = scope.launch { runQr(binding, source, ::tip) }
        }

        binding.btnSaveCookie.setOnClickListener {
            val raw = binding.cookieInput.text?.toString().orEmpty()
            if (raw.isBlank()) {
                toast("请粘贴 Cookie")
                return@setOnClickListener
            }
            try {
                Cookies.jar(source).putRaw(raw, cookieDomain(source))
                binding.cookieInput.setText("")
                toast("Cookie 已保存")
                scope.launch { refreshStatus(binding, source) }
            } catch (e: Throwable) {
                toast("保存失败：${e.message}")
            }
        }

        val phone = Registry.phone(source)
        if (phone == null) {
            binding.phoneBox.visibility = View.GONE
        } else {
            binding.phoneBox.visibility = View.VISIBLE
            binding.btnSendSms.setOnClickListener {
                val p = binding.phoneInput.text?.toString()?.trim().orEmpty()
                if (p.isBlank()) {
                    toast("请输入手机号")
                    return@setOnClickListener
                }
                scope.launch {
                    val err = try {
                        withContext(Dispatchers.IO) { phone.sendSms(p) }
                    } catch (e: Throwable) {
                        e.message ?: "发送失败"
                    }
                    toast(if (err == null) "已发送" else err)
                }
            }
            binding.btnSmsLogin.setOnClickListener {
                val p = binding.phoneInput.text?.toString()?.trim().orEmpty()
                val code = binding.smsInput.text?.toString()?.trim().orEmpty()
                if (p.isBlank() || code.isBlank()) {
                    toast("请输入手机号和验证码")
                    return@setOnClickListener
                }
                scope.launch {
                    val err = try {
                        withContext(Dispatchers.IO) { phone.loginBySms(p, code) }
                    } catch (e: Throwable) {
                        e.message ?: "登录失败"
                    }
                    if (err == null) {
                        toast("登录成功")
                        refreshStatus(binding, source)
                    } else {
                        toast(err)
                    }
                }
            }
        }

        binding.btnLogout.setOnClickListener {
            try {
                Cookies.clear(source)
            } catch (_: Throwable) {
            }
            binding.qrImage.visibility = View.GONE
            tip("")
            toast("已退出登录")
            scope.launch { refreshStatus(binding, source) }
        }

        dialog.setOnDismissListener {
            scope.cancel()
        }
        dialog.show()
    }

    /** 扫码登录主循环：取码 -> 每 2 秒轮询 -> 成功后刷新状态 */
    private suspend fun runQr(
        binding: DialogLoginBinding,
        source: String,
        tip: (String) -> Unit,
    ) {
        val flow = Registry.qr(source)
        if (flow == null) {
            tip("该音源不支持扫码登录")
            return
        }

        var start: QrStart = try {
            withContext(Dispatchers.IO) { flow.qrStart() }
        } catch (e: Throwable) {
            tip("二维码获取失败：${e.message ?: e.javaClass.simpleName}")
            return
        }
        renderQr(binding, start.content, tip)

        var refreshed = false
        while (true) {
            delay(2000)
            val poll = try {
                withContext(Dispatchers.IO) { flow.qrPoll(start) }
            } catch (e: Throwable) {
                tip("轮询失败：${e.message ?: e.javaClass.simpleName}")
                return
            }
            when (poll) {
                QrPoll.Wait -> tip("等待扫码")
                QrPoll.Scanned -> tip("已扫码，请在手机上确认")
                QrPoll.Expired -> {
                    if (refreshed) {
                        tip("二维码已过期，请重新点击扫码登录")
                        return
                    }
                    refreshed = true
                    tip("二维码已过期，正在刷新…")
                    start = try {
                        withContext(Dispatchers.IO) { flow.qrStart() }
                    } catch (e: Throwable) {
                        tip("二维码刷新失败：${e.message ?: e.javaClass.simpleName}")
                        return
                    }
                    renderQr(binding, start.content, tip)
                }
                is QrPoll.Done -> {
                    val nick = try {
                        withContext(Dispatchers.IO) { flow.afterSuccess() }
                    } catch (_: Throwable) {
                        poll.nickname
                    }
                    tip(if (nick.isNullOrBlank()) "登录成功" else "登录成功：$nick")
                    refreshStatus(binding, source)
                    return
                }
                is QrPoll.Failed -> {
                    tip("登录失败：${poll.message}")
                    return
                }
            }
        }
    }

    private fun renderQr(binding: DialogLoginBinding, content: String, tip: (String) -> Unit) {
        val bmp = qrBitmap(content)
        if (bmp == null) {
            binding.qrImage.visibility = View.GONE
            tip("二维码生成失败")
            return
        }
        binding.qrImage.setImageBitmap(bmp)
        binding.qrImage.visibility = View.VISIBLE
        tip("请用手机扫码")
    }

    private suspend fun refreshStatus(binding: DialogLoginBinding, source: String) {
        val name = try {
            withContext(Dispatchers.IO) { Registry.engine(source).currentUser() }
        } catch (_: Throwable) {
            null
        }
        binding.tvStatus.text = when {
            !name.isNullOrBlank() -> "已登录：$name"
            Cookies.isLoggedIn(source) -> "已登录"
            else -> "未登录"
        }
    }

    private fun qrBitmap(content: String): Bitmap? = try {
        val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 1)
        val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, 640, 640, hints)
        val bmp = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        for (x in 0 until 640) for (y in 0 until 640) {
            bmp.setPixel(x, y, if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
        }
        bmp
    } catch (_: Throwable) {
        null
    }

    private fun cookieDomain(source: String): String = when (source) {
        Sources.BILIBILI -> ".bilibili.com"
        else -> ".music.163.com"
    }
}
