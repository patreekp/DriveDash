package com.patreek.drivedash.home.androidauto.wallpaper

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.core.util.loadBitmapFromAssets
import com.patreek.drivedash.core.wallpaper.AndroidAutoWallpaperEntry
import com.patreek.drivedash.databinding.ItemAndroidAutoWallpaperBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class AndroidAutoWallpaperAdapter(
    private val scope: CoroutineScope,
    private val onClick: (AndroidAutoWallpaperEntry) -> Unit
) : ListAdapter<AndroidAutoWallpaperEntry, AndroidAutoWallpaperAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAndroidAutoWallpaperBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position), scope, onClick)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.job?.cancel()
    }

    class ViewHolder(private val binding: ItemAndroidAutoWallpaperBinding) : RecyclerView.ViewHolder(binding.root) {
        var job: Job? = null

        fun bind(entry: AndroidAutoWallpaperEntry, scope: CoroutineScope, onClick: (AndroidAutoWallpaperEntry) -> Unit) {
            binding.wallpaperLabel.text = entry.label
            binding.wallpaperThumbnail.setImageDrawable(null)
            job?.cancel()
            job = scope.launch {
                val bitmap = loadBitmapFromAssets(binding.root.context, entry.thumbAssetPath)
                if (bitmap != null) binding.wallpaperThumbnail.setImageBitmap(bitmap)
            }
            binding.root.setOnClickListener { onClick(entry) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<AndroidAutoWallpaperEntry>() {
            override fun areItemsTheSame(oldItem: AndroidAutoWallpaperEntry, newItem: AndroidAutoWallpaperEntry) =
                oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: AndroidAutoWallpaperEntry, newItem: AndroidAutoWallpaperEntry) =
                oldItem == newItem
        }
    }
}
