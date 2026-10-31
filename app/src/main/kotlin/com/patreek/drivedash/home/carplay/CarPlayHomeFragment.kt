package com.patreek.drivedash.home.carplay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import android.view.ViewGroup.LayoutParams
import android.widget.ImageView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.viewpager2.widget.ViewPager2
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.util.SystemClockFormatter
import com.patreek.drivedash.core.util.resolveThemeColor
import com.patreek.drivedash.core.util.toLaunchIntent
import com.patreek.drivedash.core.wallpaper.WallpaperLuminance
import com.patreek.drivedash.core.wallpaper.applyHomeWallpaper
import com.patreek.drivedash.databinding.FragmentHomeCarplayBinding
import com.patreek.drivedash.home.carplay.drawer.AppDrawerActivity
import com.patreek.drivedash.home.carplay.edit.EditSlotDialogFragment
import com.patreek.drivedash.home.carplay.edit.IconImportHelper
import com.patreek.drivedash.home.carplay.iconpack.IconPackPickerActivity
import com.patreek.drivedash.home.common.SidebarIconShape
import com.patreek.drivedash.home.common.SidebarShortcutAdapter
import com.patreek.drivedash.settings.SettingsActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

const val GRID_SPAN_COUNT = 5
private const val DOCK_SLOT_COUNT = 3

class CarPlayHomeFragment : Fragment() {

    private var _binding: FragmentHomeCarplayBinding? = null
    private val binding get() = _binding!!

    private lateinit var pagerAdapter: GridPageAdapter
    private lateinit var dockAdapter: SidebarShortcutAdapter
    private var appliedIconSizeDp: Int = -1
    private var appliedAutoIconTheme: Boolean = false
    private var lastItems: List<GridListItem> = emptyList()

    // Modalità riordino: long-press su una tile non vuota la "prende in mano" (vedi
    // onTileLongClick) — non-null finché l'utente non tocca un'altra cella (sposta lì), la
    // stessa (apre modifica) o "Annulla". Lo swipe tra pagine resta quello normale in ogni
    // momento: niente intercettazione di touch custom, solo normali click/long-click.
    private var moveModeTarget: GridListItem? = null

    // Colore etichette della griglia: segue la luminanza dello sfondo scelto (bianco su sfondi
    // scuri, nero su sfondi chiari), non il tema dell'app — vedi onStart()/setupGridPager().
    // Inizializzato subito in onViewCreated, prima di qualunque bind, con un fallback sul tema
    // (nessuno sfondo ancora caricato in quel momento).
    private var currentLabelColor: Int = android.graphics.Color.BLACK

    private val iconImportHelper by lazy { IconImportHelper(requireContext()) }
    private var pendingBuiltInIconEdit: BuiltInApp? = null

    private val pickIconForBuiltIn = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data ?: return@registerForActivityResult
        val assetPath = IconPackPickerActivity.selectedAssetPath(data) ?: return@registerForActivityResult
        val darkAssetPath = IconPackPickerActivity.selectedAssetPathDark(data)
        val app = pendingBuiltInIconEdit ?: return@registerForActivityResult
        lifecycleScope.launch {
            val path = iconImportHelper.importIconFromAsset(assetPath, "builtin_${app.name}.webp")
            if (path != null) {
                ServiceLocator.iconBitmapCache.evict(path)
                val darkPath = darkAssetPath?.let { iconImportHelper.importIconFromAsset(it, "builtin_${app.name}_dark.webp") }
                darkPath?.let { ServiceLocator.iconBitmapCache.evict(it) }
                ServiceLocator.builtInTileIconPreferenceRepository.setIconPath(app, path, darkPath)
                setupGridPager()
            }
        }
    }

    private val timeTickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshClock()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeCarplayBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        currentLabelColor = requireContext().resolveThemeColor(R.attr.colorOnSurface)

        binding.gridPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updatePageIndicator(position)
            }
        })

        binding.cancelMoveButton.setOnClickListener { exitMoveMode() }
        setupGridPager()

        dockAdapter = SidebarShortcutAdapter(
            packageManager = requireContext().packageManager,
            iconCache = ServiceLocator.iconBitmapCache,
            iconShape = SidebarIconShape.ROUNDED_SQUARE, // "squircle" stile Apple, solo qui
            onClick = ::launchSlot
        )
        binding.sidebarDock.layoutManager = LinearLayoutManager(requireContext())
        binding.sidebarDock.adapter = dockAdapter

        binding.openAppDrawer.setOnClickListener {
            startActivity(AppDrawerActivity.launchIntent(requireContext(), selectionMode = false))
        }

        // Caricamento config griglia asincrono, SOLO quando la vista è visibile: nessuna
        // query Room nel path di cold start di MainActivity.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                ServiceLocator.gridConfigRepository.observeGridItems().collect { items ->
                    lastItems = items
                    pagerAdapter.submitItems(items)
                    dockAdapter.submitList(
                        items.filterIsInstance<GridListItem.AppSlot>()
                            .map { it.slot }
                            .filter { !it.isEmpty }
                            .take(DOCK_SLOT_COUNT)
                    )
                }
            }
        }
    }

    /**
     * (Ri)crea l'adapter delle pagine con la dimensione icone corrente. ViewPager2 ricostruisce
     * le pagine (RecyclerView) da zero tramite onCreateViewHolder quando gli si assegna un
     * nuovo adapter — modo più semplice e comunque economico (evento raro, non in un path
     * critico) rispetto a mutare le celle di pagine già create.
     */
    private fun setupGridPager() {
        appliedIconSizeDp = ServiceLocator.carPlayIconSizePreferenceRepository.getIconSizeDp()
        appliedAutoIconTheme = ServiceLocator.iconThemePreferenceRepository.isAutoIconThemeEnabled()
        pagerAdapter = GridPageAdapter(
            packageManager = requireContext().packageManager,
            iconCache = ServiceLocator.iconBitmapCache,
            builtInTileIconPreferenceRepository = ServiceLocator.builtInTileIconPreferenceRepository,
            iconSizeDp = appliedIconSizeDp,
            initialLabelColor = currentLabelColor,
            onTileClick = ::onTileClick,
            onTileLongClick = ::onTileLongClick,
            onPageCountChanged = ::rebuildPageIndicator
        )
        // setupGridPager() ricrea le pagine da zero (vedi commento sopra): un eventuale
        // riordino in corso (cambio dimensione icone dalle Impostazioni a metà gesto, raro)
        // non ha più celle vive su cui restare visivamente attivo — esce pulito invece di
        // lasciare lo stato interno disallineato dalla UI.
        if (moveModeTarget != null) exitMoveMode()
        binding.gridPager.adapter = pagerAdapter
        pagerAdapter.submitItems(lastItems)
    }

    /** Tap su una tile: comportamento normale (apri/lancia) fuori dalla modalità riordino;
     * se invece una tile è "in mano" (vedi onTileLongClick), il tap diventa un bersaglio —
     * sulla stessa tile presa riapre la modifica, su un'altra la sposta lì. */
    private fun onTileClick(item: GridListItem) {
        val picked = moveModeTarget
        if (picked != null) {
            val from = picked.position
            val to = item.position
            exitMoveMode()
            if (from == to) {
                editItem(picked)
            } else {
                viewLifecycleOwner.lifecycleScope.launch { ServiceLocator.gridConfigRepository.moveTile(from, to) }
            }
            return
        }
        when (item) {
            is GridListItem.BuiltIn -> launchBuiltIn(item.app)
            is GridListItem.AppSlot -> if (!item.slot.isEmpty) launchSlot(item.slot)
        }
    }

    /** Long-press: su uno slot vuoto resta "assegna un'app" come sempre (niente da spostare).
     * Su una tile non vuota entra in modalità riordino — vedi onTileClick per cosa succede poi. */
    private fun onTileLongClick(item: GridListItem) {
        if (moveModeTarget != null) return // già in modalità riordino, ignora altri long-press
        if (item is GridListItem.AppSlot && item.slot.isEmpty) {
            onEmptySlotLongClick(item.slot)
            return
        }
        moveModeTarget = item
        pagerAdapter.setJiggling(true)
        pagerAdapter.setPickedPosition(item.position)
        binding.cancelMoveButton.visibility = View.VISIBLE
    }

    private fun exitMoveMode() {
        moveModeTarget = null
        pagerAdapter.setJiggling(false)
        pagerAdapter.setPickedPosition(null)
        _binding?.cancelMoveButton?.visibility = View.GONE
    }

    /** Cella vuota: oltre ad "assegna un'app", propone i widget integrati non presenti in
     * griglia (rimossi in precedenza) — unico modo per riaggiungerli alla home. */
    private fun onEmptySlotLongClick(slot: GridSlot) {
        val onGrid = lastItems.filterIsInstance<GridListItem.BuiltIn>().map { it.app }.toSet()
        val missing = BuiltInApp.values().filter { it !in onGrid }
        if (missing.isEmpty()) {
            editSlot(slot)
            return
        }
        val labels = listOf(getString(R.string.action_pick_app)) +
            missing.map { getString(R.string.action_add_widget, getString(it.labelRes)) }
        AlertDialog.Builder(requireContext())
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == 0) {
                    editSlot(slot)
                } else {
                    val app = missing[which - 1]
                    viewLifecycleOwner.lifecycleScope.launch {
                        ServiceLocator.gridConfigRepository.placeBuiltIn(slot.slotIndex, app)
                    }
                }
            }
            .show()
    }

    private fun editItem(item: GridListItem) {
        when (item) {
            is GridListItem.BuiltIn -> editBuiltIn(item)
            is GridListItem.AppSlot -> editSlot(item.slot)
        }
    }

    private fun launchBuiltIn(app: BuiltInApp) {
        val activityClass = when (app) {
            BuiltInApp.MAPS -> com.patreek.drivedash.home.androidauto.map.MapActivity::class.java
            BuiltInApp.MUSIC -> com.patreek.drivedash.home.carplay.music.MusicActivity::class.java
            BuiltInApp.CALENDAR -> com.patreek.drivedash.home.carplay.calendar.CalendarActivity::class.java
            BuiltInApp.SETTINGS -> SettingsActivity::class.java
        }
        startActivity(Intent(requireContext(), activityClass))
    }

    /** Modifica di un widget integrato: a differenza degli slot app non cambia l'app assegnata,
     * solo l'icona (vedi BuiltInTileIconPreferenceRepository) — oppure lo toglie dalla home
     * (riaggiungibile da una cella vuota, vedi onEmptySlotLongClick). Impostazioni non è
     * rimovibile: sulla home CarPlay è l'unico accesso alle impostazioni. */
    private fun editBuiltIn(item: GridListItem.BuiltIn) {
        val app = item.app
        pendingBuiltInIconEdit = app
        val actions = mutableListOf(getString(R.string.action_pick_icon_pack), getString(R.string.action_reset_default_icon))
        if (app != BuiltInApp.SETTINGS) actions += getString(R.string.action_remove_from_home)
        AlertDialog.Builder(requireContext())
            .setTitle(app.labelRes)
            .setItems(actions.toTypedArray()) { _, which ->
                when (which) {
                    0 -> pickIconForBuiltIn.launch(Intent(requireContext(), IconPackPickerActivity::class.java))
                    1 -> {
                        ServiceLocator.builtInTileIconPreferenceRepository.clearIconPath(app)
                        setupGridPager()
                    }
                    2 -> viewLifecycleOwner.lifecycleScope.launch {
                        ServiceLocator.gridConfigRepository.removeBuiltIn(item.position)
                    }
                }
            }
            .show()
    }

    private fun launchSlot(slot: GridSlot) {
        val component = slot.component ?: return
        startActivity(component.toLaunchIntent())
    }

    private fun editSlot(slot: GridSlot) {
        EditSlotDialogFragment.newInstance(slot.slotIndex).show(childFragmentManager, "edit_slot")
    }

    private fun refreshClock() {
        binding.clockText.text = SystemClockFormatter.formatTime()
    }

    /** Ricostruisce i puntini quando cambia il numero di pagine (raro: solo a config griglia cambiata). */
    private fun rebuildPageIndicator(pageCount: Int) {
        val container = binding.pageIndicator
        container.removeAllViews()
        if (pageCount <= 1) return // una sola pagina: nessun indicatore necessario
        val currentPage = binding.gridPager.currentItem
        repeat(pageCount) { index ->
            val dot = ImageView(requireContext()).apply {
                layoutParams = android.view.ViewGroup.MarginLayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT
                ).apply { setMargins(4, 0, 4, 0) }
                setImageResource(if (index == currentPage) R.drawable.dot_selected else R.drawable.dot_unselected)
            }
            container.addView(dot)
        }
    }

    private fun updatePageIndicator(selectedPosition: Int) {
        val container = binding.pageIndicator
        for (i in 0 until container.childCount) {
            (container.getChildAt(i) as? ImageView)?.setImageResource(
                if (i == selectedPosition) R.drawable.dot_selected else R.drawable.dot_unselected
            )
        }
    }

    override fun onStart() {
        super.onStart()
        // Ricaricato a ogni onStart (non solo onViewCreated): l'utente può aver cambiato o
        // rimosso lo sfondo dalle Impostazioni senza che questo Fragment venga ricreato. Le
        // etichette della griglia seguono la luminanza del nuovo sfondo, non il tema dell'app.
        lifecycleScope.launch {
            val bitmap = binding.wallpaper.applyHomeWallpaper()
            currentLabelColor = if (bitmap != null) {
                val isDarkWallpaper = WallpaperLuminance.isDark(bitmap)
                val colorRes = if (isDarkWallpaper) R.color.carplayLabelOnDarkWallpaper else R.color.carplayLabelOnLightWallpaper
                ContextCompat.getColor(requireContext(), colorRes)
            } else {
                requireContext().resolveThemeColor(R.attr.colorOnSurface)
            }
            pagerAdapter.setLabelColor(currentLabelColor)
        }
        requireContext().registerReceiver(timeTickReceiver, IntentFilter(Intent.ACTION_TIME_TICK))
        refreshClock()

        // L'utente può aver cambiato lo slider "dimensione icone" dalle Impostazioni: se
        // diverso da quello applicato, ricostruisce l'adapter delle pagine con la nuova
        // dimensione (vedi setupGridPager()).
        if (ServiceLocator.carPlayIconSizePreferenceRepository.getIconSizeDp() != appliedIconSizeDp) {
            setupGridPager()
        }

        // Stesso discorso per "tema icone automatico": ricostruisce la griglia e forza il
        // mini-dock a riprendere le icone (il suo GridSlot non cambia, solo quale variante
        // chiara/scura va mostrata — niente a cui DiffUtil possa reagire da solo).
        val autoIconTheme = ServiceLocator.iconThemePreferenceRepository.isAutoIconThemeEnabled()
        if (autoIconTheme != appliedAutoIconTheme) {
            setupGridPager()
            dockAdapter.notifyItemRangeChanged(0, dockAdapter.itemCount)
        }
    }

    override fun onStop() {
        super.onStop()
        runCatching { requireContext().unregisterReceiver(timeTickReceiver) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        moveModeTarget = null
        _binding = null
    }
}
