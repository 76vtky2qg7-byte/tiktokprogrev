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
        private const val TOO_FAST = "TikTok просит не нажимать так быстро. Сделайте перерыв"
        var instance: FeedService? = null
            private set
    }
    private val handler = Handler(Looper.getMainLooper())
    private val store by lazy { Store(this) }
    private val panel by lazy { Panel(this) }
    private var session: Session? = null
    private var target = ""
    private var windowId = -1
    private var deadline = 0L
    private var due = 0L
    private var missingSince = 0L
    private var waiting = false
    private enum class Step { WATCH, SHARE, MENU, RETURN, SWIPING, VERIFY }
    private var step = Step.WATCH
    private val menuOpen get() = step == Step.MENU || step == Step.RETURN
    private lateinit var gestureSent: Swipe
    private var pageScrolled = false
    private var swipeHeight = 0
    private var pausedAt = 0L
    private var focusGrace = FocusGrace()
    private var gap = ActionGap()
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
        focusGrace = FocusGrace()
        gap = ActionGap()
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

    // Всплывающие сообщения TikTok не всегда есть в дереве окна. Тексты не сохраняются.
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (session == null || event.packageName?.toString() != target) return
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            if ((step == Step.SWIPING || step == Step.VERIFY) && event.windowId == windowId &&
                gestureSent.source == Screen.FEED && event.scrollDeltaY >= swipeHeight / 2 &&
                event.scrollDeltaY > kotlin.math.abs(event.scrollDeltaX)) pageScrolled = true
            return
        }
        if (event.text.any { Rules.tooFast(Rules.normalize(it)) }) stop(TOO_FAST)
    }

    private fun holdWindow(reason: String, active: String?, focused: String?, foreignApp: Boolean): Feed? {
        val now = elapsedRealtime()
        // Только служебные данные окон: без подписей и текста.
        val detail = " • окно " + (active ?: "нет") + ", фокус " + (focused ?: "нет") +
            ", шаг " + step + ", окна " + windows.joinToString(" ") {
                "${it.id}/${it.type}" + if (it.isFocused) "*" else ""
            }
        if (!focusGrace.holding) store.log("Ожидание окна$detail")
        if (focusGrace.blocked(now, foreignApp) == WindowDecision.STOP)
            stop(reason + detail)
        return null
    }

    private fun read(): Feed? {
        if (!getSystemService(PowerManager::class.java).isInteractive) {
            stop("Экран выключен")
            return null
        }
        val root = rootInActiveWindow
        val activePackage = root?.packageName?.toString()
        val allWindows = windows
        val focusedApp = allWindows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }
        val focusedPackage = focusedApp?.root?.packageName?.toString()
        val foreignApp = focusedPackage != null && focusedPackage != target
        if (root == null || activePackage != target) {
            if (windowId == -1 && !waiting) {
                if (elapsedRealtime() >= deadline) stop("Лента TikTok недоступна")
                return null
            }
            return holdWindow("Выход из TikTok", activePackage, focusedPackage, foreignApp)
        }
        if (allWindows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
            stop("Открыта клавиатура")
            return null
        }
        if (windowId != -1 && !menuOpen && root.windowId != windowId)
            return holdWindow("Неизвестное окно", activePackage, focusedPackage, foreignApp)
        val other = allWindows.firstOrNull { it.isFocused && it.id != root.windowId &&
            it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
        if (other != null)
            return holdWindow("Постороннее окно", activePackage, other.root?.packageName?.toString(), foreignApp)
        if (focusGrace.holding) {
            val elapsed = focusGrace.ready(elapsedRealtime())
            deadline += elapsed
            // Время под чужим окном не считается просмотром и ожиданием загрузки ленты.
            if (session?.paused == false) due += elapsed
            missingSince = 0L
            store.log("Лента восстановлена")
        }
        return Feed(root, knownFeedWindow = windowId != -1 && root.windowId == windowId && !menuOpen).also {
            if (it.screen == Screen.ERROR) stop("Ошибка в ленте")
        }.takeIf { session != null }
    }

    private fun checkFeed() {
        val s = session ?: return
        val feed = read() ?: run {
            if (session != null) {
                s.advance(elapsedRealtime())
                if (s.remaining == 0L) stop("Время истекло")
                else schedule(400)
            }
            return
        }
        val now = elapsedRealtime()
        if (feed.tooFast) return stop(TOO_FAST)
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
            showPanel()
            store.log("Лента открыта")
        }
        s.advance(now)
        if (s.remaining == 0L) return stop("Время истекло")
        panel.refresh(s)
        if (!menuOpen && step != Step.SHARE && (feed.screen == Screen.UNKNOWN || feed.identity.isBlank())) {
            if (missingSince == 0L) missingSince = now
            val transitioning = step == Step.VERIFY && (feed.inputOrDialog || Rules.skipOnly(gestureSent.source))
            val settle = if (transitioning) 5000L else 2000L
            if ((feed.obstructed && !(transitioning && feed.inputOrDialog)) || now - missingSince >= settle)
                return stop("Лента не распознана • ${feed.missing}")
            if (step == Step.WATCH) current = ""
            return schedule(300)
        }
        missingSince = 0L
        if (s.paused && step != Step.SWIPING && step != Step.VERIFY) return schedule(800)

        val wait = gap.waitTime(now)
        if (step != Step.SWIPING && step != Step.VERIFY && wait > 0L)
            return schedule(minOf(350L, wait))

        if (step == Step.SWIPING) return stop("Нет ответа на жест")
        if (step == Step.VERIFY) {
            val sent = gestureSent
            val next = feed.video
            val changed = next != null && !feed.canCopy &&
                (pageScrolled || sent.video?.changedTo(next) == true)
            if (!s.moved(sent.source, sent.identity, feed.identity, changed)) {
                if (s.paused) return schedule(300)
                if (!feed.canCopy && sent.canRetry(feed.screen, feed.identity))
                    return swipe(feed, s, retry = true)
                if (now < deadline) schedule(300)
                else stop("После двух свайпов нет признаков смены публикации • " + sent.source)
                return
            }
            store.prefs.edit().putInt("viewed", s.viewed).apply()
            store.log(when (sent.source) {
                Screen.LIVE -> "LIVE пропущен"
                Screen.PHOTO -> "Фотопост пропущен"
                Screen.SURVEY -> "Опрос пропущен"
                else -> "Просмотрено • ${s.viewed}"
            })
            panel.refresh(s)
            current = ""
            step = Step.WATCH
            if (s.paused) return schedule(800)
            if (wait > 0L) return schedule(wait)
        }

        // A preview marker can appear after the video controls have loaded.
        if (feed.screen == Screen.PHOTO || feed.screen == Screen.LIVE) {
            if (feed.windowId == windowId && !feed.canCopy) return swipe(feed, s)
            if (menuOpen && now < deadline) return schedule(350)
            return stop("Публикация перекрыта меню")
        }
        when (step) {
            Step.MENU -> {
                if (feed.canCopy) {
                    if (!feed.click(Action.COPY)) return stop("Не удалось нажать «Скопировать ссылку»")
                    gap.acted(elapsedRealtime())
                    store.log("Нажато «Скопировать ссылку»")
                    step = Step.RETURN
                    deadline = elapsedRealtime() + 8000
                } else if (now >= deadline) return stop("Команда копирования не найдена")
                return schedule(350)
            }
            Step.RETURN -> {
                if (feed.screen == Screen.SURVEY && feed.windowId == windowId) return swipe(feed, s)
                if (feed.windowId != windowId || feed.canCopy || !feed.canShare || feed.screen != Screen.FEED) {
                    if (now >= deadline) return stop("Лента не вернулась после копирования")
                    return schedule(350)
                }
                return swipe(feed, s)
            }
            Step.SHARE -> {
                if (feed.screen == Screen.SURVEY) return swipe(feed, s)
                if (feed.obstructed) return stop("Неизвестное окно")
                if (!feed.canShare) {
                    if (now >= deadline) return stop("Кнопка «Поделиться» недоступна")
                    return schedule(300)
                }
                return share(feed)
            }
            Step.WATCH -> Unit
            Step.VERIFY, Step.SWIPING -> return
        }

        if (Rules.skipOnly(feed.screen)) return swipe(feed, s)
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
        gap.acted(elapsedRealtime())
        store.log("Нажато «Лайк»")
        step = Step.SHARE
        deadline = elapsedRealtime() + 6000
        schedule(350)
    }

    private fun share(feed: Feed) {
        if (!feed.click(Action.SHARE)) return stop("Кнопка «Поделиться» недоступна")
        gap.acted(elapsedRealtime())
        store.log("Нажато «Поделиться»")
        step = Step.MENU
        deadline = elapsedRealtime() + 8000
        schedule(350)
    }

    private fun swipe(feed: Feed, s: Session, retry: Boolean = false) {
        val b = feed.bounds
        if (b.isEmpty) return stop("Лента недоступна")
        if (feed.screen == Screen.LIVE && feed.groupPreview)
            store.log(if (retry) "Групповой LIVE • повтор свайпа" else "Групповой LIVE • свайп")
        val swipe = if (retry) gestureSent.copy(retry = true)
            else Swipe(feed.screen, feed.identity, video = feed.video)
        pageScrolled = false
        swipeHeight = b.height()
        val x = b.left + b.width() * swipe.x
        val path = Path().apply {
            moveTo(x, b.top + b.height() * Swipe.START)
            lineTo(x, b.top + b.height() * Swipe.END)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, Swipe.DURATION_MS)).build()
        step = Step.SWIPING
        gestureSent = swipe
        fun verify() {
            if (session !== s) return
            step = Step.VERIFY
            deadline = elapsedRealtime() + 3000
            schedule(Swipe.CHECK_DELAY_MS)
        }
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) = verify()
            override fun onCancelled(gestureDescription: GestureDescription) {
                if (session !== s) return
                if (!retry) verify() else stop("Жест отменён")
            }
        }, handler)
        if (accepted) {
            gap.acted(elapsedRealtime())
            schedule(3500)
        } else if (!retry) verify() else stop("Жест отклонён")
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
