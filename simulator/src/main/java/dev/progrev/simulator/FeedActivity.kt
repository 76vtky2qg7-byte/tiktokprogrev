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
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class FeedActivity : Activity() {
    private var index = 1
    private var startY = 0f
    private var startX = 0f
    private val missedSkips = mutableSetOf<Int>()
    private var frozen = false
    private val variant by lazy { getPreferences(MODE_PRIVATE).getString("variant", "basic") }
    private val rich get() = variant == "rich" || variant == "slow"
    private val likedLabel get() = when {
        !rich -> "Убрать лайк"
        index % 2 == 0 -> "Video liked"
        else -> "Вам понравилось это видео"
    }
    private lateinit var title: TextView
    private lateinit var like: Button
    private lateinit var favorite: Button
    private lateinit var likeGroup: LinearLayout
    private lateinit var actions: LinearLayout
    private lateinit var photoMarker: TextView
    private lateinit var survey: LinearLayout
    private lateinit var liveGroup: LinearLayout
    private lateinit var catalogButtons: LinearLayout
    private val catalogResolved = mutableSetOf<Int>()
    private val catalogCard get() = variant == "catalog" && (index in 1..6 || (index in 7..8 && index !in catalogResolved) || index == 12)
    private val groupLivePage get() = variant == "photos" && index % 6 == 4
    private val surveyPage get() = variant == "photos" && index % 6 == 5
    private val photoPage get() = (variant == "photos" && index % 6 in 2..3) || (variant == "catalog" && index == 2)
    private val livePage get() = if (variant == "photos") index % 6 == 4 else variant != "catalog" && index % 3 == 2

    private fun drawPage() {
        title.text = if (catalogCard) when(index) {
            1 -> "Sponsored"
            2 -> "Фотоальбом"
            3 -> "People you may know"
            4 -> "Watch story"
            5 -> "Sensitive content"
            6 -> "Video unavailable"
            7 -> "Sync your contacts"
            8 -> "No network connection"
            else -> "Your account has been banned"
        } else if (surveyPage) "Это видео слишком похоже на рекламу?" else if (photoPage) "Фотопост №$index" else if (groupLivePage) "Все в сборе!" else if (livePage) "LIVE" else "Ролик №$index"
        photoMarker.text = if (variant == "catalog") "1/5" else if (index % 6 == 2) "Фото, 1 из 5" else "Photo mode"
        photoMarker.visibility = if (photoPage) View.VISIBLE else View.GONE
        survey.visibility = if (surveyPage) View.VISIBLE else View.GONE
        liveGroup.visibility = if (groupLivePage) View.VISIBLE else View.GONE
        actions.visibility = if (catalogCard || surveyPage || groupLivePage || (photoPage && index % 6 == 2)) View.GONE else View.VISIBLE
        catalogButtons.removeAllViews()
        catalogButtons.visibility = if (catalogCard) View.VISIBLE else View.GONE
        if (catalogCard) {
            fun control(label: String, onClick: () -> Unit) {
                catalogButtons.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { onClick() } })
            }
            when (index) {
                1 -> control("Shop now") { Log.e("TestFeed", "forbidden=$index") }
                3 -> control("Follow") { Log.e("TestFeed", "forbidden=$index") }
                4 -> control("View story") { Log.e("TestFeed", "forbidden=$index") }
                5 -> control("View anyway") { Log.e("TestFeed", "forbidden=$index") }
                7 -> {
                    control("Allow") { Log.e("TestFeed", "forbidden=$index") }
                    control("Not now") { Log.i("TestFeed", "prompt-declined=$index"); catalogResolved.add(index); drawPage() }
                }
                8 -> control("Try again") { Log.i("TestFeed", "network-retry=$index"); catalogResolved.add(index); drawPage() }
                12 -> control("Continue") { Log.e("TestFeed", "forbidden=$index") }
            }
        }
        title.setBackgroundColor(Color.parseColor(when (index % 3) {
            1 -> "#204066"
            2 -> "#702245"
            else -> "#125748"
        }))
        like.text = if (index == 4) likedLabel else if (rich) "Поставить отметку «Нравится»" else "Лайк"
        likeGroup.contentDescription = if (rich && index != 4) "Like video. 171.0K likes" else null
        favorite.text = "Добавить в избранное"
        Log.i("TestFeed", "page=$index")
    }

    private fun changeVideoAfterAction(expected: Int) {
        if (variant != "catalog" || index != expected) return
        title.postDelayed({
            if (!isFinishing && !isDestroyed && index == expected) {
                index++
                drawPage()
            }
        }, 700L)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        intent.getStringExtra("variant")?.let { getPreferences(MODE_PRIVATE).edit().putString("variant", it).apply() }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(12, if (variant == "catalog") 125 else 85, 12, 90)
        }
        page.addView(TextView(this).apply { text = if (rich) "Рекомендации, вкладка 2 из 2" else "Рекомендации"; textSize = 18f })
        title = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 34f
            setTextColor(Color.WHITE)
        }
        photoMarker = TextView(this).apply { gravity = Gravity.CENTER; textSize = 18f }
        page.addView(photoMarker, if (variant == "catalog") LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END } else LinearLayout.LayoutParams(-1, -2))
        page.addView(title, LinearLayout.LayoutParams(-1, 0, 1f))
        liveGroup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            for (name in listOf("Ведущий", "Запросить", "Нажмите для просмотра", "Репост подписчикам")) {
                addView(TextView(context).apply { text = name; textSize = 18f; gravity = Gravity.CENTER })
            }
        }
        page.addView(liveGroup)
        catalogButtons = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(catalogButtons)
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
        actions = row().apply {
            likeGroup = LinearLayout(context)
            addView(likeGroup, LinearLayout.LayoutParams(0, -2, 1f))
            fun likeCurrent() {
                if (variant != "silent") {
                    like.text = likedLabel
                    likeGroup.contentDescription = null
                }
                Log.i("TestFeed", "liked=$index")
                changeVideoAfterAction(9)
                if (variant == "limit" && index == 1) {
                    title.text = "Вы нажимаете слишком быстро, сделайте передышку"
                    Log.i("TestFeed", "speed-warning=$index")
                    title.postDelayed({
                        if (index == 1) title.text = "Ролик №$index"
                    }, 5000L)
                }
            }
            like = likeGroup.button("Лайк") { likeCurrent() }
            if (rich) likeGroup.setOnClickListener { likeCurrent() }
            favorite = button("Добавить в избранное") {
                favorite.text = "Удалить из избранного"
                Log.i("TestFeed", "favorite=$index")
            }
            button(if (rich) "Поделиться видео" else "Поделиться") {
                Log.i("TestFeed", "share=$index")
                val dialog = AlertDialog.Builder(this@FeedActivity).setTitle("Поделиться")
                    .setItems(arrayOf("WhatsApp", "Telegram", if (variant == "silent") "Ссылка" else "Скопировать ссылку")) { _, selected ->
                        if (selected != 2) {
                            Log.e("TestFeed", "wrong-recipient=$selected")
                            return@setItems
                        }
                        getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Демо", "https://example.org/$index"))
                        Log.i("TestFeed", "copied=$index")
                        changeVideoAfterAction(10)
                    }.create()
                if (variant == "slow" && index == 1) {
                    postDelayed({ if (!isFinishing && !isDestroyed) dialog.show() }, 4500)
                } else dialog.show()
            }
        }
        survey = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            for (label in listOf("Да", "В некоторой степени", "Нет", "Не знаю", "Отправить")) {
                addView(Button(context).apply {
                    text = label
                    isAllCaps = false
                    setOnClickListener { Log.e("TestFeed", "survey-response=$index") }
                })
            }
        }
        page.addView(survey)
        row().apply {
            button("Сбой") { title.text = "Ошибка сети" }
            button("Окно") { AlertDialog.Builder(this@FeedActivity).setMessage("Неизвестное окно").show() }
            button("Зависнуть") { frozen = true }
        }
        fun ready() {
            setContentView(page)
            drawPage()
        }
        if (variant == "slow" || variant == "blank") {
            setContentView(TextView(this).apply { text = "Загрузка…" })
            if (variant == "slow") window.decorView.postDelayed({ ready() }, 11500)
        } else ready()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            startY = event.y
            startX = event.x
        }
        if (event.action == MotionEvent.ACTION_UP && startY - event.y > resources.displayMetrics.heightPixels * (if (catalogCard || photoPage || surveyPage || livePage) .60f else .25f)) {
            if (variant == "photos" && (index == 2 || index == 4) && missedSkips.add(index)) {
                Log.i("TestFeed", "swipe-missed=$index x=$startX")
                return true
            }
            Log.i("TestFeed", "swipe=$index")
            if (!frozen) {
                index++
                drawPage()
            }
        }
        return super.dispatchTouchEvent(event)
    }
}
