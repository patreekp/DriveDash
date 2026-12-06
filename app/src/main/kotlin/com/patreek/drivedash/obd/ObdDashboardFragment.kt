package com.patreek.drivedash.obd

import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import android.os.Bundle
import android.util.Log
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
import com.patreek.drivedash.core.ui.renderPageDots
import com.patreek.drivedash.core.util.SystemClockFormatter
import com.patreek.drivedash.databinding.FragmentObdDashboardBinding
import com.patreek.drivedash.launcher.PagerIndicatorState
import com.patreek.drivedash.obd.bluetooth.ConnectionState
import com.patreek.drivedash.obd.bluetooth.ElmProtocolInitializer
import com.patreek.drivedash.obd.bluetooth.ObdDevicePreference
import com.patreek.drivedash.obd.alert.PreheatAlertMonitor
import com.patreek.drivedash.obd.dtc.DtcFragment
import com.patreek.drivedash.obd.layout.DashFramesView
import com.patreek.drivedash.obd.layout.FieldRect
import com.patreek.drivedash.obd.layout.ObdDashboardLayoutConfig
import com.patreek.drivedash.obd.polling.ObdValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "ObdDashboard"
private const val DATE_TIME_TICK_MS = 30_000L
private const val RECONNECT_INITIAL_DELAY_MS = 3_000L
private const val RECONNECT_MAX_DELAY_MS = 30_000L

// Banner avviso: occupa la riga data/ora, dal bordo sinistro di boxDate al destro di boxTime.
private const val ALERT_LEFT_FIELD_ID = "boxDate"
private const val ALERT_RIGHT_FIELD_ID = "boxTime"
private const val ALERT_STROKE_DP = 3f
private const val ALERT_TITLE_MAX_SP = 44
private const val ALERT_SUBTITLE_MAX_SP = 22

// Tetto massimo dell'autosize: senza questo, il default (fino a ~112sp) riempie quasi
// sempre il riquadro al massimo consentito, risultando enorme sugli schermi ad alta
// densità (es. telefoni). Il box resta comunque una % del canvas (quindi scala già con
// lo sfondo su qualunque risoluzione) — qui limitiamo solo quanto IN PIÙ l'autosize può
// crescere dentro quel box, restando però sempre dinamico/proporzionale, non fisso.
private const val FIELD_TEXT_MIN_SP = 10
private const val FIELD_TEXT_MAX_SP = 32

// Override per campo: boxFuelRail ha un box piccolo ma valori a volte lunghi (es. "350.5"),
// quindi col tetto generale di 32sp risultava visivamente più grande degli altri campi simili.
private val FIELD_TEXT_MAX_SP_OVERRIDES = mapOf(
    "boxFuelRail" to 20
)

// Campi "in evidenza", senza tetto in sp: dimensionati in px sull'altezza reale del box marcia
// (vedi applyEmphasisTextCaps). La marcia può riempire tutto il suo box (l'autosize la tiene
// comunque dentro); velocità e orario arrivano al massimo a questa frazione dell'altezza del
// box marcia, così la marcia resta sempre il testo più grande della dash — un solo carattere
// alto quasi quanto il box (~85% con l'interlinea del font) contro il 50% degli altri.
// 0.70 provato sul head unit (dic 2026): orario e velocità risultavano visivamente più
// grandi della marcia (l'orario è largo 5 caratteri).
private const val GEAR_FIELD_ID = "boxGear"
private val EMPHASIS_FIELD_IDS = setOf("boxSpeed", "boxTime")
private const val EMPHASIS_MAX_RATIO_OF_GEAR_BOX = 0.50f

/**
 * Quale valore (id in PidRegistry) mostra ciascun riquadro. Mappa dati e non codice apposta:
 * è esattamente ciò che il futuro editor in-app renderà configurabile (stessi riquadri fissi,
 * cambia solo il valore mostrato e la label). Data/ora non sono PID: gestite da tickDateTime.
 */
private val DEFAULT_FIELD_BINDINGS = mapOf(
    "boxFuelRail" to "fuel_rail_pressure",
    "boxIntake" to "intake_pressure",
    "boxGear" to "gear",
    "boxLoad" to "engine_load",
    "boxMaf" to "maf_rate",
    "boxSpeed" to "vehicle_speed",
    "boxRpm" to "engine_rpm",
    "boxTAmbient" to "ambient_air_temp",
    "boxTOil" to "oil_temp",
    "boxTWater" to "coolant_temp",
    "boxFuelPr" to "fuel_pressure",
    "boxFuelLevel" to "fuel_level"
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
    private var fieldRects: Map<String, FieldRect> = emptyMap()
    private var frames: DashFramesView? = null
    private var logo: ImageView? = null

    private var reconnectJob: Job? = null
    private val preheatAlert = PreheatAlertMonitor()
    private var alertBanner: View? = null
    /** Prova manuale del banner (pressione lunga sulla dash): resta finché non lo si tocca. */
    private var alertPreview = false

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
        // Prova dell'avviso LOW WATER TEMP: pressione lunga sulla dash lo mostra anche senza le
        // condizioni reali (motore freddo al minimo alto); un tap sul banner lo chiude.
        binding.dashCanvas.setOnLongClickListener {
            val banner = alertBanner ?: return@setOnLongClickListener false
            alertPreview = true
            banner.visibility = View.VISIBLE
            true
        }
        // I tetti dei campi in evidenza dipendono dall'altezza reale del canvas: ricalcolati
        // solo quando cambia (primo layout, rotazione), in post perché cambiare la config
        // autosize durante un passaggio di layout ne richiede un altro.
        binding.dashCanvas.addOnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val height = bottom - top
            if (height > 0 && height != oldBottom - oldTop) {
                v.post { applyEmphasisTextCaps(height) }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { observeConnectionState() }
                launch { observeSnapshot() }
                launch { tickDateTime() }
                launch { observeHomePageCount() }
            }
        }
    }

    /** Costruisce lo sfondo + i 14 campi testuali dal file JSON data-driven (geometria fissa,
     * identica per entrambi i temi — vedi obd_dashboard_layout.json). Il tema vero e proprio
     * (immagine/colori) è applicato subito dopo da [applyTheme]. */
    private fun buildDashboard() {
        val config = ObdDashboardLayoutConfig.load(requireContext())
        fieldRects = config.fields
        val dashCanvas = binding.dashCanvas

        (dashCanvas.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            lp.dimensionRatio = "${config.canvasWidth}:${config.canvasHeight}"
            dashCanvas.layoutParams = lp
        }

        // Sfondo a tinta unita (colore del root, vedi applyTheme): cornici, etichette e logo
        // sono disegnati dall'app a partire dal JSON, non più stampati in un'immagine.
        frames = DashFramesView(requireContext(), config).also {
            dashCanvas.addPercentChild(it, 0f, 0f, 100f, 100f)
        }
        logo = config.logo?.let { rect ->
            ImageView(requireContext()).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                dashCanvas.addPercentChild(this, rect.x, rect.y, rect.w, rect.h)
            }
        }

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

        alertBanner = buildAlertBanner(dashCanvas, config.fields)

        // Stato iniziale "nessun dato" per ogni campo (tranne data/ora, impostate subito da
        // tickDateTime): senza questo, finché non arriva il primo snapshot i campi restavano
        // vuoti invece di mostrare il placeholder — specialmente evidente in modalità reale se
        // la connessione alla centralina non va mai a buon fine.
        clearFieldsToUnavailable()

        applyTheme()
    }

    /** Banner rettangolare stile DDU da gara, nascosto finché [PreheatAlertMonitor] non lo
     * richiede. Aggiunto DOPO i campi: disegnato sopra data/ora che copre. Il tap ne prende
     * visione (consuma il click: non attiva l'anteprima tema del canvas sottostante). */
    private fun buildAlertBanner(
        dashCanvas: PercentPositionLayout,
        fields: Map<String, FieldRect>
    ): View? {
        val left = fields[ALERT_LEFT_FIELD_ID] ?: return null
        val right = fields[ALERT_RIGHT_FIELD_ID] ?: return null
        val context = requireContext()
        val foreground = ContextCompat.getColor(context, R.color.obdAlertForeground)
        val strokePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, ALERT_STROKE_DP, resources.displayMetrics
        ).toInt()
        val condensedBold = Typeface.create("sans-serif-condensed", Typeface.BOLD)

        fun line(textRes: Int, maxSp: Int, weight: Float) = TextView(context).apply {
            text = getString(textRes)
            setTextColor(foreground)
            typeface = condensedBold
            gravity = Gravity.CENTER
            maxLines = 1
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this, FIELD_TEXT_MIN_SP, maxSp, 1, TypedValue.COMPLEX_UNIT_SP
            )
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, weight)
        }

        val banner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(strokePx * 3, strokePx * 2, strokePx * 3, strokePx * 2)
            background = GradientDrawable().apply {
                setColor(ContextCompat.getColor(context, R.color.obdAlertBackground))
                setStroke(strokePx, foreground)
            }
            addView(line(R.string.obd_alert_preheat_title, ALERT_TITLE_MAX_SP, 0.62f))
            addView(line(R.string.obd_alert_preheat_subtitle, ALERT_SUBTITLE_MAX_SP, 0.38f))
            visibility = View.GONE
            isClickable = true
            setOnClickListener {
                preheatAlert.acknowledge()
                alertPreview = false
                visibility = View.GONE
            }
        }
        dashCanvas.addPercentChild(
            banner,
            xPct = left.x,
            yPct = left.y,
            wPct = right.x + right.w - left.x,
            hPct = left.h
        )
        return banner
    }

    private fun updateAlertBanner(snapshot: Map<String, ObdValue>) {
        fun numeric(id: String) = (snapshot[id] as? ObdValue.Numeric)?.value
        val visible = preheatAlert.update(
            coolantTempC = numeric(DEFAULT_FIELD_BINDINGS.getValue("boxTWater")),
            rpm = numeric(DEFAULT_FIELD_BINDINGS.getValue("boxRpm")),
            speedKmh = numeric(DEFAULT_FIELD_BINDINGS.getValue("boxSpeed"))
        )
        alertBanner?.visibility = if (visible || alertPreview) View.VISIBLE else View.GONE
    }

    private fun applyEmphasisTextCaps(canvasHeightPx: Int) {
        val gearRect = fieldRects[GEAR_FIELD_ID] ?: return
        val gearBoxPx = (gearRect.h / 100f * canvasHeightPx).toInt()
        val minPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, FIELD_TEXT_MIN_SP.toFloat(), resources.displayMetrics
        ).toInt()
        fun setCap(id: String, maxPx: Int) {
            val view = fieldViews[id] ?: return
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                view, minPx, maxPx.coerceAtLeast(minPx + 1), 1, TypedValue.COMPLEX_UNIT_PX
            )
        }
        setCap(GEAR_FIELD_ID, gearBoxPx)
        val emphasisMaxPx = (gearBoxPx * EMPHASIS_MAX_RATIO_OF_GEAR_BOX).toInt()
        EMPHASIS_FIELD_IDS.forEach { setCap(it, emphasisMaxPx) }
    }

    /** Pill a puntini: pagine della home + dash (selezionata) + HUD. */
    private suspend fun observeHomePageCount() {
        PagerIndicatorState.homePageCount.collect { homePages ->
            binding.pageIndicator.renderPageDots(
                homePages + PagerIndicatorState.PAGES_AFTER_HOME, selected = homePages
            )
        }
    }

    /** Applica sfondo, colore testo e fill del letterbox per [effectiveIsDark] — richiamata
     * all'avvio e a ogni tap di anteprima, senza ricostruire il layout dei campi. */
    private fun applyTheme() {
        val isDark = effectiveIsDark
        frames?.color = ContextCompat.getColor(
            requireContext(), if (isDark) R.color.obdFrameDark else R.color.obdFrameLight
        )
        applyLogo()

        val textColorRes = if (isDark) R.color.obdFieldTextDark else R.color.obdFieldTextLight
        val textColor = ContextCompat.getColor(requireContext(), textColorRes)
        fieldViews.values.forEach { it.setTextColor(textColor) }

        val fillRes = if (isDark) R.color.obdLetterboxFillDark else R.color.obdLetterboxFillLight
        binding.root.setBackgroundColor(ContextCompat.getColor(requireContext(), fillRes))
    }

    /** Logo scelto nelle Impostazioni, nella variante per lo sfondo corrente. */
    private fun applyLogo() {
        val view = logo ?: return
        val choice = ServiceLocator.dashLogoPreferenceRepository.get()
        val res = if (effectiveIsDark) choice.darkRes else choice.lightRes
        view.setImageDrawable(res?.let { ContextCompat.getDrawable(requireContext(), it) })
    }

    override fun onResume() {
        super.onResume()
        applyLogo() // la scelta può essere cambiata nelle Impostazioni nel frattempo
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
            // Rete di sicurezza: questa pagina parte al boot insieme al launcher (anche se la
            // pagina di avvio è la home, ViewPager2 la crea con offscreenPageLimit=1), quindi
            // un'eccezione OBD qui chiuderebbe DriveDash e farebbe comparire il selettore
            // launcher di Android. L'errore resta visibile nello stato di connessione.
            reconnectJob?.cancel()
            reconnectJob = lifecycleScope.launch(obdErrorHandler) { runConnectionLoop(deviceAddress) }
        }
    }

    /**
     * Connessione con riconnessione automatica finché la pagina è visibile: all'accensione
     * dell'auto il Bluetooth del head unit si accende DOPO l'avvio del launcher, e l'adattatore
     * ELM può non rispondere subito o cadere a metà sessione. A ogni fallimento il socket viene
     * chiuso (senza cancellare il messaggio di errore a schermo) e si ritenta con attesa
     * crescente; un errore imprevisto in un tentativo non interrompe il ciclo.
     */
    private suspend fun runConnectionLoop(deviceAddress: String) {
        val manager = ServiceLocator.elmBluetoothManager
        var retryDelayMs = RECONNECT_INITIAL_DELAY_MS
        while (true) {
            try {
                manager.connect(deviceAddress)
                if (manager.state.value is ConnectionState.Initializing &&
                    ElmProtocolInitializer(manager).initialize()
                ) {
                    retryDelayMs = RECONNECT_INITIAL_DELAY_MS
                    ServiceLocator.obdPollingManager.start(lifecycleScope, useMock = false)
                    manager.state.first { it !is ConnectionState.Connected }
                    ServiceLocator.obdPollingManager.stop()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Tentativo di connessione OBD fallito", e)
                manager.markError(e.message ?: "Errore OBD")
            }
            manager.closeSocket()
            delay(retryDelayMs)
            retryDelayMs = (retryDelayMs * 2).coerceAtMost(RECONNECT_MAX_DELAY_MS)
        }
    }

    private val obdErrorHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Errore OBD non gestito, ignorato per non chiudere il launcher", error)
        ServiceLocator.elmBluetoothManager.markError(error.message ?: "Errore OBD")
    }

    override fun onStop() {
        super.onStop()
        reconnectJob?.cancel()
        reconnectJob = null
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
                preheatAlert.reset()
                alertBanner?.visibility = if (alertPreview) View.VISIBLE else View.GONE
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
            DEFAULT_FIELD_BINDINGS.forEach { (fieldId, pidId) -> bindField(fieldId, snapshot[pidId]) }
            updateAlertBanner(snapshot)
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
        alertBanner = null
        frames = null
        logo = null
        _binding = null
    }
}
