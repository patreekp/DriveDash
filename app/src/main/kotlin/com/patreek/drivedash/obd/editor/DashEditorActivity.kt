package com.patreek.drivedash.obd.editor

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.prefs.DashLogo
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.databinding.ActivityDashEditorBinding
import com.patreek.drivedash.obd.gear.GearEstimator
import com.patreek.drivedash.obd.layout.DashCanvas
import com.patreek.drivedash.obd.layout.DashValueCatalog
import com.patreek.drivedash.obd.layout.FieldRect
import com.patreek.drivedash.obd.mock.MockObdDataGenerator
import com.patreek.drivedash.obd.polling.ObdValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Editor della dash OBD (aperto dall'ingranaggio in alto a destra della dash). La dash è
 * mostrata com'è, con valori simulati in movimento: si tocca un riquadro per scegliere quale
 * dato mostra, oppure il logo per scegliere la marca. Ogni scelta si salva subito; la dash la
 * applica al ritorno (onResume). Data e ora restano fisse e non sono selezionabili.
 */
class DashEditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDashEditorBinding
    private lateinit var dash: DashCanvas
    private val bindingRepository = ServiceLocator.dashFieldBindingRepository
    private val logoRepository = ServiceLocator.dashLogoPreferenceRepository

    /** Elemento selezionato: un boxId, oppure [LOGO]. */
    private var selected = DEFAULT_SELECTION
    private val highlights = mutableMapOf<String, View>()

    private val isDark: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityDashEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.backButton.setOnClickListener { finish() }

        dash = DashCanvas(this, binding.dashCanvas)
        (binding.dashCanvas.layoutParams as ConstraintLayout.LayoutParams).let { lp ->
            lp.dimensionRatio = "${dash.layout.canvasWidth}:${dash.layout.canvasHeight}"
            binding.dashCanvas.layoutParams = lp
        }
        binding.dashCanvas.setBackgroundColor(dash.letterboxColor(isDark))
        addTouchTargets()

        selected = savedInstanceState?.getString(STATE_SELECTED)
            ?.takeIf { it == LOGO || it in DashValueCatalog.DEFAULT_BINDINGS } ?: DEFAULT_SELECTION
        refreshDash()
        render()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { runDemoValues() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SELECTED, selected)
    }

    /** Valori simulati, così si vede come starà il dato scelto nel suo riquadro. */
    private suspend fun runDemoValues() {
        val generator = MockObdDataGenerator()
        val gear = GearEstimator() // senza salvataggio: non tocca la taratura vera
        while (true) {
            val values = generator.nextSnapshot().toMutableMap()
            val speed = (values["vehicle_speed"] as? ObdValue.Numeric)?.value
            val rpm = (values["engine_rpm"] as? ObdValue.Numeric)?.value
            values["gear"] = gear.update(speed, rpm, SystemClock.elapsedRealtime())
            dash.showSnapshot(values, getString(R.string.obd_value_unavailable))
            dash.showDateTime()
            delay(DEMO_TICK_MS)
        }
    }

    // ------------------------------------------------------------------ dash

    /** Per ogni riquadro dati e per il logo: un bordo di selezione (nascosto) e un'area di tocco. */
    private fun addTouchTargets() {
        val canvas = binding.dashCanvas
        val targets = DashValueCatalog.DEFAULT_BINDINGS.keys.mapNotNull { id ->
            (dash.layout.frames[id]?.rect ?: dash.layout.fields[id])?.let { id to it }
        } + listOfNotNull(dash.layout.logo?.let { LOGO to it })

        targets.forEach { (id, rect) -> addHighlight(id, rect) }
        targets.forEach { (id, rect) ->
            val touch = View(this).apply {
                isClickable = true
                contentDescription = id
                setOnClickListener {
                    selected = id
                    render()
                }
            }
            canvas.addPercentChild(touch, rect.x, rect.y, rect.w, rect.h)
        }
    }

    private fun addHighlight(id: String, rect: FieldRect) {
        // Un poco più grande della cornice, così non la copre.
        val padX = 0.6f
        val padY = 1.0f
        val view = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.argb(40, 200, 230, 138))
                setStroke(dp(3), SELECTED_TEXT)
                cornerRadius = dp(6).toFloat()
            }
            visibility = View.GONE
        }
        binding.dashCanvas.addPercentChild(view, rect.x - padX, rect.y - padY, rect.w + padX * 2, rect.h + padY * 2)
        highlights[id] = view
    }

    private fun refreshDash() {
        dash.bindings = bindingRepository.getAll()
        dash.applyTheme(isDark, logoRepository.get())
    }

    // ------------------------------------------------------------------ pannello

    private fun render() {
        highlights.forEach { (id, view) -> view.visibility = if (id == selected) View.VISIBLE else View.GONE }
        binding.options.removeAllViews()
        if (selected == LOGO) renderLogoOptions() else renderValueOptions(selected)
    }

    private fun renderValueOptions(boxId: String) {
        val current = bindingRepository.getAll()[boxId]
        binding.title.text = getString(R.string.dash_editor_box_title, DashValueCatalog.find(current)?.name?.uppercase().orEmpty())
        DashValueCatalog.values.forEach { value ->
            addOption(value.name.uppercase(), selected = value.pidId == current, enabled = true) {
                bindingRepository.set(boxId, value.pidId)
                refreshDash()
                render()
            }
        }
    }

    private fun renderLogoOptions() {
        val current = logoRepository.get()
        binding.title.text = getString(R.string.dash_editor_logo_title)
        DashLogo.values().forEach { logo ->
            addOption(logoLabel(logo), selected = logo == current, enabled = true) {
                logoRepository.set(logo)
                refreshDash()
                render()
            }
        }
        DashLogo.UPCOMING_BRANDS.forEach { addOption(it.uppercase(), selected = false, enabled = false) {} }
    }

    private fun addOption(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
        val view = TextView(this).apply {
            this.text = text
            gravity = Gravity.CENTER_VERTICAL
            textSize = 17f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
            setTextColor(if (selected) SELECTED_TEXT else Color.WHITE)
            alpha = if (enabled) 1f else 0.3f
            isEnabled = enabled
            setPadding(dp(14), 0, dp(14), 0)
            if (selected) setBackgroundResource(R.drawable.bg_dial_editor_item_selected)
            if (enabled) setOnClickListener { onClick() }
        }
        binding.options.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { bottomMargin = dp(4) })
    }

    private fun logoLabel(logo: DashLogo) = when (logo) {
        DashLogo.NONE -> "NONE"
        DashLogo.AUDI -> "AUDI"
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val LOGO = "logo"
        const val DEFAULT_SELECTION = "boxGear"
        const val STATE_SELECTED = "dash_editor_selected"
        const val DEMO_TICK_MS = 400L
        val SELECTED_TEXT = Color.parseColor("#C8E68A")
    }
}
