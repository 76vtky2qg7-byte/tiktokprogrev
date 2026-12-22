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
    private var missingSince = 0L
    private var waiting = false
    private enum class Step { WATCH, LIKE_SENT, MENU, RETURN, SWIPING, VERIFY }
    private var step = Step.WATCH
    private val menuOpen get() = step == Step.MENU || step == Step.RETURN
    private var from = Screen.UNKNOWN
    private var pausedAt = 0L
    private var clipboardUntil = 0L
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
        step = Step.WATCH
        clipboardUntil = 0L
        current = ""
        session = Session(store.minutes * 60000L)
        deadline = elapsedRealtime() + 25000
        missingSince = 0L
        waiting = false
        store.prefs.edit().putInt("viewed", 0).apply()
        store.log("Запуск • ${store.minutes} мин")
        schedule(350)
    }

    fun stop(reason: String) {
        if (session == null) return
        session = null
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
        if (event.packageName?.toString() != target) {
            if (event.packageName == "com.android.systemui" && elapsedRealtime() < clipboardUntil)
                guarded { read() }
            else stop("Выход из TikTok")
        }
        else if (!menuOpen && event.className?.contains("Dialog") == true) stop("Неизвестное окно")
        else if (!menuOpen && event.windowId != windowId) guarded { read() }
    }

    private fun read(): Feed? {
        if (!getSystemService(PowerManager::class.java).isInteractive) {
            stop("Экран выключен")
            return null
        }
        val root = rootInActiveWindow
        if (root == null || root.packageName?.toString() != target) {
            if (waiting || windowId != -1 || elapsedRealtime() >= deadline) stop("Лента TikTok недоступна")
            return null
        }
        if (windowId != -1 && !menuOpen && root.windowId != windowId) {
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

    private fun checkFeed() {
        val s = session ?: return
        val feed = read() ?: run {
            if (session != null) schedule(400)
            return
        }
        val now = elapsedRealtime()
        if (feed.needsLogin) return stop("Войдите в TikTok и откройте рекомендации")
        if (windowId == -1) {
            if (feed.screen == Screen.UNKNOWN || feed.identity.isBlank()) {
                if (now >= deadline) return stop("Лента не распознана • ${feed.missing}")
                if (!waiting) {
                    waiting = true
                    panel.waiting { stop("Остановлено вручную") }
                }
                return schedule(500)
            }
            windowId = feed.windowId
            openedAt = android.os.SystemClock.uptimeMillis()
            showPanel()
            store.log("Лента открыта")
        }
        s.advance(now)
        if (s.remaining == 0L) return stop("Время истекло")
        panel.refresh(s)
        if (!menuOpen && (feed.screen == Screen.UNKNOWN || feed.identity.isBlank())) {
            if (missingSince == 0L) missingSince = now
            if (feed.obstructed || now - missingSince >= 2000L)
                return stop("Лента не распознана • ${feed.missing}")
            if (step == Step.WATCH) current = ""
            return schedule(300)
        }
        missingSince = 0L
        if (s.paused && step != Step.SWIPING && step != Step.VERIFY) return schedule(800)

        when (step) {
            Step.SWIPING -> return stop("Нет ответа на жест")
            Step.VERIFY -> {
                if (!s.moved(from, current, feed.identity)) {
                    if (now >= deadline) stop("Смена ролика не подтверждена") else schedule(300)
                    return
                }
                store.prefs.edit().putInt("viewed", s.viewed).apply()
                store.log(if (from == Screen.LIVE) "LIVE пропущен" else "Просмотрено • ${s.viewed}")
                panel.refresh(s)
                current = ""
                step = Step.WATCH
                if (s.paused) return schedule(800)
            }
            Step.MENU -> {
                if (feed.canCopy) {
                    if (!feed.click(Action.COPY)) return stop("Не удалось нажать «Скопировать ссылку»")
                    store.log("Нажато «Скопировать ссылку»")
                    clipboardUntil = elapsedRealtime() + 3000
                    step = Step.RETURN
                    deadline = elapsedRealtime() + 8000
                } else if (now >= deadline) return stop("Команда копирования не найдена")
                return schedule(350)
            }
            Step.RETURN -> {
                if (feed.windowId != windowId || feed.canCopy || feed.screen == Screen.UNKNOWN) {
                    if (now >= deadline) return stop("Лента не вернулась после копирования")
                    return schedule(350)
                }
                if (feed.identity != current || feed.screen != Screen.FEED)
                    return stop("Ролик изменился после копирования")
                return swipe(feed, s)
            }
            Step.LIKE_SENT -> {
                if (feed.identity != current || feed.screen != Screen.FEED) return stop("Ролик изменился")
                if (!feed.alreadyLiked) {
                    if (now >= deadline) return stop("Лайк не подтверждён интерфейсом")
                    return schedule(300)
                }
                store.log("Лайк установлен")
                return share(feed)
            }
            Step.WATCH -> Unit
        }

        if (feed.screen == Screen.LIVE) {
            current = feed.identity
            return swipe(feed, s)
        }
        if (current != feed.identity) {
            current = feed.identity
            due = now + Random.nextInt(store.low, store.high + 1) * 1000L
        }
        if (now < due) return schedule(minOf(1000L, due - now, s.remaining))
        if (feed.alreadyLiked) {
            store.log("Лайк уже стоит")
            return share(feed)
        }
        if (!feed.click(Action.LIKE)) return stop("Кнопка лайка недоступна")
        store.log("Нажато «Лайк»")
        step = Step.LIKE_SENT
        deadline = elapsedRealtime() + 6000
        schedule(350)
    }

    private fun share(feed: Feed) {
        if (!feed.click(Action.SHARE)) return stop("Кнопка «Поделиться» недоступна")
        store.log("Нажато «Поделиться»")
        step = Step.MENU
        deadline = elapsedRealtime() + 8000
        schedule(350)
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
        step = Step.SWIPING
        from = feed.screen
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) {
                if (session !== s) return
                step = Step.VERIFY
                deadline = elapsedRealtime() + 3000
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
            val now = elapsedRealtime()
            s.advance(now)
            s.paused = !s.paused
            if (s.paused) pausedAt = now
            else {
                due += now - pausedAt
                if (step == Step.LIKE_SENT || menuOpen) deadline += now - pausedAt
            }
            store.log(if (s.paused) "Пауза" else "Продолжение")
            panel.refresh(s)
            if (step != Step.SWIPING && step != Step.VERIFY) schedule(80)
        } }, { stop("Остановлено вручную") })
    }
}
