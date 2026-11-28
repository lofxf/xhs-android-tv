package io.github.lofxf.xhstv

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** QR-code login: the phone app scans, the TV polls the status and refreshes expired codes. */
class LoginActivity : AppCompatActivity() {

    private lateinit var qrView: ImageView
    private lateinit var qrLoading: ProgressBar
    private lateinit var status: TextView
    private var job: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)
        qrView = findViewById(R.id.qr)
        qrLoading = findViewById(R.id.qr_loading)
        status = findViewById(R.id.status)
        findViewById<TextView>(R.id.refresh).apply {
            setOnClickListener { start() }
            requestFocus()
        }
        start()
    }

    private fun start() {
        job?.cancel()
        job = lifecycleScope.launch {
            var refreshes = 0
            while (isActive && refreshes < MAX_REFRESHES) {
                refreshes++
                qrView.setImageDrawable(null)
                qrLoading.isVisible = true
                status.text = "正在获取二维码…"
                val qr = try {
                    withContext(Dispatchers.IO) { XhsTvApp.api.createQr() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    status.text = "获取二维码失败：${e.message}\n5 秒后重试"
                    delay(5000)
                    continue
                }
                qrView.setImageBitmap(qrBitmap(qr.url, 720))
                qrLoading.isVisible = false
                status.text = "等待扫码"
                val created = SystemClock.elapsedRealtime()
                while (isActive && SystemClock.elapsedRealtime() - created < QR_MAX_AGE_MS) {
                    delay(2000)
                    val state = try {
                        withContext(Dispatchers.IO) { XhsTvApp.api.qrStatus(qr).codeStatus }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (loggedIn()) 2 else -1 // transient error: keep polling
                    }
                    when (state) {
                        -1, 0 -> Unit
                        1 -> {
                            if (loggedIn()) {
                                success()
                                return@launch
                            }
                            status.text = "已扫码，请在手机上确认登录"
                        }
                        2 -> {
                            success()
                            return@launch
                        }
                        else -> break // expired
                    }
                }
                status.text = "二维码已过期，正在刷新…"
            }
            status.text = "二维码已过期，按「刷新二维码」重试"
        }
    }

    private suspend fun loggedIn(): Boolean = try {
        withContext(Dispatchers.IO) { !XhsTvApp.api.me().guest }
    } catch (e: Exception) {
        false
    }

    private suspend fun success() {
        status.text = "登录成功"
        setResult(Activity.RESULT_OK)
        delay(800)
        finish()
    }

    companion object {
        private const val QR_MAX_AGE_MS = 5 * 60_000L
        private const val MAX_REFRESHES = 6

        fun qrBitmap(text: String, size: Int): Bitmap {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
            )
            val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
            val pixels = IntArray(m.width * m.height)
            for (y in 0 until m.height) for (x in 0 until m.width) {
                pixels[y * m.width + x] = if (m.get(x, y)) Color.BLACK else Color.WHITE
            }
            return Bitmap.createBitmap(pixels, m.width, m.height, Bitmap.Config.ARGB_8888)
        }
    }
}
