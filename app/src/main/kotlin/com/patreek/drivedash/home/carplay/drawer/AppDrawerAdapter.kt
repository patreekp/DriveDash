package com.patreek.drivedash.home.carplay.drawer

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.databinding.ItemInstalledAppBinding

class AppDrawerAdapter(
    private val onAppClick: (InstalledAppInfo) -> Unit
) : ListAdapter<InstalledAppInfo, AppDrawerAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemInstalledAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position), onAppClick)
    }

    class ViewHolder(private val binding: ItemInstalledAppBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(app: InstalledAppInfo, onAppClick: (InstalledAppInfo) -> Unit) {
            binding.appLabel.text = app.label
            binding.appIcon.setImageDrawable(app.loadIcon())
            binding.root.setOnClickListener { onAppClick(app) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<InstalledAppInfo>() {
            override fun areItemsTheSame(oldItem: InstalledAppInfo, newItem: InstalledAppInfo) =
                oldItem.component == newItem.component

            override fun areContentsTheSame(oldItem: InstalledAppInfo, newItem: InstalledAppInfo) =
                oldItem == newItem
        }
    }
}
