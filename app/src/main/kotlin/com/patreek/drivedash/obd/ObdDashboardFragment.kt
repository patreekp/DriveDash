package com.patreek.drivedash.obd

import android.content.Intent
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
import com.patreek.drivedash.databinding.FragmentObdDashboardBinding
import com.patreek.drivedash.launcher.PagerIndicatorState
import com.patreek.drivedash.obd.bluetooth.ConnectionState
import com.patreek.drivedash.obd.bluetooth.ElmProtocolInitializer
import com.patreek.drivedash.obd.bluetooth.ObdDevicePreference
import com.patreek.drivedash.obd.alert.PreheatAlertMonitor
import com.patreek.drivedash.obd.dtc.DtcFragment
import com.patreek.drivedash.obd.editor.DashEditorActivity
import com.patreek.drivedash.obd.layout.DashCanvas
import com.patreek.drivedash.obd.layout.FieldRect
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

private val FIELD_TEXT_MIN_SP = DashCanvas.FIELD_TEXT_MIN_SP_VALUE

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
    private var dash: DashCanvas? = null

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
        binding.openEditor.setOnClickListener {
            startActivity(Intent(requireContext(), DashEditorActivity::class.java))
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

    /** Costruisce cornici, logo e campi dal JSON (vedi [DashCanvas]); il tema è applicato
     * subito dopo da [applyTheme], i valori assegnati ai riquadri da [applyEditorChoices]. */
    private fun buildDashboard() {
        val dashCanvas = binding.dashCanvas
        val canvas = DashCanvas(requireContext(), dashCanvas)
        dash = canvas
        (dashCanvas.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            lp.dimensionRatio = "${canvas.layout.canvasWidth}:${canvas.layout.canvasHeight}"
            dashCanvas.layoutParams = lp
        }
        alertBanner = buildAlertBanner(dashCanvas, canvas.layout.fields)
        applyEditorChoices()
    }

    /** Valori dei riquadri e logo scelti nell'editor della dash. */
    private fun applyEditorChoices() {
        val canvas = dash ?: return
        canvas.bindings = ServiceLocator.dashFieldBindingRepository.getAll()
        // Stato iniziale "nessun dato" finché non arriva il primo snapshot (o se la connessione
        // non va mai a buon fine); data e ora sono impostate da tickDateTime.
        canvas.showUnavailable(getString(R.string.obd_value_unavailable))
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
            coolantTempC = numeric("coolant_temp"),
            rpm = numeric("engine_rpm"),
            speedKmh = numeric("vehicle_speed")
        )
        alertBanner?.visibility = if (visible || alertPreview) View.VISIBLE else View.GONE
    }

    /** Pill a puntini: pagine della home + dash (selezionata) + HUD. */
    private suspend fun observeHomePageCount() {
        PagerIndicatorState.homePageCount.collect { homePages ->
            binding.pageIndicator.renderPageDots(
                homePages + PagerIndicatorState.PAGES_AFTER_HOME, selected = homePages
            )
        }
    }

    /** Applica colori, logo e fill del letterbox per [effectiveIsDark] — richiamata
     * all'avvio e a ogni tap di anteprima, senza ricostruire il layout dei campi. */
    private fun applyTheme() {
        val canvas = dash ?: return
        val isDark = effectiveIsDark
        canvas.applyTheme(isDark, ServiceLocator.dashLogoPreferenceRepository.get())
        binding.root.setBackgroundColor(canvas.letterboxColor(isDark))
    }

    override fun onResume() {
        super.onResume()
        // Valori e logo possono essere cambiati nell'editor della dash nel frattempo.
        applyEditorChoices()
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
        dash?.showUnavailable(getString(R.string.obd_value_unavailable))
    }

    private suspend fun observeSnapshot() {
        ServiceLocator.obdPollingManager.snapshot.collect { snapshot ->
            dash?.showSnapshot(snapshot, getString(R.string.obd_value_unavailable))
            updateAlertBanner(snapshot)
        }
    }

    private suspend fun tickDateTime() {
        while (true) {
            dash?.showDateTime()
            delay(DATE_TIME_TICK_MS)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        alertBanner = null
        dash = null
        _binding = null
    }
}
