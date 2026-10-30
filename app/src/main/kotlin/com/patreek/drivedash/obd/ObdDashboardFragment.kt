package com.patreek.drivedash.obd

import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.ui.PercentPositionLayout
import com.patreek.drivedash.core.util.SystemClockFormatter
import com.patreek.drivedash.databinding.FragmentObdDashboardBinding
import com.patreek.drivedash.obd.bluetooth.ConnectionState
import com.patreek.drivedash.obd.bluetooth.ElmProtocolInitializer
import com.patreek.drivedash.obd.bluetooth.ObdDevicePreference
import com.patreek.drivedash.obd.dtc.DtcFragment
import com.patreek.drivedash.obd.layout.ObdDashboardLayoutConfig
import com.patreek.drivedash.obd.polling.ObdValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DATE_TIME_TICK_MS = 30_000L

// Tetto massimo dell'autosize: senza questo, il default (fino a ~112sp) riempie quasi
// sempre il riquadro al massimo consentito, risultando enorme sugli schermi ad alta
// densità (es. telefoni). Il box resta comunque una % del canvas (quindi scala già con
// lo sfondo su qualunque risoluzione) — qui limitiamo solo quanto IN PIÙ l'autosize può
// crescere dentro quel box, restando però sempre dinamico/proporzionale, non fisso.
private const val FIELD_TEXT_MIN_SP = 10
private const val FIELD_TEXT_MAX_SP = 32

// Override per campo: boxFuelRail ha un box piccolo ma valori a volte lunghi (es. "350.5"),
// quindi col tetto generale di 32sp risultava visivamente più grande degli altri campi simili.
// boxGear invece va MAGGIORATO rispetto agli altri: è il dato più importante della dash.
private val FIELD_TEXT_MAX_SP_OVERRIDES = mapOf(
    "boxFuelRail" to 20,
    "boxGear" to 44
)

/**
 * Pagina 1 del ViewPager2, istanziata lazy da MainPagerAdapter. Layout "a immagine": sfondo
 * custom (disegnato dall'utente con l'editor visuale) + valori testuali posizionati sopra
 * secondo assets/obd_dashboard_layout.json — nessun box/bordo disegnato da noi, il bordo
 * "fieldset" è già nell'immagine. Bluetooth/ECU reale SOLO se l'utente ha disattivato la
 * modalità mock in Impostazioni, e comunque solo in onStart() — mai al cold start.
 *
 * Tema: le due varianti (sfondo, colore testo, colore di riempimento del letterbox attorno
 * all'immagine quando l'aspect ratio dello schermo non coincide con quello del canvas) sono
 * scelte esplicitamente in codice da [effectiveIsDark], non dalla risoluzione automatica
 * giorno/notte delle risorse — serve per poter offrire un tap di anteprima che mostra l'altra
 * variante SENZA toccare l'impostazione di tema reale dell'app (vedi [previewFlipped]).
 */
class ObdDashboardFragment : Fragment() {

    private var _binding: FragmentObdDashboardBinding? = null
    private val binding get() = _binding!!
    private val fieldViews = mutableMapOf<String, TextView>()
    private var background: ImageView? = null

    /** Anteprima temporanea (tap sulla dash): non persistita, non tocca il tema dell'app. */
    private var previewFlipped = false

    private val systemIsDark: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private val effectiveIsDark: Boolean
        get() = systemIsDark xor previewFlipped

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentObdDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        buildDashboard()

        binding.openDtc.setOnClickListener {
            DtcFragment().show(childFragmentManager, "dtc")
        }
        binding.dashCanvas.setOnClickListener {
            previewFlipped = !previewFlipped
            applyTheme()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { observeConnectionState() }
                launch { observeSnapshot() }
                launch { tickDateTime() }
            }
        }
    }

    /** Costruisce lo sfondo + i 14 campi testuali dal file JSON data-driven (geometria fissa,
     * identica per entrambi i temi — vedi obd_dashboard_layout.json). Il tema vero e proprio
     * (immagine/colori) è applicato subito dopo da [applyTheme]. */
    private fun buildDashboard() {
        val config = ObdDashboardLayoutConfig.load(requireContext())
        val dashCanvas = binding.dashCanvas

        (dashCanvas.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            lp.dimensionRatio = "${config.canvasWidth}:${config.canvasHeight}"
            dashCanvas.layoutParams = lp
        }

        background = ImageView(requireContext()).apply { scaleType = ImageView.ScaleType.FIT_XY }
        dashCanvas.addView(background)

        fieldViews.clear()
        config.fields.forEach { (id, rect) ->
            val textView = TextView(requireContext()).apply {
                gravity = Gravity.CENTER
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                maxLines = 1
                val maxSp = FIELD_TEXT_MAX_SP_OVERRIDES[id] ?: FIELD_TEXT_MAX_SP
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    this, FIELD_TEXT_MIN_SP, maxSp, 1, TypedValue.COMPLEX_UNIT_SP
                )
            }
            dashCanvas.addPercentChild(textView, rect.x, rect.y, rect.w, rect.h)
            fieldViews[id] = textView
        }

        // Stato iniziale "nessun dato" per ogni campo (tranne data/ora, impostate subito da
        // tickDateTime): senza questo, finché non arriva il primo snapshot i campi restavano
        // vuoti invece di mostrare il placeholder — specialmente evidente in modalità reale se
        // la connessione alla centralina non va mai a buon fine.
        clearFieldsToUnavailable()

        applyTheme()
    }

    /** Applica sfondo, colore testo e fill del letterbox per [effectiveIsDark] — richiamata
     * all'avvio e a ogni tap di anteprima, senza ricostruire il layout dei campi. */
    private fun applyTheme() {
        val isDark = effectiveIsDark
        val bgRes = if (isDark) R.drawable.obd_dashboard_bg_dark else R.drawable.obd_dashboard_bg_light
        background?.setImageDrawable(ContextCompat.getDrawable(requireContext(), bgRes))

        val textColorRes = if (isDark) R.color.obdFieldTextDark else R.color.obdFieldTextLight
        val textColor = ContextCompat.getColor(requireContext(), textColorRes)
        fieldViews.values.forEach { it.setTextColor(textColor) }

        val fillRes = if (isDark) R.color.obdLetterboxFillDark else R.color.obdLetterboxFillLight
        binding.root.setBackgroundColor(ContextCompat.getColor(requireContext(), fillRes))
    }

    override fun onStart() {
        super.onStart()
        val useMock = ServiceLocator.obdModePreferenceRepository.isMockEnabled()
        if (useMock) {
            // Nessuna comunicazione Bluetooth/ECU in modalità mock, per scelta esplicita
            // dell'utente (prudenza verso il veicolo) — vedi ObdModePreferenceRepository.
            binding.connectionStatus.text = getString(R.string.obd_mock)
            ServiceLocator.obdPollingManager.start(lifecycleScope, useMock = true)
            return
        }
        val deviceAddress = ObdDevicePreference.get(requireContext())
        if (deviceAddress != null) {
            lifecycleScope.launch {
                ServiceLocator.elmBluetoothManager.connect(deviceAddress)
                if (ElmProtocolInitializer(ServiceLocator.elmBluetoothManager).initialize()) {
                    ServiceLocator.obdPollingManager.start(lifecycleScope, useMock = false)
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        ServiceLocator.obdPollingManager.stop()
        if (!ServiceLocator.obdModePreferenceRepository.isMockEnabled()) {
            lifecycleScope.launch { ServiceLocator.elmBluetoothManager.disconnect() }
        }
    }

    private suspend fun observeConnectionState() {
        if (ServiceLocator.obdModePreferenceRepository.isMockEnabled()) return // stato fisso "mock", vedi onStart()
        ServiceLocator.elmBluetoothManager.state.collect { state ->
            binding.connectionStatus.text = getString(
                when (state) {
                    is ConnectionState.Disconnected -> R.string.obd_disconnected
                    is ConnectionState.Connecting, is ConnectionState.Initializing -> R.string.obd_connecting
                    is ConnectionState.Connected -> R.string.obd_connected
                    is ConnectionState.Error -> R.string.obd_error
                }
            )
            // Finché non si è EFFETTIVAMENTE connessi (mai connesso, in corso, caduto a metà
            // sessione...) i campi mostrano "non disponibile" invece dell'ultimo valore letto:
            // senza questo, una connessione persa a metà sessione avrebbe lasciato in mostra
            // l'ultimo dato noto come se fosse ancora valido — fuorviante, specialmente per
            // velocità/giri motore.
            if (state !is ConnectionState.Connected) {
                clearFieldsToUnavailable()
            }
        }
    }

    private fun clearFieldsToUnavailable() {
        val placeholder = getString(R.string.obd_value_unavailable)
        fieldViews.forEach { (id, view) ->
            if (id != "boxDate" && id != "boxTime") view.text = placeholder
        }
    }

    private suspend fun observeSnapshot() {
        ServiceLocator.obdPollingManager.snapshot.collect { snapshot ->
            bindField("boxFuelRail", snapshot["fuel_rail_pressure"])
            bindField("boxIntake", snapshot["intake_pressure"])
            bindField("boxGear", snapshot["gear"])
            bindField("boxLoad", snapshot["engine_load"])
            bindField("boxMaf", snapshot["maf_rate"])
            bindField("boxSpeed", snapshot["vehicle_speed"])
            bindField("boxRpm", snapshot["engine_rpm"])
            bindField("boxTAmbient", snapshot["ambient_air_temp"])
            bindField("boxTOil", snapshot["oil_temp"])
            bindField("boxTWater", snapshot["coolant_temp"])
            bindField("boxFuelPr", snapshot["fuel_pressure"])
            bindField("boxFuelLevel", snapshot["fuel_level"])
        }
    }

    private suspend fun tickDateTime() {
        while (true) {
            fieldViews["boxDate"]?.text = SystemClockFormatter.formatDate()
            fieldViews["boxTime"]?.text = SystemClockFormatter.formatTime()
            delay(DATE_TIME_TICK_MS)
        }
    }

    private fun bindField(id: String, value: ObdValue?) {
        val text = when (value) {
            is ObdValue.Numeric -> value.value.toInt().toString()
            is ObdValue.Text -> value.value
            null -> getString(R.string.obd_value_unavailable)
        }
        fieldViews[id]?.text = text
    }

    override fun onDestroyView() {
        super.onDestroyView()
        fieldViews.clear()
        _binding = null
    }
}
