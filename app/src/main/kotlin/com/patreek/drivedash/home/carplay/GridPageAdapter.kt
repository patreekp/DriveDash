package com.patreek.drivedash.home.carplay

import android.content.pm.PackageManager
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.core.prefs.BuiltInTileIconPreferenceRepository
import com.patreek.drivedash.home.carplay.data.IconBitmapCache

const val GRID_PAGE_CAPACITY = GRID_SPAN_COUNT * 2 // 2 righe x 5 colonne, stile CarPlay reale

/**
 * Una pagina del ViewPager2 interno = una griglia statica 2x5 (10 tile). Il totale di
 * GridListItem (Maps tile + slot configurati) viene suddiviso in pagine di questa capacità;
 * i puntini di navigazione in basso riflettono il numero di pagine risultante.
 *
 * Ogni pagina è una RecyclerView ad altezza wrap_content (non match_parent), avvolta in un
 * FrameLayout con gravity=center: il blocco 2x5 resta centrato nello spazio disponibile
 * invece di restare incollato in alto a sinistra quando le icone sono piccole (slider
 * dimensione icone) o quando l'ultima pagina ha meno di 10 tile.
 */
class GridPageAdapter(
    private val packageManager: PackageManager,
    private val iconCache: IconBitmapCache,
    private val builtInTileIconPreferenceRepository: BuiltInTileIconPreferenceRepository,
    private val iconSizeDp: Int,
    initialLabelColor: Int,
    private val onTileClick: (GridListItem) -> Unit,
    private val onTileLongClick: (GridListItem) -> Unit,
    private val onPageCountChanged: (Int) -> Unit
) : RecyclerView.Adapter<GridPageAdapter.PageViewHolder>() {

    private var pages: List<List<GridListItem>> = emptyList()
    private var labelColor: Int = initialLabelColor
    private val livePageAdapters = mutableListOf<GridAdapter>()

    fun submitItems(items: List<GridListItem>) {
        val newPages = items.chunked(GRID_PAGE_CAPACITY).ifEmpty { listOf(emptyList()) }
        val pageCountChanged = newPages.size != pages.size
        pages = newPages
        notifyDataSetChanged() // cambi di pagina sono rari (configurazione griglia), ok un refresh pieno
        if (pageCountChanged) onPageCountChanged(pages.size)
    }

    /** Richiamato quando cambia la luminanza dello sfondo (nuovo wallpaper scelto o ricaricato):
     * aggiorna sia le pagine già vive sia il valore usato per quelle create in seguito. */
    fun setLabelColor(color: Int) {
        labelColor = color
        livePageAdapters.forEach { it.updateLabelColor(color) }
    }

    /** Modalità riordino (vedi CarPlayHomeFragment): tutte le pagine tremano insieme, e quella
     * presa in mano resta attenuata ovunque si trovi — anche su una pagina non visibile ora. */
    fun setJiggling(jiggling: Boolean) {
        livePageAdapters.forEach { it.setJiggling(jiggling) }
    }

    fun setPickedPosition(position: Int?) {
        livePageAdapters.forEach { it.setPickedPosition(position) }
    }

    override fun getItemCount(): Int = pages.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val context = parent.context
        val cellSizePx = (iconSizeDp * context.resources.displayMetrics.density).toInt()

        val recyclerView = RecyclerView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER
            )
            layoutManager = GridLayoutManager(context, GRID_SPAN_COUNT)
            setPadding(16.dp(context), 16.dp(context), 16.dp(context), 16.dp(context))
            clipToPadding = false
        }
        val pageAdapter = GridAdapter(
            packageManager, iconCache, builtInTileIconPreferenceRepository, cellSizePx, labelColor,
            onTileClick, onTileLongClick
        )
        livePageAdapters.add(pageAdapter)
        recyclerView.adapter = pageAdapter

        val host = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(recyclerView)
        }
        return PageViewHolder(host, pageAdapter)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        holder.pageAdapter.submitList(pages[position])
    }

    override fun onViewRecycled(holder: PageViewHolder) {
        livePageAdapters.remove(holder.pageAdapter)
    }

    class PageViewHolder(view: FrameLayout, val pageAdapter: GridAdapter) : RecyclerView.ViewHolder(view)
}

private fun Int.dp(context: android.content.Context): Int =
    (this * context.resources.displayMetrics.density).toInt()
