package io.github.lofxf.xhstv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import io.github.lofxf.tvsource.xhs.XhsApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var grid: NoteGrid
    private lateinit var userButton: TextView
    private val chips = mutableListOf<TextView>()
    private val feeds = mutableMapOf<String, FeedSource>()
    private var current = 0
    private var user: XhsApi.User? = null
    private var loginShown = false

    private val loginLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        loginShown = false
        if (result.resultCode == Activity.RESULT_OK) {
            feeds.clear() // personalised feeds after login
            selectChannel(current)
        }
        refreshUser()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        grid = NoteGrid(this, findViewById(R.id.grid), findViewById(R.id.status))
        grid.onNotLoggedIn = { openLogin() }

        val bar = findViewById<LinearLayout>(R.id.channels)
        CHANNELS.forEachIndexed { i, (_, name) ->
            val chip = LayoutInflater.from(this).inflate(R.layout.item_chip, bar, false) as TextView
            chip.text = name
            chip.setOnClickListener { selectChannel(i) }
            bar.addView(chip)
            chips.add(chip)
        }

        findViewById<TextView>(R.id.search).setOnClickListener {
            startActivity(Intent(this, SearchActivity::class.java))
        }
        userButton = findViewById(R.id.user)
        userButton.setOnClickListener { onUserClicked() }

        selectChannel(0)
        refreshUser(promptLogin = true)
    }

    override fun onResume() {
        super.onResume()
        grid.sync()
    }

    private fun selectChannel(index: Int) {
        current = index
        chips.forEachIndexed { i, c -> c.isSelected = i == index }
        val id = CHANNELS[index].first
        grid.show(feeds.getOrPut(id) { HomeFeed(id) }, focusFirst = false)
    }

    private fun refreshUser(promptLogin: Boolean = false) {
        lifecycleScope.launch {
            val u = try {
                withContext(Dispatchers.IO) { XhsTvApp.api.me() }
            } catch (e: Exception) {
                null
            }
            user = u
            userButton.text = if (u != null && !u.guest) u.nickname.ifBlank { "已登录" } else getString(R.string.login)
            if (promptLogin && (u == null || u.guest)) openLogin()
        }
    }

    private fun onUserClicked() {
        val u = user
        if (u == null || u.guest) {
            openLogin()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(u.nickname)
            .setMessage("当前已登录小红书账号")
            .setPositiveButton("退出登录") { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { XhsTvApp.api.logout() }
                    feeds.clear()
                    refreshUser()
                    selectChannel(current)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun openLogin() {
        if (loginShown) return
        loginShown = true
        loginLauncher.launch(Intent(this, LoginActivity::class.java))
    }
}
