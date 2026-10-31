package com.patreek.drivedash.home.carplay

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.content.res.AppCompatResources
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.core.prefs.BuiltInTileIconPreferenceRepository
import com.patreek.drivedash.core.util.resolveThemedIconPath
import com.patreek.drivedash.databinding.ItemGridSlotBinding
import com.patreek.drivedash.home.carplay.data.IconBitmapCache

private const val JIGGLE_ROTATION_DEGREES = 2.5f
private const val JIGGLE_DURATION_MS = 140L

class GridAdapter(
    private val packageManager: PackageManager,
    private val iconCache: IconBitmapCache,
    private val builtInTileIconPreferenceRepository: BuiltInTileIconPreferenceRepository,
    private val cellSizePx: Int,
    initialLabelColor: Int,
    private val onTileClick: (GridListItem) -> Unit,
    private val onTileLongClick: (GridListItem) -> Unit
) : ListAdapter<GridListItem, GridAdapter.ViewHolder>(DIFF) {

    private var labelColor: Int = initialLabelColor

    // Modalità riordino: long-press "prende in mano" una tile (vedi CarPlayHomeFragment),
    // tutte le celle tremano per segnalarlo e quella presa resta visibilmente attenuata finché
    // l'utente non tocca un'altra cella (sposta lì) o la stessa (apre modifica).
    private var jiggling = false
    private var pickedPosition: Int? = null

    /** Chiamato da GridPageAdapter quando cambia lo sfondo (nuova luminanza calcolata). */
    fun updateLabelColor(color: Int) {
        if (labelColor == color) return
        labelColor = color
        notifyItemRangeChanged(0, itemCount)
    }

    fun setJiggling(value: Boolean) {
        if (jiggling == value) return
        jiggling = value
        notifyItemRangeChanged(0, itemCount)
    }

    fun setPickedPosition(position: Int?) {
        if (pickedPosition == position) return
        pickedPosition = position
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
        applyGridJiggle(holder.itemView, jiggling)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        applyGridJiggle(holder.itemView, jiggling = false)
    }

    inner class ViewHolder(private val binding: ItemGridSlotBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: GridListItem) {
            binding.gridIcon.setLabelColor(labelColor)
            binding.root.alpha = if (item.position == pickedPosition) 0.35f else 1f
            when (item) {
                is GridListItem.BuiltIn -> bindBuiltIn(item)
                is GridListItem.AppSlot -> bindAppSlot(item)
            }
        }

        private fun bindBuiltIn(item: GridListItem.BuiltIn) {
            val app = item.app
            binding.gridIcon.setLabel(binding.root.context.getString(app.labelRes))
            val icon = resolveBuiltInIcon(binding.root.context, app)
            if (icon != null) binding.gridIcon.setIcon(icon) else binding.gridIcon.clearIcon()
            binding.root.setOnClickListener { onTileClick(item) }
            binding.root.setOnLongClickListener { onTileLongClick(item); true }
        }

        private fun bindAppSlot(item: GridListItem.AppSlot) {
            val slot = item.slot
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

            // Registrati sempre, anche per slot vuoti: in modalità riordino anche una cella
            // vuota è una destinazione valida (CarPlayHomeFragment decide cosa fare in base
            // allo stato — fuori da quella modalità uno slot vuoto resta un no-op al tap).
            binding.root.setOnClickListener { onTileClick(item) }
            binding.root.setOnLongClickListener { onTileLongClick(item); true }
        }

        private fun resolveAppIcon(slot: GridSlot): Bitmap? {
            val lightPath = slot.customIconPath
            if (slot.isCustomIcon && lightPath != null) {
                val path = resolveThemedIconPath(binding.root.context, lightPath, slot.customIconPathDark)!!
                return iconCache.loadCustomIconFromDisk(path, ICON_TARGET_PX)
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
                val darkPath = builtInTileIconPreferenceRepository.getIconPathDark(app)
                val path = resolveThemedIconPath(context, customPath, darkPath)!!
                iconCache.loadCustomIconFromDisk(path, ICON_TARGET_PX)?.let { return it }
            }
            app.defaultIconAsset?.let { light ->
                val asset = resolveThemedIconPath(context, light, app.defaultIconAssetDark)!!
                iconCache.loadAssetIcon(asset)?.let { return it }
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

/** Animazione "jiggle" applicata/rimossa dalle celle della griglia mentre la modalità
 * riordino è attiva (vedi CarPlayHomeFragment). */
private fun applyGridJiggle(view: View, jiggling: Boolean) {
    (view.tag as? ObjectAnimator)?.cancel()
    view.rotation = 0f
    if (!jiggling) {
        view.tag = null
        return
    }
    view.tag = ObjectAnimator.ofFloat(view, View.ROTATION, -JIGGLE_ROTATION_DEGREES, JIGGLE_ROTATION_DEGREES).apply {
        duration = JIGGLE_DURATION_MS
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        // Leggera variazione di fase tra le celle: altrimenti tremano tutte perfettamente
        // all'unisono, meno naturale del jiggle reale iOS/CarPlay.
        startDelay = (0..80).random().toLong()
        start()
    }
}
