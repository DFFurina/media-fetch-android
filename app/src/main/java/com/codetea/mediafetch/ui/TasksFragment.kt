package com.codetea.mediafetch.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.codetea.mediafetch.core.DownloadTask
import com.codetea.mediafetch.core.Downloader
import com.codetea.mediafetch.core.Logs
import com.codetea.mediafetch.databinding.FragmentTasksBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** 任务页：统计 + 列表 + 日志 */
class TasksFragment : Fragment() {

    private var _binding: FragmentTasksBinding? = null
    private val binding get() = _binding!!

    private val adapter = TaskAdapter(
        onCancel = { task -> Downloader.cancel(task.id) },
        onRetry = { task -> retry(task) },
        onOpen = { task -> showPaths(task) },
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentTasksBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter

        binding.btnClear.setOnClickListener {
            Downloader.clearFinished()
            Toast.makeText(requireContext(), "已清除完成/失败记录", Toast.LENGTH_SHORT).show()
        }
        binding.btnRetryAll.setOnClickListener {
            val failed = Downloader.tasks.value.orEmpty().filter { it.state == DownloadTask.State.FAILED }
            if (failed.isEmpty()) {
                Toast.makeText(requireContext(), "没有失败任务", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            failed.forEach { retry(it) }
            Toast.makeText(requireContext(), "已重试 ${failed.size} 项", Toast.LENGTH_SHORT).show()
        }
        binding.btnToggleLog.setOnClickListener { toggleLog() }
        binding.btnClearLog.setOnClickListener { Logs.clear() }

        Downloader.tasks.observe(viewLifecycleOwner) { list ->
            adapter.submit(list)
            updateStats(list)
        }
        Logs.lines.observe(viewLifecycleOwner) { lines ->
            _binding?.let { b ->
                b.logText.text = if (lines.isEmpty()) "暂无日志" else lines.joinToString("\n")
                b.logScroll.post { b.logScroll.fullScroll(View.FOCUS_DOWN) }
            }
        }
    }

    override fun onDestroyView() {
        binding.list.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun retry(task: DownloadTask) {
        Downloader.retry(task)
        DownloadService.start(requireContext())
    }

    private fun updateStats(list: List<DownloadTask>) {
        val running = list.count {
            it.state == DownloadTask.State.RUNNING || it.state == DownloadTask.State.QUEUED
        }
        val done = list.count { it.state == DownloadTask.State.DONE }
        val failed = list.count { it.state == DownloadTask.State.FAILED }
        _binding?.stats?.text = "进行中 $running / 完成 $done / 失败 $failed"
    }

    private fun toggleLog() {
        val b = _binding ?: return
        val show = b.logScroll.visibility != View.VISIBLE
        b.logScroll.visibility = if (show) View.VISIBLE else View.GONE
        b.btnToggleLog.text = if (show) "收起日志" else "展开日志"
    }

    private fun showPaths(task: DownloadTask) {
        val paths = task.savedTo.ifBlank { task.detail }
        if (paths.isBlank()) {
            Toast.makeText(requireContext(), "暂无路径信息", Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(task.title.ifBlank { task.item.id })
            .setMessage(paths)
            .setPositiveButton("复制") { _, _ ->
                val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("path", paths))
                Toast.makeText(requireContext(), "已复制", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("关闭", null)
            .show()
    }
}
