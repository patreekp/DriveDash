package com.patreek.drivedash.home.common

import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.core.util.resolveThemedIconPath
import com.patreek.drivedash.core.util.withRoundedCorners
import com.patreek.drivedash.databinding.ItemSidebarShortcutBinding
import com.patreek.drivedash.home.carplay.GridSlot
import com.patreek.drivedash.home.carplay.data.IconBitmapCache

private const val ICON_TARGET_PX = 96

enum class SidebarIconShape { NATIVE, ROUNDED_SQUARE }

/**
 * Riusa lo stesso modello dati (GridSlot) e la stessa cache icone della home CarPlay.
 * Condiviso tra entrambe le home (sidebar Android Auto + mini-dock CarPlay) — [iconShape]
 * permette alla sola home CarPlay di forzare lo "squircle" stile Apple, senza alterare la
 * cache icone condivisa (il bitmap arrotondato è una copia locale, mai ricacheata sotto la
 * stessa chiave usata dalla griglia principale).
 */
class SidebarShortcutAdapter(
    private val packageManager: PackageManager,
    private val iconCache: IconBitmapCache,
    private val iconShape: SidebarIconShape = SidebarIconShape.NATIVE,
    private val onClick: (GridSlot) -> Unit
) : ListAdapter<GridSlot, SidebarShortcutAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSidebarShortcutBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemSidebarShortcutBinding) :
        RecyclerView.ViewHolder(binding.root) {

        // Raggio come FRAZIONE della dimensione del bitmap (non dp fissi convertiti in px in
        // base alla densità del device): un valore dp fisso applicato a un bitmap di dimensione
        // fissa (ICON_TARGET_PX) risultava in un raggio relativo diverso su ogni device — su
        // schermi ad alta densità (20dp -> molti più px di quanto servisse su un bitmap di soli
        // 96px) l'angolo arrotondato finiva per coprire quasi tutto il bitmap, risultando
        // visivamente un cerchio invece di uno "squircle" stile CarPlay.
        private val cornerRadiusPx = ICON_TARGET_PX * 0.22f

        fun bind(slot: GridSlot) {
            val component = slot.component
            if (component == null) {
                binding.shortcutIcon.setImageDrawable(null)
                binding.root.setOnClickListener(null)
                return
            }
            val bitmap = resolveIcon(slot, component)

            val displayBitmap = if (iconShape == SidebarIconShape.ROUNDED_SQUARE) {
                bitmap?.withRoundedCorners(cornerRadiusPx)
            } else {
                bitmap
            }
            displayBitmap?.let { binding.shortcutIcon.setImageBitmap(it) }
            binding.root.setOnClickListener { onClick(slot) }
        }

        /** Stessa priorità di GridAdapter.resolveAppIcon: icona custom (se impostata nel
         * launcher) prima dell'icona di sistema — senza questo controllo, il mini-dock
         * mostrava sempre l'icona dell'app anche quando l'utente ne aveva scelta una custom. */
        private fun resolveIcon(slot: GridSlot, component: ComponentName): Bitmap? {
            val lightPath = slot.customIconPath
            if (slot.isCustomIcon && lightPath != null) {
                val path = resolveThemedIconPath(binding.root.context, lightPath, slot.customIconPathDark)!!
                iconCache.loadCustomIconFromDisk(path, ICON_TARGET_PX)?.let { return it }
            }
            val cacheKey = component.flattenToString()
            return iconCache.get(cacheKey) ?: runCatching {
                packageManager.getActivityIcon(component).toBitmap(ICON_TARGET_PX)
            }.getOrNull()?.also { iconCache.put(cacheKey, it) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<GridSlot>() {
            override fun areItemsTheSame(oldItem: GridSlot, newItem: GridSlot) = oldItem.slotIndex == newItem.slotIndex
            override fun areContentsTheSame(oldItem: GridSlot, newItem: GridSlot) = oldItem == newItem
        }
    }
}

private fun Drawable.toBitmap(sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    setBounds(0, 0, sizePx, sizePx)
    draw(canvas)
    return bitmap
}
