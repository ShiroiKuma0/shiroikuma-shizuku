package af.shizuku.manager.home

import af.shizuku.manager.R
import af.shizuku.manager.databinding.HomeItemContainerBinding
import af.shizuku.manager.databinding.HomePluginsItemBinding
import af.shizuku.manager.settings.SettingsActivity
import af.shizuku.manager.utils.IconStyleHelper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import rikka.recyclerview.BaseViewHolder
import rikka.recyclerview.BaseViewHolder.Creator

class PluginsHomeViewHolder(
    private val binding: HomePluginsItemBinding,
    private val containerBinding: HomeItemContainerBinding,
) : BaseViewHolder<Any?>(containerBinding.root),
    View.OnClickListener {
    companion object {
        val CREATOR =
            Creator<Any?> { inflater: LayoutInflater, parent: ViewGroup? ->
                val outer = HomeItemContainerBinding.inflate(inflater, parent, false)
                val inner = HomePluginsItemBinding.inflate(inflater, outer.cardContent, true)
                PluginsHomeViewHolder(inner, outer)
            }
    }

    init {
        containerBinding.root.setOnClickListener(this)
        HomeEditMode.bindCardGestures(containerBinding, this)
    }

    private val originalIcon = binding.icon.drawable

    override fun onBind() {
        val context = itemView.context
        HomeEditMode.applyOverlay(containerBinding)
        IconStyleHelper.applyToCardIcon(binding.icon, originalIcon, "home_plugins")
        binding.text1.setText(R.string.home_plugins_title)
        binding.text2.setText(R.string.home_plugins_summary)
    }

    override fun onClick(v: View) {
        SettingsActivity.openPlugins(v.context)
    }
}
