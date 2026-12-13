package com.codetea.mediafetch.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.codetea.mediafetch.core.Downloader
import com.codetea.mediafetch.core.MediaItem
import com.codetea.mediafetch.core.Prefs
import com.codetea.mediafetch.core.Registry
import com.codetea.mediafetch.core.SourceEngine
import com.codetea.mediafetch.databinding.FragmentSearchBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 搜索页基类。子类只覆盖 source、输入框 hint 和「粘贴 ID 直接下载」的解析方式。
 * 子类实现：NeFragment / BiliFragment
 */
abstract class SearchFragment : Fragment() {

    protected abstract val source: String

    protected abstract val hintText: String

    /** 输入能直接解析出 ID 时构造占位条目；解析不出返回 null */
    protected abstract fun buildDirectItem(text: String): MediaItem?

    private var _binding: FragmentSearchBinding? = null
    private val binding get() = _binding!!

    private val adapter = SearchAdapter(
        onDownload = { item -> enqueue(item, Prefs.quality(source)) },
        onLongClick = { item -> showDetail(item) },
    )

    private var page = 1
    private var keyword = ""
    private var loading = false
    private var endReached = false

    private val engine: SourceEngine?
        get() = try {
            Registry.engine(source)
        } catch (_: Throwable) {
            null
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentSearchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.inputLayout.hint = hintText
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter

        binding.btnSearch.setOnClickListener { startSearch() }
        binding.input.setOnEditorActionListener { _, _, _ ->
            startSearch()
            true
        }
        binding.list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loading || endReached) return
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 2) loadMore()
            }
        })

        setStatus("输入关键词搜索，或直接粘贴 ID / 链接")
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun startSearch() {
        if (loading) return
        val text = binding.input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            setStatus("请输入关键词")
            return
        }

        val direct = buildDirectItem(text)
        if (direct != null) {
            enqueue(direct, Prefs.quality(source))
            setStatus("已加入队列，标题以视频/歌曲真实信息为准")
            return
        }

        val eng = engine
        if (eng == null) {
            setStatus("音源未就绪，无法搜索")
            return
        }

        keyword = text
        page = 1
        endReached = false
        loading = true
        setStatus("搜索中…")
        lifecycleScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { eng.search(keyword, page) }
                adapter.submit(list)
                endReached = list.isEmpty()
                setStatus(if (list.isEmpty()) "共 0 条" else "共 ${list.size} 条")
            } catch (e: Throwable) {
                setStatus("搜索失败：${e.message ?: e.javaClass.simpleName}")
            } finally {
                loading = false
            }
        }
    }

    private fun loadMore() {
        val eng = engine ?: return
        if (keyword.isBlank() || loading || endReached) return
        loading = true
        setStatus("加载中…")
        lifecycleScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { eng.search(keyword, page + 1) }
                if (list.isEmpty()) {
                    endReached = true
                } else {
                    page += 1
                    adapter.append(list)
                }
                setStatus("共 ${adapter.itemCount} 条")
            } catch (e: Throwable) {
                setStatus("加载更多失败：${e.message ?: e.javaClass.simpleName}")
            } finally {
                loading = false
            }
        }
    }

    private fun enqueue(item: MediaItem, quality: String) {
        val eng = engine
        if (eng == null) {
            toast("音源未就绪")
            return
        }
        try {
            Downloader.enqueue(eng, item, quality)
            DownloadService.start(requireContext())
            toast("已加入下载队列")
        } catch (e: Throwable) {
            toast("加入队列失败：${e.message}")
        }
    }

    private fun showDetail(item: MediaItem) {
        val info = buildString {
            append("标题：").append(item.title.ifBlank { item.id }).append('\n')
            append("ID：").append(item.id).append('\n')
            if (item.durationMs > 0) append("时长：").append(fmtDuration(item.durationMs)).append('\n')
            if (item.artist.isNotBlank()) append("作者：").append(item.artist).append('\n')
            if (item.note.isNotBlank()) append("备注：").append(item.note)
        }
        val options = qualityOptions()
        val entries = arrayOf("下载最高音质", "选择音质下载", "复制 ID")
        AlertDialog.Builder(requireContext())
            .setTitle(item.title.ifBlank { item.id })
            .setMessage(info)
            .setItems(entries) { _, which ->
                when (which) {
                    0 -> highestQuality()?.let { enqueue(item, it) } ?: toast("无可用音质")
                    1 -> pickQuality(item, options)
                    else -> copyText(item.id)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pickQuality(item: MediaItem, options: List<Pair<String, String>>) {
        if (options.isEmpty()) {
            toast("无可用音质")
            return
        }
        AlertDialog.Builder(requireContext())
            .setTitle("选择音质")
            .setItems(options.map { it.first }.toTypedArray()) { _, index ->
                options.getOrNull(index)?.let { enqueue(item, it.second) }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun qualityOptions(): List<Pair<String, String>> = try {
        engine?.qualityOptions().orEmpty()
    } catch (_: Throwable) {
        emptyList()
    }

    private fun highestQuality(): String? {
        qualityOptions().firstOrNull()?.second?.let { return it }
        return engine?.defaultQuality
    }

    private fun copyText(text: String) {
        val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("id", text))
        toast("已复制：$text")
    }

    private fun setStatus(text: String) {
        _binding?.status?.text = text
    }

    private fun toast(text: String) {
        Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()
    }
}
