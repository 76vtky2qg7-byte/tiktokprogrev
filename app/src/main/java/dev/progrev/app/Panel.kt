package dev.progrev.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

class Panel(service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private val layout = LinearLayout(service).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(4), dp(6), dp(4))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#F5162136"))
            cornerRadius = dp(18).toFloat()
        }
    }
    private val params = WindowManager.LayoutParams(
        -2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(70) }
    private fun dp(value: Int) = (value * density).toInt()

    private fun line() = LinearLayout(layout.context).also { layout.addView(it) }
    private fun LinearLayout.item(title: String, click: (() -> Unit)? = null) = TextView(context).apply {
        text = title
        textSize = 14f
        setTextColor(Color.parseColor(if (title == "Стоп") "#FFA9AB" else "#83F3DA"))
        minHeight = dp(48)
        minWidth = dp(48)
        gravity = Gravity.CENTER
        setPadding(dp(8), 0, dp(8), 0)
        if (click != null) setOnClickListener { click() }
    }.also { addView(it) }

    private lateinit var counter: TextView
    private lateinit var pause: TextView
    fun waiting(stop: () -> Unit) {
        layout.removeAllViews()
        line().apply {
            item("Жду ленту…")
            item("Стоп", stop)
        }
        if (layout.parent == null) windows.addView(layout, params)
    }

    fun show(toggle: () -> Unit, stop: () -> Unit) {
        layout.removeAllViews()
        val buttons = line()
        counter = buttons.item("0")
        pause = buttons.item("Пауза", toggle)
        buttons.item("Стоп", stop)
        if (layout.parent == null) windows.addView(layout, params)
    }
    fun refresh(session: Session, restMs: Long = 0L, status: String? = null) {
        if (!::counter.isInitialized) return
        val sec = (session.remaining + 999) / 1000
        counter.text = status ?: if (restMs > 0L) "Перерыв ${(restMs + 999) / 1000} с" else
            layout.context.getString(R.string.counter, session.viewed, sec / 3600, (sec / 60) % 60, sec % 60)
        pause.text = if (session.paused) "Продолжить" else "Пауза"
    }
    fun remove() {
        if (layout.parent != null) windows.removeView(layout)
    }
}
