package com.stardust.app.entry

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.stardust.app.MainActivity
import com.stardust.app.StardustApp
import com.stardust.app.core.capture.QuickCaptureRules
import com.stardust.app.core.capture.ShareTextResult
import com.stardust.app.core.capture.ShareTextSanitizer
import com.stardust.app.core.entry.EntryRouting
import com.stardust.app.data.local.entity.StarStatus
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * S4 `ACTION_SEND` text/plain receiver. The window is transparent and finishes
 * immediately; a clean payload becomes a RAW v1 star and then opens the map
 * with the landing id. It never parses HTML, never accepts non-text shares and
 * never re-inserts after a configuration-change recreation.
 */
class ShareReceiver : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        val action = intent?.action
        val mime = intent?.type
        if (!ShareTextSanitizer.isSupportedShare(action, mime)) {
            finish()
            return
        }
        val raw = runCatching { intent?.getCharSequenceExtra(Intent.EXTRA_TEXT) }.getOrNull()
        when (val sanitized = ShareTextSanitizer.sanitize(raw)) {
            ShareTextResult.Empty -> {
                Toast.makeText(applicationContext, "分享内容为空，未落星", Toast.LENGTH_SHORT).show()
                finish()
            }

            is ShareTextResult.Ready -> lifecycleScope.launch {
                try {
                    val container = (application as StardustApp).container
                    val star = container.starRepository.create(
                        id = UUID.randomUUID().toString(),
                        content = sanitized.text,
                        now = container.clock.nowMillis(),
                        status = StarStatus.RAW,
                    )
                    val note = if (sanitized.truncated) {
                        "内容过长，已截取前 ${QuickCaptureRules.MAX_CONTENT_LENGTH} 字落星"
                    } else {
                        "已收下一颗星"
                    }
                    Toast.makeText(applicationContext, note, Toast.LENGTH_SHORT).show()
                    startActivity(
                        Intent(this@ShareReceiver, MainActivity::class.java)
                            .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            )
                            .putExtra(EntryRouting.EXTRA_LANDING_STAR_ID, star.id),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    Log.w("StardustShare", "Share insert failed", failure)
                    Toast.makeText(applicationContext, "落星失败，请重试", Toast.LENGTH_SHORT).show()
                } finally {
                    finish()
                }
            }
        }
    }
}
