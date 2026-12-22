package dev.progrev.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*

class MainActivity : Activity() {
    private val store by lazy { Store(this) }
    private val dark by lazy {
        store.prefs.getBoolean("dark", resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
    }
    private val ink get() = color(if (dark) "#F5F7FF" else "#172439")
    private val muted get() = color(if (dark) "#A8B6C9" else "#59677B")
    private val card get() = color(if (dark) "#1C2636" else "#FFFFFF")
    private val accent get() = color(if (dark) "#5BE9C1" else "#007763")
    private lateinit var access: TextView
    private lateinit var launch: TextView
    private lateinit var count: TextView
    private lateinit var status: TextView
    private lateinit var recent: TextView

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun color(hex: String) = Color.parseColor(hex)
    private fun rounded(c: Int, radius: Int = 20) = GradientDrawable().apply {
        setColor(c)
        cornerRadius = dp(radius).toFloat()
    }
    private fun LinearLayout.put(view: View, gap: Int = 0, weight: Float = 0f) {
        val width = if (weight > 0) 0 else if (orientation == LinearLayout.VERTICAL) MATCH_PARENT else WRAP_CONTENT
        addView(view, LinearLayout.LayoutParams(width, WRAP_CONTENT, weight).apply { topMargin = dp(gap) })
    }
    private fun box(vertical: Boolean = false) = LinearLayout(this).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun label(s: String, size: Int, c: Int = ink, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size.toFloat()
        setTextColor(c)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun TextView.action(click: () -> Unit) {
        minHeight = dp(48)
        gravity = Gravity.CENTER
        isFocusable = true
        setOnClickListener { click() }
        foreground = getDrawable(android.R.drawable.list_selector_background)
    }

    override fun onCreate(state: Bundle?) {
        setTheme(if (dark) R.style.DarkTheme else R.style.AppTheme)
        super.onCreate(state)
        val scroll = ScrollView(this)
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            scroll.setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        val page = box(true).apply { setPadding(dp(18), dp(10), dp(18), dp(22)) }
        scroll.addView(page)
        setContentView(scroll)
        page.put(box().apply {
            addView(ImageView(context).apply { setImageResource(R.drawable.logo) }, dp(34), dp(34))
            put(label("  TikTokProgrev", 21, ink, true), weight = 1f)
            put(label(if (dark) "Светлая" else "Тёмная", 14, accent, true).apply {
                contentDescription = "$text тема"
                action {
                    store.prefs.edit().putBoolean("dark", !dark).apply()
                    recreate()
                }
            })
        })
        page.put(box(true).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(color("#15233B"), color("#203955"), color("#14524F"))).apply {
                cornerRadius = dp(23).toFloat()
            }
            setPadding(dp(20), dp(16), dp(20), dp(17))
            status = label("", 13, color("#79F6D2"), true)
            put(status)
            put(box().apply {
                count = label("", 38, Color.WHITE, true)
                put(count)
                put(label("   просмотрено", 15, color("#DAE6F7")))
            }, 1)
            launch = label("", 17, color("#10293A"), true).apply {
                background = rounded(color("#61EAC5"), 14)
                action { startSession() }
            }
            put(launch, 10)
        }, 10)
        access = label("", 14, accent, true).apply {
            background = rounded(card, 15)
            action { explain() }
        }
        page.put(access, 12)
        page.put(label("Параметры сеанса", 19, ink, true), 19)
        page.put(box(true).apply {
            setPadding(dp(16), dp(12), dp(16), dp(8))
            background = rounded(card)
            lateinit var high: SeekBar
            val low = slider("Просмотр от", "low", store.low, 60, "с") {
                if (it > high.progress) high.progress = it
            }
            high = slider("Просмотр до", "high", store.high, 60, "с") {
                if (it < low.progress) low.progress = it
            }
            slider("Длительность (до 12 ч)", "minutes", store.minutes, ScreenCatalog.maxMinutes, "мин") {}
            put(Switch(context).apply {
                text = "Случайное сохранение в избранное"
                setTextColor(ink)
                textSize = 16f
                minHeight = dp(48)
                isChecked = store.randomFavorites
                setOnCheckedChangeListener { _, checked ->
                    store.prefs.edit().putBoolean("randomFavorites", checked).apply()
                }
            }, 6)
            put(label(getString(R.string.auto_cycle), 14, muted).apply {
                setLineSpacing(dp(3).toFloat(), 1f)
            }, 6)
        }, 10)
        page.put(box().apply {
            put(label("Журнал", 19, ink, true), weight = 1f)
            put(label("Все записи  ›", 15, accent, true).apply {
                action {
                    AlertDialog.Builder(this@MainActivity).setTitle("Журнал действий")
                        .setMessage(store.history.ifBlank { "Записей пока нет" })
                        .setPositiveButton("Закрыть", null).show()
                }
            })
        }, 8)
        recent = label("", 14, muted).apply { setLineSpacing(dp(4).toFloat(), 1f) }
        page.put(recent)
    }

    private fun LinearLayout.slider(title: String, key: String, value: Int, limit: Int, unit: String,
                                    change: (Int) -> Unit): SeekBar {
        val number = label("$value $unit", 16, accent, true)
        put(box().apply {
            put(label(title, 16), weight = 1f)
            put(number)
        }, 2)
        return SeekBar(context).apply {
            min = 1
            max = limit
            progress = value
            minimumHeight = dp(44)
            contentDescription = title
            thumbTintList = ColorStateList.valueOf(accent)
            progressTintList = thumbTintList
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, v: Int, user: Boolean) {
                    number.text = getString(R.string.setting_value, v, unit)
                    store.prefs.edit().putInt(key, v).apply()
                    change(v)
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        }.also { put(it) }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        access.postDelayed({ refresh() }, 600)
    }

    private fun refresh() {
        val ready = FeedService.instance != null
        access.text = if (ready) "●   Служба подключена     ›" else "○   Включить спецвозможности     ›"
        status.text = if (store.history.isBlank()) "СЕАНС ЕЩЁ НЕ ЗАПУСКАЛСЯ" else "ПОСЛЕДНИЙ СЕАНС"
        count.text = getString(R.string.count, store.number("viewed", 0))
        launch.text = if (ready) "▶   Запустить автоцикл" else "Настроить доступ"
        recent.text = store.history.lineSequence().take(3).joinToString("\n").ifBlank {
            "Здесь появятся действия и причины остановки."
        }
    }

    private fun explain() {
        AlertDialog.Builder(this).setTitle("Специальные возможности")
            .setMessage(getString(R.string.access_description) +
                "\n\nОткройте «TikTokProgrev» в списке установленных служб. После включения вернитесь сюда.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("К настройкам") { _, _ ->
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    .onFailure { Toast.makeText(this, "Откройте спецвозможности вручную", Toast.LENGTH_LONG).show() }
            }.show()
    }

    private fun startSession() {
        val service = FeedService.instance ?: return explain()
        val intent = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
            .firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
        if (intent == null) {
            store.log("Ошибка • TikTok не установлен")
            refresh()
            Toast.makeText(this, "TikTok не найден", Toast.LENGTH_LONG).show()
            return
        }
        service.begin(intent.component!!.packageName)
        runCatching { startActivity(intent) }.onFailure { service.stop("Ошибка запуска TikTok") }
    }
}
