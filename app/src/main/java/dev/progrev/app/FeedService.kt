package dev.progrev.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock.elapsedRealtime
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import kotlin.random.Random

class FeedService : AccessibilityService() {
    companion object {
        var instance: FeedService? = null
            private set
    }
    private val handler = Handler(Looper.getMainLooper())
    private val store by lazy { Store(this) }
    private val panel by lazy { Panel(this) }
    private var session: Session? = null
    private var target = ""
    private var windowId = -1
    private var openedAt = 0L
    private var deadline = 0L
    private var due = 0L
    private var previous: Feed? = null
    private var moving = false
    private var copying = false
    private var confirming = false
    private var current = ""
    private val tick = Runnable { guarded { checkFeed() } }

    override fun onServiceConnected() { instance = this }
    override fun onInterrupt() = stop("Служба прервана")
    override fun onDestroy() {
        stop("Служба отключена")
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun begin(pkg: String) {
        stop("Новый запуск")
        target = pkg
        windowId = -1
        previous = null
        moving = false
        copying = false
        confirming = false
        current = ""
        session = Session(store.minutes * 60000L)
        deadline = elapsedRealtime() + 10000
        store.prefs.edit().putInt("viewed", 0).apply()
        store.log("Запуск • ${store.minutes} мин")
        schedule(350)
    }

    fun stop(reason: String) {
        if (session == null) return
        session = null
        previous = null
        handler.removeCallbacksAndMessages(null)
        runCatching { panel.remove() }
        store.log("Стоп • $reason")
        Toast.makeText(this, reason, Toast.LENGTH_SHORT).show()
    }

    private fun guarded(work: () -> Unit) {
        if (session == null) return
        try { work() } catch (e: RuntimeException) { stop("Ошибка • ${e.javaClass.simpleName}") }
    }
    private fun schedule(delay: Long) {
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, delay)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (session == null || windowId == -1 || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (event.packageName == packageName || event.eventTime < openedAt) return
        if (event.packageName?.toString() != target) stop("Выход из TikTok")
        else if (!copying && event.className?.contains("Dialog") == true) stop("Неизвестное окно")
        else if (!copying && event.windowId != windowId) guarded { read() }
    }

    private fun read(): Feed? {
        if (!getSystemService(PowerManager::class.java).isInteractive) {
            stop("Экран выключен")
            return null
        }
        val root = rootInActiveWindow
        if (root == null || root.packageName?.toString() != target) {
            if (windowId != -1 || elapsedRealtime() >= deadline) stop("Лента TikTok недоступна")
            return null
        }
        if (windowId != -1 && !copying && root.windowId != windowId) {
            stop("Неизвестное окно")
            return null
        }
        if (windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
                    (it.isFocused && it.id != root.windowId && it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) }) {
            stop("Постороннее окно")
            return null
        }
        return Feed(root).also {
            if (it.screen == Screen.ERROR) stop("Ошибка в ленте")
        }.takeIf { session != null }
    }

    private fun interval(feed: Feed): Long =
        if (feed.screen == Screen.LIVE && store.skip) 550L else Random.nextInt(store.low, store.high + 1) * 1000L

    private fun checkFeed() {
        val s = session ?: return
        val now = elapsedRealtime()
        val feed = read() ?: run {
            if (session != null) schedule(400)
            return
        }
        if (copying) {
            if (feed.click(Action.COPY)) stop("Нажато «Скопировать ссылку»")
            else if (now >= deadline) stop("Команда копирования не найдена")
            else schedule(300)
            return
        }
        if (feed.screen == Screen.UNKNOWN || feed.identity.isBlank()) {
            if (windowId == -1 && now < deadline) schedule(400) else stop("Лента не распознана")
            return
        }
        if (windowId == -1) {
            windowId = feed.windowId
            openedAt = android.os.SystemClock.uptimeMillis()
            showPanel()
            store.log("Лента открыта")
        }
        s.advance(now)
        if (s.remaining == 0L) return stop("Время истекло")
        if (confirming) {
            if (now >= deadline || current != feed.identity) return stop("Подтверждение отменено")
            schedule(900)
            return
        }
        panel.refresh(s)
        if (moving) {
            if (now >= deadline) stop("Нет ответа на жест") else schedule(500)
            return
        }
        previous?.let { old ->
            if (!s.moved(old.screen, old.identity, feed.identity)) {
                if (now >= deadline) stop("Смена ролика не подтверждена") else schedule(350)
                return
            }
            previous = null
            store.prefs.edit().putInt("viewed", s.viewed).apply()
            store.log(if (old.screen == Screen.LIVE) "LIVE пропущен" else "Просмотрено • ${s.viewed}")
            panel.refresh(s)
        }
        if (current != feed.identity) {
            current = feed.identity
            due = now + interval(feed)
        }
        if (s.paused) return schedule(1000)
        if (now >= due) swipe(feed, s) else schedule(minOf(1000L, due - now, s.remaining))
    }

    private fun swipe(feed: Feed, s: Session) {
        val b = feed.bounds
        if (b.isEmpty) return stop("Лента недоступна")
        val path = Path().apply {
            moveTo(b.exactCenterX(), b.top + b.height() * .77f)
            lineTo(b.exactCenterX(), b.top + b.height() * .34f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300)).build()
        moving = true
        deadline = elapsedRealtime() + 3300
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) {
                if (session !== s) return
                previous = feed
                moving = false
                schedule(600)
            }
            override fun onCancelled(gestureDescription: GestureDescription) {
                if (session === s) stop("Жест отменён")
            }
        }, handler)
        if (accepted) schedule(3500) else stop("Жест отклонён")
    }

    private fun showPanel() {
        panel.show({ guarded {
            val s = session ?: return@guarded
            s.advance(elapsedRealtime())
            s.paused = !s.paused
            if (!s.paused) current = ""
            store.log(if (s.paused) "Пауза" else "Продолжение")
            panel.refresh(s)
            if (!moving && previous == null) schedule(50)
        } }, { stop("Остановлено вручную") }, { action -> guarded { ask(action) } })
    }

    private fun ask(action: Action) {
        if (moving || previous != null || copying) return
        val feed = read() ?: return
        if (feed.screen != Screen.FEED || feed.identity != current) return stop("Ролик недоступен")
        confirming = true
        deadline = elapsedRealtime() + 15000
        panel.confirm(action, { guarded {
            val s = session ?: return@guarded
            s.advance(elapsedRealtime())
            if (!confirming || elapsedRealtime() > deadline || s.remaining == 0L)
                return@guarded stop("Время подтверждения истекло")
            val fresh = read() ?: return@guarded
            if (fresh.screen != Screen.FEED || fresh.identity != current) return@guarded stop("Ролик изменился")
            confirming = false
            if (!fresh.click(if (action == Action.COPY) Action.SHARE else action))
                return@guarded stop("Кнопка недоступна • ${action.title}")
            when (action) {
                Action.SHARE -> stop("Выберите получателя вручную")
                Action.COPY -> {
                    copying = true
                    deadline = elapsedRealtime() + 3000
                    panel.remove()
                    schedule(350)
                }
                Action.LIKE -> {
                    store.log("Нажато «Лайк»")
                    current = ""
                    showPanel()
                    schedule(350)
                }
            }
        } }, { guarded {
            confirming = false
            current = ""
            showPanel()
            schedule(50)
        } })
    }
}
