package com.patreek.drivedash.home.carplay.wallpaper

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.core.wallpaper.CarPlayWallpaperVersion
import com.patreek.drivedash.core.wallpaper.HomeWallpaperLoader
import com.patreek.drivedash.databinding.ItemCarplayWallpaperVersionBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class CarPlayWallpaperVersionAdapter(
    private val scope: CoroutineScope,
    private val isNight: Boolean,
    private val onClick: (CarPlayWallpaperVersion) -> Unit
) : ListAdapter<CarPlayWallpaperVersion, CarPlayWallpaperVersionAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCarplayWallpaperVersionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position), scope, isNight, onClick)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.job?.cancel()
    }

    class ViewHolder(private val binding: ItemCarplayWallpaperVersionBinding) : RecyclerView.ViewHolder(binding.root) {
        var job: Job? = null

        fun bind(version: CarPlayWallpaperVersion, scope: CoroutineScope, isNight: Boolean, onClick: (CarPlayWallpaperVersion) -> Unit) {
            binding.versionLabel.text = version.label
            binding.versionThumbnail.setImageDrawable(null)
            val representative = version.wallpapers.firstOrNull()
            job?.cancel()
            if (representative != null) {
                val thumbPath = if (isNight) representative.thumbDark else representative.thumbLight
                job = scope.launch {
                    val bitmap = HomeWallpaperLoader.loadFromAssets(binding.root.context, thumbPath)
                    if (bitmap != null) binding.versionThumbnail.setImageBitmap(bitmap)
                }
            }
            binding.root.setOnClickListener { onClick(version) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<CarPlayWallpaperVersion>() {
            override fun areItemsTheSame(oldItem: CarPlayWallpaperVersion, newItem: CarPlayWallpaperVersion) =
                oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: CarPlayWallpaperVersion, newItem: CarPlayWallpaperVersion) =
                oldItem == newItem
        }
    }
}
