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
    private enum class Step { WATCH, SHARE, MENU, RETURN, SWIPING, VERIFY }
    private var step = Step.WATCH
    private val menuOpen get() = step == Step.MENU || step == Step.RETURN
    private var from = Screen.UNKNOWN
    private var skipRetries = 0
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
        skipRetries = 0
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
            guarded { read() }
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
        val activePackage = root?.packageName?.toString()
        val clipboardPending = elapsedRealtime() < clipboardUntil
        when (Rules.foreground(target, activePackage, clipboardPending)) {
            WindowDecision.WAIT -> return null
            WindowDecision.STOP -> {
                if (waiting || windowId != -1 || elapsedRealtime() >= deadline)
                    stop(if (activePackage == null) "Лента TikTok недоступна" else "Выход из TikTok")
                return null
            }
            WindowDecision.READY -> Unit
        }
        if (root == null) return null
        if (windowId != -1 && !menuOpen && root.windowId != windowId) {
            stop("Неизвестное окно")
            return null
        }
        val other = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
            (it.isFocused && it.id != root.windowId && it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) }
        if (other != null) {
            val decision = Rules.focusedWindow(other.root?.packageName?.toString(),
                other.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD, clipboardPending)
            if (decision == WindowDecision.STOP) stop("Постороннее окно")
            return null
        }
        return Feed(root, knownFeedWindow = windowId != -1 && root.windowId == windowId && !menuOpen).also {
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
        if (!menuOpen && step != Step.SHARE && (feed.screen == Screen.UNKNOWN || feed.identity.isBlank())) {
            if (missingSince == 0L) missingSince = now
            val settle = if (step == Step.VERIFY && Rules.longSkip(from)) 5000L else 2000L
            if (feed.obstructed || now - missingSince >= settle)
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
                    if (now < deadline) schedule(300)
                    else if (Rules.longSkip(from) && feed.screen == from && !s.paused && skipRetries < 2) {
                        skipRetries++
                        swipe(feed, s)
                    } else stop("Смена публикации не подтверждена")
                    return
                }
                store.prefs.edit().putInt("viewed", s.viewed).apply()
                store.log(when (from) {
                    Screen.LIVE -> "LIVE пропущен"
                    Screen.PHOTO -> "Фотопост пропущен"
                    Screen.SURVEY -> "Опрос пропущен"
                    else -> "Просмотрено • ${s.viewed}"
                })
                skipRetries = 0
                panel.refresh(s)
                current = ""
                step = Step.WATCH
                if (s.paused) return schedule(800)
            }
            Step.MENU -> {
                if (feed.canCopy) {
                    if (!feed.click(Action.COPY)) return stop("Не удалось нажать «Скопировать ссылку»")
                    store.log("Нажато «Скопировать ссылку»")
                    clipboardUntil = elapsedRealtime() + 8000
                    step = Step.RETURN
                    deadline = elapsedRealtime() + 8000
                } else if (now >= deadline) return stop("Команда копирования не найдена")
                return schedule(350)
            }
            Step.RETURN -> {
                if (feed.screen == Screen.SURVEY && feed.windowId == windowId) {
                    current = feed.identity
                    return swipe(feed, s)
                }
                if (feed.windowId != windowId || feed.canCopy || !feed.canShare || feed.screen == Screen.LIVE || feed.screen == Screen.PHOTO) {
                    if (now >= deadline) return stop("Лента не вернулась после копирования")
                    return schedule(350)
                }
                current = feed.identity
                return swipe(feed, s, Screen.FEED)
            }
            Step.SHARE -> {
                if (feed.screen == Screen.SURVEY) {
                    current = feed.identity
                    return swipe(feed, s)
                }
                if (feed.obstructed || feed.screen == Screen.LIVE || feed.screen == Screen.PHOTO) return stop("Неизвестное окно")
                if (!feed.canShare) {
                    if (now >= deadline) return stop("Кнопка «Поделиться» недоступна")
                    return schedule(300)
                }
                return share(feed)
            }
            Step.WATCH -> Unit
        }

        if (Rules.skipOnly(feed.screen)) {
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
        step = Step.SHARE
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

    private fun swipe(feed: Feed, s: Session, source: Screen = feed.screen) {
        val b = feed.bounds
        if (b.isEmpty) return stop("Лента недоступна")
        val spec = Rules.swipeSpec(source)
        val x = if (source == Screen.LIVE) b.left + b.width() *
            when (skipRetries) { 1 -> .60f; 2 -> .25f; else -> .38f }
            else b.exactCenterX()
        val path = Path().apply {
            moveTo(x, b.top + b.height() * spec.start)
            lineTo(x, b.top + b.height() * spec.end)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, spec.duration)).build()
        step = Step.SWIPING
        from = source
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
                if (step == Step.SHARE || menuOpen) deadline += now - pausedAt
            }
            store.log(if (s.paused) "Пауза" else "Продолжение")
            panel.refresh(s)
            if (step != Step.SWIPING && step != Step.VERIFY) schedule(80)
        } }, { stop("Остановлено вручную") })
    }
}
