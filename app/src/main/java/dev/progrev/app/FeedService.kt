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
    private var pace = ActionPacer()
    private var interruptedVideo: String? = null
    private var interruption: Screen? = null
    private var interruptionStarted = 0L
    private var interruptionClicked = false
    private var target = ""
    private var windowId = -1
    private var openedAt = 0L
    private var deadline = 0L
    private var due = 0L
    private var missingSince = 0L
    private var waiting = false
    private enum class Step { WATCH, SAVE, NEXT, SHARE, MENU, RETURN, SWIPING, VERIFY }
    private var plan = AfterLike.COPY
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
        pace = ActionPacer()
        interruptedVideo = null
        openedAt = 0L
        interruption = null
        interruptionStarted = 0L
        interruptionClicked = false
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
        if (session == null) return
        if (event.packageName?.toString() == target &&
            Rules.rateLimited(event.text.map(Rules::normalize))) {
            guarded { ratePause() }
            return
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            ScreenCatalog.systemPermissionPackage(event.packageName?.toString().orEmpty())) {
            stop("Системное окно разрешения • требуется ручное действие")
            return
        }
        if (openedAt == 0L || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventTime < openedAt) return
        if (event.packageName == packageName && event.className != MainActivity::class.java.name) return
        if (event.packageName?.toString() != target) {
            if (event.packageName == "com.android.systemui" && elapsedRealtime() < clipboardUntil)
                guarded { read() }
            else stop("Выход из TikTok")
        }
        else if (windowId == -1) return
        else if (!menuOpen && event.className?.contains("Dialog") == true) guarded {
            val next = read()
            if (next != null && next.screen !in setOf(Screen.WAIT, Screen.PROMPT)) stop("Неизвестное окно")
        }
        else if (!menuOpen && event.windowId != windowId) guarded { read() }
    }

    private fun waitForMenu(): Feed? {
        if (session?.paused != true && elapsedRealtime() >= deadline)
            stop("Не удалось дождаться переключения окна «Поделиться»")
        return null
    }

    private fun read(): Feed? {
        if (!getSystemService(PowerManager::class.java).isInteractive) {
            stop("Экран выключен")
            return null
        }
        val active = rootInActiveWindow
        if (active == null && menuOpen) return waitForMenu()
        if (active == null || active.packageName?.toString() != target) {
            if (waiting || openedAt != 0L || elapsedRealtime() >= deadline) stop("Лента TikTok недоступна")
            return null
        }
        if (openedAt == 0L) openedAt = android.os.SystemClock.uptimeMillis()
        val visible = windows
        if (visible.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD &&
                (!menuOpen || it.isActive || it.isFocused) }) {
            if (menuOpen) return waitForMenu()
            stop("Открыта клавиатура")
            return null
        }
        val other = visible.firstOrNull { it.isFocused && it.id != active.windowId &&
            it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
        val root = if (other == null) active else {
            if (!menuOpen) {
                stop("Постороннее окно")
                return null
            }
            if (other.type != AccessibilityWindowInfo.TYPE_APPLICATION) return waitForMenu()
            val focused = other.root
            when (Rules.shareWindow(windowId, active.windowId, other.id,
                    focused?.packageName?.toString(), target, step == Step.MENU)) {
                WindowChoice.ACTIVE -> active
                WindowChoice.FOCUSED -> focused ?: return waitForMenu()
                WindowChoice.WAIT -> return waitForMenu()
                WindowChoice.STOP -> {
                    stop("Постороннее приложение")
                    return null
                }
            }
        }
        val feed = Feed(root, knownFeedWindow = windowId != -1 && root.windowId == windowId && !menuOpen)
        if (feed.screen == Screen.LIMIT) {
            ratePause()
            return null
        }
        if (feed.screen == Screen.HOLD) {
            stop(feed.manualReason ?: "Требуется ручная проверка")
            return null
        }
        if (windowId != -1 && !menuOpen && root.windowId != windowId &&
            feed.screen !in setOf(Screen.PROMPT, Screen.WAIT)) {
            stop("Неизвестное окно")
            return null
        }
        return feed.also {
            if (it.screen == Screen.ERROR) stop("Ошибка в ленте")
        }.takeIf { session != null }
    }

    private fun ratePause() {
        val s = session ?: return
        val now = elapsedRealtime()
        if (pace.warned(now)) {
            s.advance(now)
            windowId = -1
            step = Step.WATCH
            waiting = false
            missingSince = 0L
            if (current.isNotBlank()) interruptedVideo = current
            current = ""
            deadline = now + 55000L
            clipboardUntil = 0L
            skipRetries = 0
            interruption = null
            store.log("Перерыв • предупреждение TikTok, 30 с")
            showPanel()
        }
        panel.refresh(s, pace.restTime(now))
        schedule(500)
    }

    private fun handleInterruption(feed: Feed, s: Session, now: Long) {
        val kind = feed.screen
        if (interruption != kind) {
            interruption = kind
            interruptionStarted = now
            interruptionClicked = false
            if (step != Step.WATCH) interruptedVideo = current
            step = Step.WATCH
            current = ""
            windowId = -1
            waiting = false
            missingSince = 0L
            deadline = now + 115000L
            showPanel()
            store.log(if (kind == Screen.WAIT) "Ожидание сети или загрузки" else "Необязательное предложение")
        }
        s.advance(now)
        if (s.remaining == 0L) return stop("Время истекло")
        val elapsed = now - interruptionStarted
        panel.refresh(s, status = if (kind == Screen.WAIT) "Ожидаю загрузку…" else "Предложение TikTok")
        if (s.paused) return schedule(800)
        val timeout = if (kind == Screen.WAIT) 90000L else 12000L
        if (elapsed >= timeout) return stop(if (kind == Screen.WAIT)
            "Сеть или загрузка не восстановилась" else "Предложение требует ручного действия")
        if (!interruptionClicked && pace.waitTime(now) == 0L) {
            val action = when {
                kind == Screen.PROMPT && feed.canDismiss -> Action.DISMISS
                kind == Screen.WAIT && elapsed >= 10000L && feed.canRetry -> Action.RETRY
                else -> null
            }
            if (action != null) {
                interruptionClicked = true
                if (feed.click(action)) {
                    pace.acted(elapsedRealtime())
                    store.log(if (action == Action.DISMISS) "Предложение отклонено" else "Повтор загрузки")
                } else store.log("Команда недоступна, ожидаю изменения экрана")
            }
        }
        schedule(750)
    }

    private fun checkFeed() {
        val s = session ?: return
        val rest = pace.restTime(elapsedRealtime())
        if (rest > 0L) {
            s.advance(elapsedRealtime())
            if (s.remaining == 0L) return stop("Время истекло")
            panel.refresh(s, rest)
            return schedule(minOf(500L, rest))
        }
        val feed = read() ?: run {
            if (session != null) schedule(400)
            return
        }
        val now = elapsedRealtime()
        if (feed.needsLogin) return stop("Войдите в TikTok и откройте рекомендации")
        if (feed.screen == Screen.PROMPT || feed.screen == Screen.WAIT) return handleInterruption(feed, s, now)
        if (interruption != null) {
            interruption = null
            waiting = false
            deadline = now + 25000L
        }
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

        val wait = pace.waitTime(now)
        if (step != Step.SWIPING && step != Step.VERIFY && wait > 0L &&
            !(step == Step.WATCH && feed.screen == Screen.FEED && interruptedVideo == null))
            return schedule(minOf(500L, wait))
        if (step in setOf(Step.SAVE, Step.NEXT, Step.SHARE, Step.RETURN) && feed.screen == Screen.FEED &&
            feed.windowId == windowId && !feed.canCopy && feed.identity != current) {
            step = Step.WATCH
            current = ""
            store.log("Ролик сменился • начинаю новый просмотр")
        }
        if (step in setOf(Step.WATCH, Step.SAVE, Step.NEXT, Step.SHARE, Step.RETURN) &&
            Rules.skipOnly(feed.screen) && feed.windowId == windowId && (!menuOpen || !feed.canCopy)) {
            if (feed.screen == Screen.SKIP) store.log("Пропускаю • ${feed.cardReason ?: "Карточка"}")
            interruptedVideo = null
            current = feed.identity
            skipRetries = 0
            return swipe(feed, s)
        }
        when (step) {
            Step.SWIPING -> return stop("Нет ответа на жест")
            Step.VERIFY -> {
                if (!s.moved(from, current, feed.identity)) {
                    if (now < deadline) schedule(300)
                    else if (Rules.longSkip(from) && feed.screen == from && !s.paused && skipRetries < 2) {
                        if (wait > 0L) return schedule(wait)
                        skipRetries++
                        swipe(feed, s)
                    } else stop("Смена публикации не подтверждена • ${from.name}")
                    return
                }
                store.prefs.edit().putInt("viewed", s.viewed).apply()
                store.log(when (from) {
                    Screen.LIVE -> "LIVE пропущен"
                    Screen.PHOTO -> "Фотопост пропущен"
                    Screen.SURVEY -> "Опрос пропущен"
                    Screen.SKIP -> "Карточка пропущена"
                    else -> "Просмотрено • ${s.viewed}"
                })
                skipRetries = 0
                panel.refresh(s)
                current = ""
                step = Step.WATCH
                if (s.paused) return schedule(800)
                if (Rules.skipOnly(feed.screen)) return schedule(350)
            }
            Step.MENU -> {
                if (feed.canCopy) {
                    if (!feed.click(Action.COPY)) return stop("Не удалось нажать «Скопировать ссылку»")
                    pace.acted(elapsedRealtime())
                    store.log("Нажато «Скопировать ссылку»")
                    clipboardUntil = elapsedRealtime() + 3000
                    step = Step.RETURN
                    deadline = elapsedRealtime() + 8000
                } else if (now >= deadline) return stop("Команда копирования не найдена")
                return schedule(350)
            }
            Step.RETURN -> {
                if (feed.windowId != windowId || feed.canCopy || !feed.canShare || feed.identity != current) {
                    if (now >= deadline) return stop("Лента не вернулась после копирования")
                    return schedule(350)
                }
                current = feed.identity
                return swipe(feed, s, Screen.FEED)
            }
            Step.SAVE -> {
                if (feed.screen != Screen.FEED || feed.identity != current) {
                    step = Step.WATCH
                    current = ""
                    return schedule(350)
                }
                val saved = feed.canSave && feed.click(Action.SAVE)
                if (saved) {
                    pace.acted(elapsedRealtime())
                    store.log("Нажато «Добавить в избранное»")
                } else store.log("Сохранение недоступно или ролик уже в избранном • копирую ссылку")
                step = if (plan.copy || !saved) Step.SHARE else Step.NEXT
                deadline = elapsedRealtime() + 8000L
                return schedule(350)
            }
            Step.NEXT -> {
                if (feed.screen != Screen.FEED || feed.identity != current || feed.canCopy)
                    return stop("Лента не распознана после сохранения")
                return swipe(feed, s)
            }
            Step.SHARE -> {
                if (feed.obstructed) return stop("Неизвестное окно")
                if (!feed.canShare || feed.identity != current) {
                    if (now >= deadline) return stop("Кнопка «Поделиться» недоступна")
                    return schedule(300)
                }
                return share(feed)
            }
            Step.WATCH -> Unit
        }

        if (interruptedVideo != null) {
            val sameVideo = feed.identity == interruptedVideo
            interruptedVideo = null
            if (sameVideo) {
                current = feed.identity
                return swipe(feed, s)
            }
        }
        if (Rules.skipOnly(feed.screen)) {
            current = feed.identity
            return swipe(feed, s)
        }
        if (current != feed.identity) {
            current = feed.identity
            due = now + Random.nextInt(store.low, store.high + 1) * 1000L
        }
        val remaining = maxOf(due - now, wait)
        if (remaining > 0) return schedule(minOf(1000L, remaining, s.remaining))
        if (feed.alreadyLiked) {
            store.log("Лайк уже стоит")
            return afterLike()
        }
        if (!feed.click(Action.LIKE)) return stop("Кнопка лайка недоступна")
        pace.acted(elapsedRealtime())
        store.log("Нажато «Лайк»")
        afterLike()
    }

    private fun afterLike() {
        plan = Rules.afterLike(store.randomActions)
        step = if (plan.save) Step.SAVE else Step.SHARE
        deadline = elapsedRealtime() + 8000L
        schedule(350)
    }

    private fun share(feed: Feed) {
        if (!feed.click(Action.SHARE)) return stop("Кнопка «Поделиться» недоступна")
        pace.acted(elapsedRealtime())
        store.log("Нажато «Поделиться»")
        step = Step.MENU
        deadline = elapsedRealtime() + 8000
        schedule(350)
    }

    private fun swipe(feed: Feed, s: Session, source: Screen = feed.screen) {
        val b = feed.bounds
        if (b.isEmpty) return stop("Лента недоступна")
        val spec = Rules.swipeSpec(source, skipRetries)
        val x = b.left + b.width() * spec.x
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
                if (session !== s || step != Step.SWIPING) return
                step = Step.VERIFY
                deadline = elapsedRealtime() + 3000
                schedule(600)
            }
            override fun onCancelled(gestureDescription: GestureDescription) {
                if (session === s && step == Step.SWIPING) stop("Жест отменён")
            }
        }, handler)
        if (accepted) {
            pace.acted(elapsedRealtime())
            schedule(3500)
        } else stop("Жест отклонён")
    }

    private fun showPanel() {
        panel.show({ guarded {
            val s = session ?: return@guarded
            val now = elapsedRealtime()
            s.advance(now)
            s.paused = !s.paused
            if (s.paused) pausedAt = now
            else {
                val pauseDuration = now - pausedAt
                due += pauseDuration
                if (interruption != null) interruptionStarted += now - maxOf(pausedAt, interruptionStarted)
                if (step == Step.SAVE || step == Step.SHARE || menuOpen) deadline += pauseDuration
            }
            store.log(if (s.paused) "Пауза" else "Продолжение")
            panel.refresh(s)
            if (step != Step.SWIPING && step != Step.VERIFY) schedule(80)
        } }, { stop("Остановлено вручную") })
    }
}
