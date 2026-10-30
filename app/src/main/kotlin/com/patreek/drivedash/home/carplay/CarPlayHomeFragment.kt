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
    private var appliedIconSizeDp: Int = -1
    private var lastSlots: List<GridSlot> = emptyList()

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
        val assetPath = result.data?.let { IconPackPickerActivity.selectedAssetPath(it) } ?: return@registerForActivityResult
        val app = pendingBuiltInIconEdit ?: return@registerForActivityResult
        lifecycleScope.launch {
            val path = iconImportHelper.importIconFromAsset(assetPath, "builtin_${app.name}.webp")
            if (path != null) {
                ServiceLocator.iconBitmapCache.evict(path)
                ServiceLocator.builtInTileIconPreferenceRepository.setIconPath(app, path)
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
        setupGridPager()

        val dockAdapter = SidebarShortcutAdapter(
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
                ServiceLocator.gridConfigRepository.observeSlots().collect { slots ->
                    lastSlots = slots
                    pagerAdapter.submitItems(gridItems(slots))
                    dockAdapter.submitList(slots.filter { !it.isEmpty }.take(DOCK_SLOT_COUNT))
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
        pagerAdapter = GridPageAdapter(
            packageManager = requireContext().packageManager,
            iconCache = ServiceLocator.iconBitmapCache,
            builtInTileIconPreferenceRepository = ServiceLocator.builtInTileIconPreferenceRepository,
            iconSizeDp = appliedIconSizeDp,
            initialLabelColor = currentLabelColor,
            onSlotClick = ::launchSlot,
            onSlotLongClick = ::editSlot,
            onBuiltInClick = ::launchBuiltIn,
            onBuiltInLongClick = ::editBuiltInIcon,
            onPageCountChanged = ::rebuildPageIndicator
        )
        binding.gridPager.adapter = pagerAdapter
        pagerAdapter.submitItems(gridItems(lastSlots))
    }

    /** Mappa/Musica/Calendario in testa, slot configurati dall'utente nel mezzo, Impostazioni
     * in coda — stesso ordine del mockup di riferimento (mockCarPlay.png). */
    private fun gridItems(slots: List<GridSlot>): List<GridListItem> =
        listOf(BuiltInApp.MAPS, BuiltInApp.MUSIC, BuiltInApp.CALENDAR).map { GridListItem.BuiltIn(it) } +
            slots.map { GridListItem.AppSlot(it) } +
            GridListItem.BuiltIn(BuiltInApp.SETTINGS)

    private fun launchBuiltIn(app: BuiltInApp) {
        val activityClass = when (app) {
            BuiltInApp.MAPS -> com.patreek.drivedash.home.androidauto.map.MapActivity::class.java
            BuiltInApp.MUSIC -> com.patreek.drivedash.home.carplay.music.MusicActivity::class.java
            BuiltInApp.CALENDAR -> com.patreek.drivedash.home.carplay.calendar.CalendarActivity::class.java
            BuiltInApp.SETTINGS -> SettingsActivity::class.java
        }
        startActivity(Intent(requireContext(), activityClass))
    }

    /** Long-press su Mappa/Musica/Calendario: a differenza degli slot app, queste tile non
     * cambiano l'app assegnata, solo l'icona (vedi BuiltInTileIconPreferenceRepository). */
    private fun editBuiltInIcon(app: BuiltInApp) {
        pendingBuiltInIconEdit = app
        AlertDialog.Builder(requireContext())
            .setTitle(app.labelRes)
            .setItems(arrayOf(getString(R.string.action_pick_icon_pack), getString(R.string.action_reset_default_icon))) { _, which ->
                if (which == 0) {
                    pickIconForBuiltIn.launch(Intent(requireContext(), IconPackPickerActivity::class.java))
                } else {
                    ServiceLocator.builtInTileIconPreferenceRepository.clearIconPath(app)
                    setupGridPager()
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
    }

    override fun onStop() {
        super.onStop()
        runCatching { requireContext().unregisterReceiver(timeTickReceiver) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
