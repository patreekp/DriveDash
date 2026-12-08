package com.patreek.drivedash.obd.layout

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import com.patreek.drivedash.R
import com.patreek.drivedash.core.prefs.DashLogo
import com.patreek.drivedash.core.ui.PercentPositionLayout
import com.patreek.drivedash.core.util.SystemClockFormatter
import com.patreek.drivedash.obd.polling.ObdValue

// Tetto massimo dell'autosize: senza questo, il default (fino a ~112sp) riempie quasi
// interamente il box con valori corti (es. "3" della marcia), risultando sproporzionato ad alta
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

const val DASH_DATE_FIELD_ID = "boxDate"
const val DASH_TIME_FIELD_ID = "boxTime"

/**
 * La dash OBD disegnata dentro un [PercentPositionLayout]: cornici con etichette, logo e testi
 * dei valori, a partire da obd_dashboard_layout.json. La usano sia la pagina della dash sia
 * l'anteprima dell'editor, così le due sono identiche.
 *
 * Quale dato mostra ogni riquadro è in [bindings] (boxId -> pidId), di solito letto da
 * DashFieldBindingRepository: cambiandolo cambiano anche le etichette delle cornici.
 */
class DashCanvas(private val context: Context, private val canvas: PercentPositionLayout) {

    val layout: DashboardLayout = ObdDashboardLayoutConfig.load(context)
    private val frames = DashFramesView(context, layout)
    private val logoView: ImageView?
    val fieldViews: Map<String, TextView>

    var bindings: Map<String, String> = DashValueCatalog.DEFAULT_BINDINGS
        set(value) {
            field = value
            frames.labelOverrides = value.mapValues { (_, pid) -> DashValueCatalog.find(pid)?.label.orEmpty() }
            value.forEach { (box, pid) -> if (pid == DashValueCatalog.NONE) fieldViews[box]?.text = "" }
        }

    private var isDark = true
    private var logo: DashLogo = DashLogo.NONE

    init {
        canvas.addPercentChild(frames, 0f, 0f, 100f, 100f)
        logoView = layout.logo?.let { rect ->
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                canvas.addPercentChild(this, rect.x, rect.y, rect.w, rect.h)
            }
        }
        fieldViews = layout.fields.mapValues { (id, rect) ->
            TextView(context).apply {
                gravity = Gravity.CENTER
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                maxLines = 1
                val maxSp = FIELD_TEXT_MAX_SP_OVERRIDES[id] ?: FIELD_TEXT_MAX_SP
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    this, FIELD_TEXT_MIN_SP, maxSp, 1, TypedValue.COMPLEX_UNIT_SP
                )
                canvas.addPercentChild(this, rect.x, rect.y, rect.w, rect.h)
            }
        }
        // I tetti dei campi in evidenza dipendono dall'altezza reale del canvas: ricalcolati
        // solo quando cambia (primo layout, rotazione), in post perché cambiare la config
        // autosize durante un passaggio di layout ne richiede un altro.
        canvas.addOnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val height = bottom - top
            if (height > 0 && height != oldBottom - oldTop) v.post { applyEmphasisTextCaps(height) }
        }
        bindings = DashValueCatalog.DEFAULT_BINDINGS
    }

    /** Colori di cornici e testi per lo sfondo chiaro o scuro, e variante del logo. */
    fun applyTheme(dark: Boolean, logo: DashLogo) {
        isDark = dark
        this.logo = logo
        frames.color = ContextCompat.getColor(context, if (dark) R.color.obdFrameDark else R.color.obdFrameLight)
        val textColor = ContextCompat.getColor(context, if (dark) R.color.obdFieldTextDark else R.color.obdFieldTextLight)
        fieldViews.values.forEach { it.setTextColor(textColor) }
        val res = if (dark) logo.darkRes else logo.lightRes
        logoView?.setImageDrawable(res?.let { ContextCompat.getDrawable(context, it) })
    }

    fun letterboxColor(dark: Boolean): Int = ContextCompat.getColor(
        context, if (dark) R.color.obdLetterboxFillDark else R.color.obdLetterboxFillLight
    )

    /** Mostra i valori dello snapshot nei riquadri, secondo [bindings]. */
    fun showSnapshot(snapshot: Map<String, ObdValue>, unavailable: String) {
        bindings.forEach { (box, pid) ->
            if (pid == DashValueCatalog.NONE) return@forEach
            fieldViews[box]?.text = when (val value = snapshot[pid]) {
                is ObdValue.Numeric -> value.value.toInt().toString()
                is ObdValue.Text -> value.value
                null -> unavailable
            }
        }
    }

    /** Tutti i riquadri dei dati a "non disponibile" (data e ora escluse). */
    fun showUnavailable(unavailable: String) {
        bindings.forEach { (box, pid) -> fieldViews[box]?.text = if (pid == DashValueCatalog.NONE) "" else unavailable }
    }

    fun showDateTime() {
        fieldViews[DASH_DATE_FIELD_ID]?.text = SystemClockFormatter.formatDate()
        fieldViews[DASH_TIME_FIELD_ID]?.text = SystemClockFormatter.formatTime()
    }

    private fun applyEmphasisTextCaps(canvasHeightPx: Int) {
        val gearRect = layout.fields[GEAR_FIELD_ID] ?: return
        val gearBoxPx = (gearRect.h / 100f * canvasHeightPx).toInt()
        val minPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, FIELD_TEXT_MIN_SP.toFloat(), context.resources.displayMetrics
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

    companion object {
        const val FIELD_TEXT_MIN_SP_VALUE = FIELD_TEXT_MIN_SP
    }
}
