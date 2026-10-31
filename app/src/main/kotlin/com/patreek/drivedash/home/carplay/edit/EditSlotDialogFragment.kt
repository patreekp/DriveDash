package com.patreek.drivedash.home.carplay.edit

import android.app.Dialog
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.databinding.DialogEditSlotBinding
import com.patreek.drivedash.home.carplay.GridSlot
import com.patreek.drivedash.home.carplay.drawer.AppDrawerActivity
import com.patreek.drivedash.home.carplay.drawer.selectedComponent
import com.patreek.drivedash.home.carplay.iconpack.IconPackPickerActivity
import kotlinx.coroutines.launch

class EditSlotDialogFragment : DialogFragment() {

    private var _binding: DialogEditSlotBinding? = null
    private val binding get() = _binding!!

    private var pendingComponent: ComponentName? = null
    private var pendingIconPath: String? = null
    private var pendingIconPathDark: String? = null
    private var pendingIsCustomIcon = false

    private val slotIndex: Int by lazy { requireArguments().getInt(ARG_SLOT_INDEX) }
    private val iconImportHelper by lazy { IconImportHelper(requireContext()) }

    private val pickApp = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.selectedComponent()?.let { component ->
            pendingComponent = component
            binding.pickedAppLabel.text = component.flattenToShortString()
        }
    }

    private val pickIcon = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        lifecycleScope.launch {
            val path = iconImportHelper.importIconFromUri(uri, "slot_$slotIndex.webp")
            if (path != null) {
                ServiceLocator.iconBitmapCache.evict(path)
                // Un'immagine dalla galleria non ha una variante scura abbinata: se lo slot
                // aveva prima un'icona del pacchetto integrato con quella coppia, qui va
                // esplicitamente dimenticata, altrimenti resterebbe salvata quella vecchia.
                pendingIconPathDark?.let { ServiceLocator.iconBitmapCache.evict(it) }
                pendingIconPath = path
                pendingIconPathDark = null
                pendingIsCustomIcon = true
            }
        }
    }

    private val pickIconFromPack = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data ?: return@registerForActivityResult
        val assetPath = IconPackPickerActivity.selectedAssetPath(data) ?: return@registerForActivityResult
        val darkAssetPath = IconPackPickerActivity.selectedAssetPathDark(data)
        lifecycleScope.launch {
            val path = iconImportHelper.importIconFromAsset(assetPath, "slot_$slotIndex.webp")
            if (path != null) {
                ServiceLocator.iconBitmapCache.evict(path)
                val darkPath = darkAssetPath?.let { iconImportHelper.importIconFromAsset(it, "slot_${slotIndex}_dark.webp") }
                darkPath?.let { ServiceLocator.iconBitmapCache.evict(it) }
                pendingIconPath = path
                pendingIconPathDark = darkPath
                pendingIsCustomIcon = true
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogEditSlotBinding.inflate(layoutInflater)

        binding.pickApp.setOnClickListener {
            pickApp.launch(AppDrawerActivity.launchIntent(requireContext(), selectionMode = true))
        }
        binding.pickIconPack.setOnClickListener {
            pickIconFromPack.launch(Intent(requireContext(), IconPackPickerActivity::class.java))
        }
        binding.pickCustomIcon.setOnClickListener {
            pickIcon.launch(arrayOf("image/*"))
        }

        // Precarica lo stato attuale dello slot: senza questo, salvare dopo aver modificato
        // solo l'etichetta cancellerebbe l'app/icona già assegnate (pendingComponent
        // partirebbe null).
        lifecycleScope.launch {
            val currentSlot = ServiceLocator.gridConfigRepository.getSlots()
                .firstOrNull { it.slotIndex == slotIndex } ?: return@launch
            pendingComponent = currentSlot.component
            pendingIconPath = currentSlot.customIconPath
            pendingIconPathDark = currentSlot.customIconPathDark
            pendingIsCustomIcon = currentSlot.isCustomIcon
            binding.labelInput.setText(currentSlot.customLabel)
            binding.pickedAppLabel.text = currentSlot.component?.flattenToShortString() ?: ""
        }

        return AlertDialog.Builder(requireContext())
            .setTitle(R.string.action_edit_slot)
            .setView(binding.root)
            .setPositiveButton(android.R.string.ok) { _, _ -> saveSlot() }
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.action_remove_app) { _, _ -> removeSlot() }
            .create()
    }

    private fun saveSlot() {
        lifecycleScope.launch {
            ServiceLocator.gridConfigRepository.updateSlot(
                GridSlot(
                    slotIndex = slotIndex,
                    component = pendingComponent,
                    customLabel = binding.labelInput.text?.toString()?.ifBlank { null },
                    customIconPath = pendingIconPath,
                    customIconPathDark = pendingIconPathDark,
                    isCustomIcon = pendingIsCustomIcon
                )
            )
        }
    }

    /** A differenza di Mappa/Musica/Calendario/Impostazioni (tile fisse), uno slot assegnato
     * dall'utente può sempre tornare vuoto — in vero CarPlay non esiste questa possibilità,
     * qui sì su richiesta esplicita. */
    private fun removeSlot() {
        if (pendingIsCustomIcon) {
            listOfNotNull(pendingIconPath, pendingIconPathDark).forEach { path ->
                ServiceLocator.iconBitmapCache.evict(path)
                runCatching { java.io.File(path).delete() }
            }
        }
        lifecycleScope.launch {
            ServiceLocator.gridConfigRepository.updateSlot(
                GridSlot(
                    slotIndex = slotIndex,
                    component = null,
                    customLabel = null,
                    customIconPath = null,
                    customIconPathDark = null,
                    isCustomIcon = false
                )
            )
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_SLOT_INDEX = "slot_index"

        fun newInstance(slotIndex: Int): EditSlotDialogFragment = EditSlotDialogFragment().apply {
            arguments = Bundle().apply { putInt(ARG_SLOT_INDEX, slotIndex) }
        }
    }
}
