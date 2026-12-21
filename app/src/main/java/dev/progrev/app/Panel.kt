package dev.progrev.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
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
    fun show(toggle: () -> Unit, stop: () -> Unit, ask: (Action) -> Unit) {
        layout.removeAllViews()
        val buttons = line()
        counter = buttons.item("0")
        pause = buttons.item("Пауза", toggle)
        buttons.item("Стоп", stop)
        val more = buttons.item("•••") {
            val row = layout.getChildAt(1)
            row.visibility = if (row.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        more.contentDescription = "Действия"
        line().apply {
            visibility = View.GONE
            Action.entries.forEach { item(it.title) { ask(it) } }
        }
        if (layout.parent == null) windows.addView(layout, params)
    }
    fun refresh(session: Session) {
        val sec = (session.remaining + 999) / 1000
        counter.text = layout.context.getString(R.string.counter, session.viewed, sec / 60, sec % 60)
        pause.text = if (session.paused) "Далее" else "Пауза"
    }
    fun confirm(action: Action, yes: () -> Unit, no: () -> Unit) {
        layout.removeAllViews()
        line().apply {
            item(action.title + "?")
            item("Да", yes)
            item("Отмена", no)
        }
    }
    fun remove() {
        if (layout.parent != null) windows.removeView(layout)
    }
}
