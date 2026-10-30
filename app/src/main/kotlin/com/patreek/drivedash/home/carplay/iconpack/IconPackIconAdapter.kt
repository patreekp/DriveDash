package com.patreek.drivedash.home.carplay.iconpack

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.core.iconpack.IconPackEntry
import com.patreek.drivedash.core.util.loadBitmapFromAssets
import com.patreek.drivedash.databinding.ItemIconPackIconBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class IconPackIconAdapter(
    private val scope: CoroutineScope,
    private val onClick: (IconPackEntry) -> Unit
) : ListAdapter<IconPackEntry, IconPackIconAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemIconPackIconBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position), scope, onClick)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.job?.cancel()
    }

    class ViewHolder(private val binding: ItemIconPackIconBinding) : RecyclerView.ViewHolder(binding.root) {
        var job: Job? = null

        fun bind(entry: IconPackEntry, scope: CoroutineScope, onClick: (IconPackEntry) -> Unit) {
            binding.iconLabel.text = entry.label
            binding.iconThumbnail.setImageDrawable(null)
            job?.cancel()
            job = scope.launch {
                val bitmap = loadBitmapFromAssets(binding.root.context, entry.assetPath)
                if (bitmap != null) binding.iconThumbnail.setImageBitmap(bitmap)
            }
            binding.root.setOnClickListener { onClick(entry) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<IconPackEntry>() {
            override fun areItemsTheSame(oldItem: IconPackEntry, newItem: IconPackEntry) = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: IconPackEntry, newItem: IconPackEntry) = oldItem == newItem
        }
    }
}
