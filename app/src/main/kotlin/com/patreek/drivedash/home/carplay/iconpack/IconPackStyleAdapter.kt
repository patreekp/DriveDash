package com.patreek.drivedash.home.carplay.iconpack

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.core.iconpack.IconPackStyle
import com.patreek.drivedash.databinding.ItemIconPackStyleBinding

class IconPackStyleAdapter(
    private val onClick: (IconPackStyle) -> Unit
) : ListAdapter<IconPackStyle, IconPackStyleAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemIconPackStyleBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position), onClick)
    }

    class ViewHolder(private val binding: ItemIconPackStyleBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(style: IconPackStyle, onClick: (IconPackStyle) -> Unit) {
            binding.styleLabel.text = style.label
            binding.styleCount.text = "${style.icons.size} icone"
            binding.root.setOnClickListener { onClick(style) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<IconPackStyle>() {
            override fun areItemsTheSame(oldItem: IconPackStyle, newItem: IconPackStyle) = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: IconPackStyle, newItem: IconPackStyle) = oldItem == newItem
        }
    }
}
