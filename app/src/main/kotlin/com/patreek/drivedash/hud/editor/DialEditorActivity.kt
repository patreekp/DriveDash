package com.patreek.drivedash.hud.editor

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.prefs.DashLogo
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.databinding.ActivityDialEditorBinding
import com.patreek.drivedash.hud.dial.DialColor
import com.patreek.drivedash.hud.dial.DialStyle
import com.patreek.drivedash.hud.dial.DialTheme

/**
 * Editor degli strumenti (aperto dall'ingranaggio dell'HUD): a sinistra le schede, al centro
 * l'anteprima dal vivo con le lancette in movimento, in basso il titolo della scelta e la riga
 * delle opzioni. Ogni scelta si salva subito.
 *
 * Schede: tema del quadrante, colore di sfondo, colore del quadrante (tacche e numeri), colore
 * della lancetta, logo della dash OBD (Nessuno/Audi; le altre marche visibili ma disabilitate).
 */
class DialEditorActivity : AppCompatActivity() {

    private enum class Tab(val label: String) { THEME("THEME"), BACKGROUND("BACKGROUND"), DIAL("DIAL"), NEEDLE("NEEDLE"), LOGO("DASH LOGO") }

    private lateinit var binding: ActivityDialEditorBinding
    private val dialRepository = ServiceLocator.hudDialPreferenceRepository
    private val logoRepository = ServiceLocator.dashLogoPreferenceRepository
    private var style = DialStyle()
    private var tab = Tab.THEME
    private var demo: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityDialEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        style = dialRepository.get()
        binding.preview.style = style
        binding.backButton.setOnClickListener { finish() }
        // Lo strumento è ancorato in basso a destra della sua View: la si stringe alle proporzioni
        // dell'HUD e la si centra nel pannello.
        binding.previewPanel.post {
            val h = binding.preview.height
            binding.preview.layoutParams = FrameLayout.LayoutParams((h * PREVIEW_ASPECT).toInt(), h, Gravity.CENTER)
        }
        savedInstanceState?.getString(STATE_TAB)?.let { saved -> Tab.values().firstOrNull { it.name == saved }?.let { tab = it } }
        render()
    }

    override fun onResume() {
        super.onResume()
        startDemo()
    }

    override fun onPause() {
        super.onPause()
        demo?.cancel()
        demo = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_TAB, tab.name)
    }

    /** Lancette che salgono e scendono, per vedere il tema "vivo". */
    private fun startDemo() {
        demo?.cancel()
        demo = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DEMO_PERIOD_MS
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                binding.preview.setValues(
                    speedKmh = 40f + 80f * t, rpm = 900f + 4600f * t, gear = "3",
                    boostBar = -0.6f + 2.2f * t, loadPercent = 25f + 55f * t
                )
            }
            start()
        }
    }

    // ------------------------------------------------------------------ rendering

    private fun render() {
        renderTabs()
        renderOptions()
        renderTitle()
        val logoTab = tab == Tab.LOGO
        binding.preview.visibility = if (logoTab) View.INVISIBLE else View.VISIBLE
        binding.logoPreview.visibility = if (logoTab) View.VISIBLE else View.GONE
        if (logoTab) {
            val res = logoRepository.get().darkRes
            if (res != null) binding.logoPreview.setImageResource(res) else binding.logoPreview.setImageDrawable(null)
        }
    }

    private fun renderTabs() {
        binding.tabs.removeAllViews()
        for (t in Tab.values()) {
            binding.tabs.addView(label(t.label, selected = t == tab, enabled = true, size = 15f) {
                tab = t
                render()
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply { bottomMargin = dp(6) })
        }
    }

    private fun renderTitle() {
        binding.title.text = when (tab) {
            Tab.THEME -> style.theme.label
            Tab.BACKGROUND -> "BACKGROUND\n${style.background.label}"
            Tab.DIAL -> "DIAL\n${style.dial.label}"
            Tab.NEEDLE -> "NEEDLE\n${style.needle.label}"
            Tab.LOGO -> "DASH LOGO\n${logoLabel(logoRepository.get())}"
        }
    }

    private fun renderOptions() {
        val row = binding.options
        row.removeAllViews()
        when (tab) {
            Tab.THEME -> DialTheme.values().forEach { theme ->
                row.addView(label(theme.label, selected = theme == style.theme, enabled = true, size = 17f) {
                    update(style.copy(theme = theme))
                }, chipParams())
            }
            Tab.BACKGROUND -> colorRow(style.background) { update(style.copy(background = it)) }
            Tab.DIAL -> colorRow(style.dial) { update(style.copy(dial = it)) }
            Tab.NEEDLE -> colorRow(style.needle) { update(style.copy(needle = it)) }
            Tab.LOGO -> {
                val current = logoRepository.get()
                DashLogo.values().forEach { logo ->
                    row.addView(label(logoLabel(logo), selected = logo == current, enabled = true, size = 17f) {
                        logoRepository.set(logo)
                        render()
                    }, chipParams())
                }
                DashLogo.UPCOMING_BRANDS.forEach { brand ->
                    row.addView(label(brand.uppercase(), selected = false, enabled = false, size = 17f) {}, chipParams())
                }
            }
        }
    }

    private fun colorRow(selected: DialColor, onPick: (DialColor) -> Unit) {
        DialColor.values().forEach { color ->
            val swatch = SwatchView(this, color.argb, color == selected)
            swatch.contentDescription = color.label
            swatch.setOnClickListener { onPick(color) }
            binding.options.addView(swatch, LinearLayout.LayoutParams(dp(52), dp(52)).apply { marginEnd = dp(6) })
        }
    }

    private fun update(newStyle: DialStyle) {
        style = newStyle
        dialRepository.set(newStyle)
        binding.preview.style = newStyle
        val scrollX = binding.optionsScroll.scrollX
        renderOptions()
        renderTitle()
        binding.optionsScroll.post { binding.optionsScroll.scrollTo(scrollX, 0) }
    }

    private fun logoLabel(logo: DashLogo) = when (logo) {
        DashLogo.NONE -> "NONE"
        DashLogo.AUDI -> "AUDI"
    }

    // ------------------------------------------------------------------ widget

    private fun label(text: String, selected: Boolean, enabled: Boolean, size: Float, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            gravity = Gravity.CENTER
            textSize = size
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
            setTextColor(if (selected) SELECTED_TEXT else Color.WHITE)
            alpha = if (enabled) 1f else 0.3f
            isEnabled = enabled
            setPadding(dp(14), 0, dp(14), 0)
            if (selected) setBackgroundResource(R.drawable.bg_dial_editor_item_selected)
            if (enabled) setOnClickListener { onClick() }
        }

    private fun chipParams() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(52)).apply { marginEnd = dp(6) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Pallino colore; quello scelto è più grande e con anello bianco. */
    private class SwatchView(context: Context, private val color: Int, private val selected: Boolean) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            val c = width / 2f
            val r = width / 2f * (if (selected) 0.62f else 0.4f)
            if (selected) {
                paint.style = Paint.Style.FILL
                paint.color = Color.WHITE
                canvas.drawCircle(c, height / 2f, r * 1.3f, paint)
            }
            paint.style = Paint.Style.FILL
            paint.color = color
            canvas.drawCircle(c, height / 2f, r, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.12f
            paint.color = Color.argb(140, 0, 0, 0)
            canvas.drawCircle(c, height / 2f, r, paint)
        }
    }

    private companion object {
        const val STATE_TAB = "dial_editor_tab"
        const val DEMO_PERIOD_MS = 2600L
        const val PREVIEW_ASPECT = 1.35f
        val SELECTED_TEXT = Color.parseColor("#C8E68A")
    }
}
