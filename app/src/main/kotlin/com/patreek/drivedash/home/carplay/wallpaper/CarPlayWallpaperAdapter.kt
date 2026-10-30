package com.patreek.drivedash.home.carplay.wallpaper

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.core.wallpaper.CarPlayWallpaperEntry
import com.patreek.drivedash.core.wallpaper.HomeWallpaperLoader
import com.patreek.drivedash.databinding.ItemCarplayWallpaperBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class CarPlayWallpaperAdapter(
    private val scope: CoroutineScope,
    private val isNight: Boolean,
    private val onClick: (CarPlayWallpaperEntry) -> Unit
) : ListAdapter<CarPlayWallpaperEntry, CarPlayWallpaperAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCarplayWallpaperBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position), scope, isNight, onClick)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.job?.cancel()
    }

    class ViewHolder(private val binding: ItemCarplayWallpaperBinding) : RecyclerView.ViewHolder(binding.root) {
        var job: Job? = null

        fun bind(entry: CarPlayWallpaperEntry, scope: CoroutineScope, isNight: Boolean, onClick: (CarPlayWallpaperEntry) -> Unit) {
            binding.wallpaperLabel.text = entry.label
            binding.adaptiveBadge.visibility = if (entry.paired) View.VISIBLE else View.GONE
            binding.thumbnail.setImageDrawable(null)
            val thumbPath = if (isNight) entry.thumbDark else entry.thumbLight
            job?.cancel()
            job = scope.launch {
                val bitmap = HomeWallpaperLoader.loadFromAssets(binding.root.context, thumbPath)
                if (bitmap != null) binding.thumbnail.setImageBitmap(bitmap)
            }
            binding.root.setOnClickListener { onClick(entry) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<CarPlayWallpaperEntry>() {
            override fun areItemsTheSame(oldItem: CarPlayWallpaperEntry, newItem: CarPlayWallpaperEntry) =
                oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: CarPlayWallpaperEntry, newItem: CarPlayWallpaperEntry) =
                oldItem == newItem
        }
    }
}
