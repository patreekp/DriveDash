package com.patreek.drivedash.home.carplay

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.content.res.AppCompatResources
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.core.prefs.BuiltInTileIconPreferenceRepository
import com.patreek.drivedash.databinding.ItemGridSlotBinding
import com.patreek.drivedash.home.carplay.data.IconBitmapCache

class GridAdapter(
    private val packageManager: PackageManager,
    private val iconCache: IconBitmapCache,
    private val builtInTileIconPreferenceRepository: BuiltInTileIconPreferenceRepository,
    private val cellSizePx: Int,
    initialLabelColor: Int,
    private val onSlotClick: (GridSlot) -> Unit,
    private val onSlotLongClick: (GridSlot) -> Unit,
    private val onBuiltInClick: (BuiltInApp) -> Unit,
    private val onBuiltInLongClick: (BuiltInApp) -> Unit
) : ListAdapter<GridListItem, GridAdapter.ViewHolder>(DIFF) {

    private var labelColor: Int = initialLabelColor

    /** Chiamato da GridPageAdapter quando cambia lo sfondo (nuova luminanza calcolata). */
    fun updateLabelColor(color: Int) {
        if (labelColor == color) return
        labelColor = color
        notifyItemRangeChanged(0, itemCount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemGridSlotBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        // Dimensione regolabile dalle Impostazioni (la risoluzione dell'head unit finale può
        // differire da quella di sviluppo/test).
        binding.gridIcon.layoutParams = binding.gridIcon.layoutParams.apply { height = cellSizePx }
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemGridSlotBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: GridListItem) {
            binding.gridIcon.setLabelColor(labelColor)
            when (item) {
                is GridListItem.BuiltIn -> bindBuiltIn(item.app)
                is GridListItem.AppSlot -> bindAppSlot(item.slot)
            }
        }

        private fun bindBuiltIn(app: BuiltInApp) {
            binding.gridIcon.setLabel(binding.root.context.getString(app.labelRes))
            val icon = resolveBuiltInIcon(binding.root.context, app)
            if (icon != null) binding.gridIcon.setIcon(icon) else binding.gridIcon.clearIcon()
            binding.root.setOnClickListener { onBuiltInClick(app) }
            binding.root.setOnLongClickListener { onBuiltInLongClick(app); true }
        }

        private fun bindAppSlot(slot: GridSlot) {
            val label = slot.customLabel ?: slot.component?.let { component ->
                runCatching {
                    packageManager.getActivityInfo(component, 0).loadLabel(packageManager).toString()
                }.getOrNull()
            } ?: ""
            binding.gridIcon.setLabel(label)

            val icon = resolveAppIcon(slot)
            if (icon != null) {
                binding.gridIcon.setIcon(icon)
            } else {
                // Slot vuoto o icona non risolvibile: la view è riciclata da RecyclerView,
                // va esplicitamente svuotata per non mostrare l'icona di un item precedente.
                binding.gridIcon.clearIcon()
            }

            binding.root.setOnClickListener { if (!slot.isEmpty) onSlotClick(slot) }
            binding.root.setOnLongClickListener { onSlotLongClick(slot); true }
        }

        private fun resolveAppIcon(slot: GridSlot): Bitmap? {
            if (slot.isCustomIcon && slot.customIconPath != null) {
                return iconCache.loadCustomIconFromDisk(slot.customIconPath, ICON_TARGET_PX)
            }
            val component = slot.component ?: return null
            val cacheKey = component.flattenToString()
            iconCache.get(cacheKey)?.let { return it }
            val drawable = runCatching { packageManager.getActivityIcon(component) }.getOrNull() ?: return null
            val bitmap = drawable.toBitmap(ICON_TARGET_PX)
            iconCache.put(cacheKey, bitmap)
            return bitmap
        }

        private fun resolveBuiltInIcon(context: Context, app: BuiltInApp): Bitmap? {
            val customPath = builtInTileIconPreferenceRepository.getIconPath(app)
            if (customPath != null) {
                iconCache.loadCustomIconFromDisk(customPath, ICON_TARGET_PX)?.let { return it }
            }
            val cacheKey = "__builtin_${app.name}__"
            iconCache.get(cacheKey)?.let { return it }
            val drawable = AppCompatResources.getDrawable(context, app.iconRes) ?: return null
            val bitmap = drawable.toBitmap(ICON_TARGET_PX)
            iconCache.put(cacheKey, bitmap)
            return bitmap
        }
    }

    companion object {
        // Un po' più grande della dimensione cella di default: evita sfocatura quando lo
        // slider "dimensione icone" nelle Impostazioni è impostato oltre il default.
        private const val ICON_TARGET_PX = 192

        private val DIFF = object : DiffUtil.ItemCallback<GridListItem>() {
            override fun areItemsTheSame(oldItem: GridListItem, newItem: GridListItem): Boolean =
                when {
                    oldItem is GridListItem.BuiltIn && newItem is GridListItem.BuiltIn -> oldItem.app == newItem.app
                    oldItem is GridListItem.AppSlot && newItem is GridListItem.AppSlot ->
                        oldItem.slot.slotIndex == newItem.slot.slotIndex
                    else -> false
                }

            override fun areContentsTheSame(oldItem: GridListItem, newItem: GridListItem): Boolean =
                oldItem == newItem
        }
    }
}

private fun android.graphics.drawable.Drawable.toBitmap(sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    setBounds(0, 0, sizePx, sizePx)
    draw(canvas)
    return bitmap
}
