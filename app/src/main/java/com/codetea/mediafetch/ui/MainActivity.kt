package com.codetea.mediafetch.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.codetea.mediafetch.R
import com.codetea.mediafetch.core.Sources
import com.codetea.mediafetch.core.Store
import com.codetea.mediafetch.databinding.ActivityMainBinding
import com.google.android.material.tabs.TabLayoutMediator

/** 主界面：工具条 + 三个页签（网易云 / 哔哩哔哩 / 任务） */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    /** 最近一次选目录完成后的回调，SettingsDialog 用它刷新显示 */
    private var onFolderPicked: (() -> Unit)? = null

    /** 登录菜单用的 source，任务页签时沿用上一次的音源 */
    private var lastSource: String = Sources.NETEASE

    private val folderPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                } catch (_: Throwable) {
                }
                Store.setTree(uri)
            }
            onFolderPicked?.invoke()
            onFolderPicked = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.title = getString(R.string.app_name)

        binding.pager.adapter = PagesAdapter(this)
        binding.pager.offscreenPageLimit = 2
        TabLayoutMediator(binding.tabs, binding.pager) { tab, position ->
            tab.text = TITLES[position]
        }.attach()
        binding.pager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                SOURCES.getOrNull(position)?.let { lastSource = it }
            }
        })

        requestNotificationPermission()
    }

    /** 选输出目录；onPicked 在选完（或取消）后回调 */
    fun pickFolder(onPicked: (() -> Unit)? = null) {
        onFolderPicked = onPicked
        try {
            folderPicker.launch(null as android.net.Uri?)
        } catch (e: Throwable) {
            Toast.makeText(this, "无法打开目录选择器：${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_login -> {
            LoginDialog.forSource(this, lastSource)
            true
        }
        R.id.action_settings -> {
            SettingsDialog.show(this)
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) return
        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
    }

    private class PagesAdapter(activity: FragmentActivity) : FragmentStateAdapter(activity) {
        override fun getItemCount(): Int = TITLES.size

        override fun createFragment(position: Int): Fragment = when (position) {
            0 -> NeFragment()
            1 -> BiliFragment()
            else -> TasksFragment()
        }
    }

    companion object {
        private const val REQ_NOTIFY = 1001
        private val TITLES = arrayOf("网易云", "哔哩哔哩", "任务")
        private val SOURCES = listOf(Sources.NETEASE, Sources.BILIBILI, null)
    }
}
