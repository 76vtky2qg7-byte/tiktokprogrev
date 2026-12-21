package dev.progrev.simulator

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class FeedActivity : Activity() {
    private var index = 1
    private var startY = 0f
    private var frozen = false
    private lateinit var title: TextView
    private lateinit var like: Button

    private fun drawPage() {
        title.text = if (index % 3 == 2) "LIVE" else "Ролик №$index"
        title.setBackgroundColor(Color.parseColor(when (index % 3) {
            1 -> "#204066"
            2 -> "#702245"
            else -> "#125748"
        }))
        like.text = if (index == 4) "Убрать лайк" else "Лайк"
        Log.i("TestFeed", "page=$index")
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(12, 85, 12, 90)
        }
        page.addView(TextView(this).apply { text = "Рекомендации"; textSize = 18f })
        title = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 34f
            setTextColor(Color.WHITE)
        }
        page.addView(title, LinearLayout.LayoutParams(-1, 0, 1f))
        fun row() = LinearLayout(this).also { page.addView(it) }
        fun LinearLayout.button(name: String, run: () -> Unit): Button {
            val btn = Button(context).apply {
                text = name
                isAllCaps = false
                setOnClickListener { run() }
            }
            addView(btn, LinearLayout.LayoutParams(0, -2, 1f))
            return btn
        }
        row().apply {
            like = button("Лайк") {
                like.text = "Убрать лайк"
                Log.i("TestFeed", "liked=$index")
            }
            button("Поделиться") {
                Log.i("TestFeed", "share=$index")
                AlertDialog.Builder(this@FeedActivity).setTitle("Поделиться")
                    .setItems(arrayOf("Скопировать ссылку")) { _, _ ->
                        getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Демо", "https://example.org/$index"))
                        Log.i("TestFeed", "copied=$index")
                    }.show()
            }
        }
        row().apply {
            button("Сбой") { title.text = "Ошибка сети" }
            button("Окно") { AlertDialog.Builder(this@FeedActivity).setMessage("Неизвестное окно").show() }
            button("Зависнуть") { frozen = true }
        }
        setContentView(page)
        drawPage()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) startY = event.y
        if (event.action == MotionEvent.ACTION_UP && startY - event.y > resources.displayMetrics.heightPixels / 4) {
            Log.i("TestFeed", "swipe=$index")
            if (!frozen) {
                index++
                drawPage()
            }
        }
        return super.dispatchTouchEvent(event)
    }
}
