package io.github.lofxf.xhstv

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import io.github.lofxf.tvsource.common.Http
import io.github.lofxf.tvsource.xhs.XhsApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Full-screen player. ↑/↓ (or channel/media keys) = previous/next video, ←/→ = seek, OK = pause. */
@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var loading: ProgressBar
    private lateinit var info: View
    private lateinit var infoTitle: TextView
    private lateinit var infoMeta: TextView

    private var index = 0
    private var urls: List<String> = emptyList()
    private var urlIndex = 0
    private var loadJob: Job? = null
    private val hideInfo = Runnable { info.isVisible = false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        playerView = findViewById(R.id.player)
        loading = findViewById(R.id.loading)
        info = findViewById(R.id.info)
        infoTitle = findViewById(R.id.info_title)
        infoMeta = findViewById(R.id.info_meta)

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Http.DESKTOP_UA)
            .setDefaultRequestProperties(mapOf("Referer" to XhsApi.ORIGIN + "/"))
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .build()
        playerView.player = player
        playerView.controllerShowTimeoutMs = 3000
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                loading.isVisible = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) play(index + 1)
            }

            override fun onPlayerError(error: PlaybackException) {
                if (urlIndex + 1 < urls.size) {
                    urlIndex++
                    startUrl()
                } else {
                    loading.isVisible = false
                    showInfo("播放失败", error.errorCodeName, sticky = true)
                }
            }
        })
        play(intent.getIntExtra(EXTRA_INDEX, 0))
    }

    private fun play(i: Int) {
        val src = Playlist.source ?: return finish()
        if (i < 0) {
            toast("已经是第一个视频")
            return
        }
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            if (i >= src.items.size) {
                if (src.hasMore) {
                    loading.isVisible = true
                    try {
                        src.loadMore()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toast("加载失败：${e.message}")
                    }
                }
                if (i >= src.items.size) {
                    loading.isVisible = false
                    toast("没有更多视频了")
                    return@launch
                }
            }
            index = i
            val note = src.items[i]
            player.stop()
            player.clearMediaItems()
            loading.isVisible = true
            showInfo(note.title ?: "", note.author ?: "")
            try {
                val d = withContext(Dispatchers.IO) { XhsTvApp.api.detail(note.id, note.xsecToken) }
                urls = pickUrls(d)
                urlIndex = 0
                if (urls.isEmpty()) throw Exception("这条笔记没有可播放的视频")
                startUrl()
                val likes = d.likes?.takeIf { it.isNotBlank() }?.let { "　♥ $it" } ?: ""
                showInfo(d.title ?: note.title ?: "", (d.author ?: note.author ?: "") + likes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loading.isVisible = false
                showInfo("加载失败", e.message ?: "", sticky = true)
            }
            // Prefetch the next page when nearing the end of the list.
            if (src.hasMore && i >= src.items.size - 3) {
                launch {
                    try {
                        src.loadMore()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    /** H.264 first (best Fire TV compatibility), then the other codecs / original file. */
    private fun pickUrls(d: XhsApi.Detail): List<String> {
        val entries = d.streams.entries.toList()
        val ordered = entries.filter { it.key.startsWith("H264") } + entries.filterNot { it.key.startsWith("H264") }
        return ordered.flatMap { it.value }.filter { it.isNotBlank() }.distinct()
    }

    private fun startUrl() {
        player.setMediaItem(MediaItem.fromUri(urls[urlIndex]))
        player.prepare()
        player.playWhenReady = true
    }

    private fun showInfo(title: String, meta: String, sticky: Boolean = false) {
        infoTitle.text = title
        infoMeta.text = meta
        info.isVisible = true
        info.removeCallbacks(hideInfo)
        if (!sticky) info.postDelayed(hideInfo, 5000)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val controls = playerView.isControllerFullyVisible
            when (event.keyCode) {
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_PAGE_DOWN -> {
                    play(index + 1); return true
                }
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_PAGE_UP -> {
                    play(index - 1); return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> if (!controls) {
                    play(index + 1); return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> if (!controls) {
                    play(index - 1); return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (!controls) {
                    player.seekTo((player.currentPosition - SEEK_MS).coerceAtLeast(0)); return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (!controls) {
                    player.seekTo(player.currentPosition + SEEK_MS); return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!controls) {
                    player.playWhenReady = !player.playWhenReady
                    playerView.showController()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        player.playWhenReady = true
    }

    override fun onStop() {
        super.onStop()
        player.playWhenReady = false
    }

    override fun onDestroy() {
        super.onDestroy()
        info.removeCallbacks(hideInfo)
        player.release()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        const val EXTRA_INDEX = "index"
        private const val SEEK_MS = 10_000L
    }
}
