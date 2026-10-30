package com.patreek.drivedash.obd.dtc

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.databinding.FragmentDtcBinding
import kotlinx.coroutines.launch

/**
 * Lettura (mode 03) e reset (mode 04) dei codici diagnostici, riusa la connessione già aperta
 * dalla dashboard OBD. Mostrata come dialog fullscreen sopra la dashboard (non una pagina
 * separata del ViewPager2), per riusare senza complicazioni il ciclo di vita/connessione
 * già attivi.
 */
class DtcFragment : DialogFragment(R.style.Theme_DriveDash_FullscreenDialog) {

    private var _binding: FragmentDtcBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDtcBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.refresh.setOnClickListener { readDtc() }
        binding.resetDtc.setOnClickListener { confirmReset() }
        readDtc()
    }

    private fun readDtc() {
        lifecycleScope.launch {
            val raw = ServiceLocator.elmBluetoothManager.sendCommand("03") ?: return@launch
            // Risposta mode 03: "43" (echo) seguito direttamente da coppie di byte DTC,
            // niente PID intermedio come nelle risposte mode 01 (vedi ElmResponseParser).
            val dataBytes = raw.replace("\r", " ").trim().split(Regex("\\s+"))
                .filter { it.isNotBlank() && it != ">" && !it.equals("43", ignoreCase = true) }
                .mapNotNull { it.toIntOrNull(16) }
            val codes = DtcDecoder.decode(dataBytes)
            binding.dtcList.adapter = ArrayAdapter(
                requireContext(), android.R.layout.simple_list_item_1, codes.ifEmpty { listOf("—") }
            )
        }
    }

    private fun confirmReset() {
        AlertDialog.Builder(requireContext())
            .setMessage(R.string.obd_confirm_reset_dtc)
            .setPositiveButton(android.R.string.ok) { _, _ -> resetDtc() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun resetDtc() {
        lifecycleScope.launch {
            ServiceLocator.elmBluetoothManager.sendCommand("04")
            readDtc()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
