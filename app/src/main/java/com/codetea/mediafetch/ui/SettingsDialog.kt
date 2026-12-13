package com.codetea.mediafetch.ui

import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.fragment.app.FragmentActivity
import com.codetea.mediafetch.core.Prefs
import com.codetea.mediafetch.core.Registry
import com.codetea.mediafetch.core.Sources
import com.codetea.mediafetch.core.Store
import com.codetea.mediafetch.databinding.DialogSettingsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** 设置对话框：输出目录 / 音质 / 开关 / 并发数 */
object SettingsDialog {

    private val SPL_MODES = listOf("紧跟原文（inline）" to "inline", "同时间戳两行（pair）" to "pair")

    fun show(activity: FragmentActivity) {
        val binding = DialogSettingsBinding.inflate(activity.layoutInflater)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle("设置")
            .setView(binding.root)
            .create()

        fun refreshDir() {
            binding.tvDir.text = Store.currentLabel()
        }
        refreshDir()

        binding.btnPick.setOnClickListener {
            val act = activity as? MainActivity
            if (act == null) return@setOnClickListener
            act.pickFolder { refreshDir() }
        }
        binding.btnReset.setOnClickListener {
            Store.setTree(null)
            refreshDir()
        }

        setupQuality(activity, binding.spNetease, Sources.NETEASE)
        setupQuality(activity, binding.spBili, Sources.BILIBILI)
        setupSplMode(activity, binding.spSplMode)

        binding.swSpl.isChecked = Prefs.splEnabled
        binding.swSpl.setOnCheckedChangeListener { _, checked -> Prefs.splEnabled = checked }

        binding.swRaw.isChecked = Prefs.saveRawLrc
        binding.swRaw.setOnCheckedChangeListener { _, checked -> Prefs.saveRawLrc = checked }

        binding.swPerSource.isChecked = Prefs.perSourceDir
        binding.swPerSource.setOnCheckedChangeListener { _, checked -> Prefs.perSourceDir = checked }

        val current = Prefs.concurrency.coerceIn(1, 6)
        binding.sliderConcurrency.valueFrom = 1f
        binding.sliderConcurrency.valueTo = 6f
        binding.sliderConcurrency.stepSize = 1f
        binding.sliderConcurrency.value = current.toFloat()
        binding.txtConcurrency.text = "并发数：$current"
        binding.sliderConcurrency.addOnChangeListener { _, value, _ ->
            Prefs.concurrency = value.toInt()
            binding.txtConcurrency.text = "并发数：${value.toInt()}"
        }

        binding.btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun setupQuality(activity: FragmentActivity, spinner: Spinner, source: String) {
        val options = try {
            Registry.engine(source).qualityOptions()
        } catch (_: Throwable) {
            emptyList()
        }
        if (options.isEmpty()) {
            spinner.isEnabled = false
            return
        }
        val adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_item, options.map { it.first })
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        val index = options.indexOfFirst { it.second == Prefs.quality(source) }
        spinner.setSelection(if (index >= 0) index else 0)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                options.getOrNull(position)?.let { Prefs.setQuality(source, it.second) }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun setupSplMode(activity: FragmentActivity, spinner: Spinner) {
        val adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_item, SPL_MODES.map { it.first })
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        val index = SPL_MODES.indexOfFirst { it.second == Prefs.splTranslationMode }
        spinner.setSelection(if (index >= 0) index else 0)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                SPL_MODES.getOrNull(position)?.let { Prefs.splTranslationMode = it.second }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }
}
