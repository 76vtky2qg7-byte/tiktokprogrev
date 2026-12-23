package dev.progrev.app

enum class Screen { FEED, PHOTO, LIVE, SURVEY, ERROR, UNKNOWN }
enum class Action { LIKE, SHARE, COPY }

enum class WindowDecision { READY, WAIT, STOP }

object Rules {

    private val whitespace = Regex("[\\s\\p{Z}]+")
    private val quotes = Regex("[«»„“”\"‘’]")
    private val like = Regex("^(лайк|нравится|мне нравится|поставить лайк|оценить видео|поставить (отметку )?нравится|отметить как понравившееся|like|like video|like this video)([ ,.:·].*)?$")
    private val unlike = Regex("^(убрать (лайк|отметку нравится)|снять лайк|убрать отметку мне нравится|снять отметку нравится|отменить (лайк|отметку нравится)|вы поставили лайк|unlike|liked)([ ,.:·].*)?$")
    private val share = Regex("^(поделиться( видео)?|share( video)?)([,.:·].*| (кнопка|button)( .*)?)?$")
    private val nav = Regex("^(рекомендации|рекомендуем|для вас|for you|главная|home)([,.:·].*| (вкладка|выбрано|выбрана|tab|selected|кнопка|button)( .*)?)?$")
    private val comments = Regex("^(комментарии|прочитать или оставить комментарии|открыть комментарии|просмотреть комментарии|читать или добавлять комментарии|комментировать|read or add comments|comments|view comments)([ ,.:·].*)?$")
    private val copy = Regex("^(скопировать ссылку|копировать ссылку|copy link|ссылка|link)(,? (кнопка|button))?$")

    fun normalize(text: CharSequence): String {
        val label = whitespace.replace(quotes.replace(text.take(240), ""), " ").trim().lowercase()
        return label.removePrefix("кнопка, ").removePrefix("кнопка ").removePrefix("button, ")
            .removePrefix("button ").removePrefix("вкладка, ").removePrefix("вкладка ")
            .removePrefix("выбрано, ").removePrefix("выбрана, ").removePrefix("selected, ")
    }

    private val failures = listOf("что-то пошло не так", "ошибка", "нет подключения", "повторить попытку",
        "нет интернета", "не удалось загрузить", "something went wrong", "network error", "try again",
        "no internet")
    private val checks = listOf("verify to continue", "подтвердите, что вы", "captcha")
    private val fast = listOf("нажимаете слишком быстро", "нажимаете слишком часто", "не нажимайте так быстро",
        "слишком быстро нажимаете", "tapping too fast", "tapping too quickly", "you're going too fast", "youre going too fast")
    // Предупреждение TikTok о частоте действий: сеанс нужно остановить.
    fun tooFast(label: String) = label.length <= 120 && fast.any { it in label }

    private val live = setOf("live", "прямой эфир", "в прямом эфире", "сейчас в эфире", "live now", "смотреть live", "watch live",
        "войти в эфир", "нажмите, чтобы смотреть live", "tap to watch live",
        "смотреть прямой эфир", "смотреть трансляцию", "смотреть эфир", "смотреть трансляцию live",
        "нажмите, чтобы посмотреть live", "нажмите, чтобы посмотреть прямой эфир",
        "нажмите, чтобы смотреть прямой эфир", "нажмите, чтобы войти в эфир",
        "tap to enter live", "watch live now", "join live")
    private val photo = Regex("(фото(графии|графия)?|картинк[аи]|изображени[ея]|photos?|images?)(,? (кнопка|button))?")
    private val photoMode = Regex("(режим фото|фотопост|фотопубликация|слайд-шоу|карусель фото|photo (mode|post|slideshow|carousel)|image carousel|slideshow)(,? (кнопка|button))?")
    private val photoPosition = Regex("(фото(графия)?|картинка|изображение|слайд|photo|image|slide)[ ,.:]+\\d+\\s*(из|of|/)\\s*\\d+([ ,.:].*)?")
    private val counter = Regex("([1-9]\\d?)\\s*(?:из|of|/)\\s*([1-9]\\d?)")
    private val excluded = setOf("изменить профиль", "войти", "log in",
        "настройки", "settings", "закрыть", "close", "отмена", "cancel")

    fun loginRequired(labels: List<String>) = labels.any {
        it == "log in to tiktok" || it == "войти в tiktok" || it == "вход в tiktok" ||
            it == "войдите в tiktok" || it == "sign up for tiktok" || it == "регистрация в tiktok"
    }

    fun liked(label: String) = label == "video liked" || label == "вам понравилось это видео" ||
        unlike.matches(label)
    fun isNavigation(label: String) = nav.matches(label)
    fun isComments(label: String) = comments.matches(label)
    fun isBlocked(labels: List<String>) = labels.any { it in excluded }

    fun button(label: String): Action? = when {
        like.matches(label) -> Action.LIKE
        share.matches(label) -> Action.SHARE
        copy.matches(label) -> Action.COPY
        else -> null
    }

    fun isSurvey(labels: List<String>): Boolean {
        val send = labels.any { it == "отправить" || it == "submit" || it == "send" }
        val yes = labels.any { it == "да" || it == "yes" }
        val no = labels.any { it == "нет" || it == "no" }
        val partial = labels.any { it == "в некоторой степени" || it == "somewhat" || it == "to some extent" }
        val unsure = labels.any { it == "не знаю" || it == "not sure" || it == "i don't know" }
        val question = labels.any { it.contains("это видео слишком похоже на рекламу") ||
            it.contains("does this video feel too much like an ad") ||
            it.contains("does this video look too much like an ad") ||
            it.contains("is this video too much like an ad") }
        return send && yes && no && (question || (partial && unsure))
    }

    private fun marker(label: String, prefix: String): Boolean =
        label == prefix || label.startsWith("$prefix,") || label.startsWith("$prefix.") ||
            label.startsWith("$prefix:") || label.startsWith("$prefix ·")

    private val livePrompts = setOf("задайте любой вопрос", "задайте вопрос", "ask anything", "ask a question",
        "добавить комментарий", "напишите комментарий", "add comment", "add a comment")

    fun livePrompt(text: String) = text.removePrefix("service+").trimStart(' ', ':', '·')
        .trimEnd('!', '.', '…', ' ') in livePrompts

    fun previewField(focused: Boolean, showingHint: Boolean, text: String) =
        !focused && (showingHint || text.isBlank() || livePrompt(text))

    // Some clients expose captions but give every cell the same bounds.
    fun groupPreviewLabels(labels: List<String>): Boolean =
        labels.any { marker(it, "нажмите для просмотра") || marker(it, "tap to watch") } &&
        labels.any { marker(it, "сейчас в эфире") || marker(it, "live now") } &&
        labels.any { marker(it, "ведущий") || marker(it, "host") } &&
        labels.any { marker(it.trimStart('+', '＋', ' '), "запросить") || marker(it, "request") }

    fun groupLive(labels: List<String>): Boolean {
        val preview = labels.any { marker(it, "нажмите для просмотра") || marker(it, "tap to watch") ||
            marker(it, "нажмите для просмотра live") || marker(it, "tap to watch live") }
        val host = labels.any { marker(it, "ведущий") || marker(it, "host") }
        val request = labels.any { marker(it, "запросить") || marker(it, "request") }
        val status = labels.any { marker(it, "сейчас в эфире") || marker(it, "live now") }
        return (preview && (host || request || status)) || (host && request) ||
            (preview && labels.any(::livePrompt))
    }

    fun skipOnly(screen: Screen) = screen == Screen.PHOTO || screen == Screen.SURVEY || screen == Screen.LIVE

    fun allowPhotoWithField(screen: Screen, known: Boolean, actions: Boolean, navigation: Boolean, menu: Boolean) =
        screen == Screen.PHOTO && known && actions && navigation && !menu

    fun classify(labels: List<String>, liveBadge: Boolean, blocked: Boolean, actionGroup: Boolean = false,
                 knownFeedWindow: Boolean = false, photoBadge: Boolean = false): Screen {
        val controls = labels.any { share.matches(it) } && labels.any { like.matches(it) || liked(it) }
        // Длинная подпись рядом с кнопками ролика — это описание, а не сообщение об ошибке.
        if (labels.any { s -> checks.any { s.startsWith(it) } ||
                (failures.any { s.startsWith(it) } && !(controls && s.length > 40)) }) return Screen.ERROR
        if (blocked || isBlocked(labels) || loginRequired(labels)) return Screen.UNKNOWN
        val navigation = labels.any(::isNavigation)
        if (isSurvey(labels)) return if (navigation || knownFeedWindow) Screen.SURVEY else Screen.UNKNOWN
        if (liveBadge || groupLive(labels)) return if (navigation || actionGroup || knownFeedWindow) Screen.LIVE else Screen.UNKNOWN
        if (photoBadge) return if (navigation || actionGroup || knownFeedWindow) Screen.PHOTO else Screen.UNKNOWN
        if (!navigation && !actionGroup) return Screen.UNKNOWN
        return if (controls) Screen.FEED else Screen.UNKNOWN
    }

    fun photoBadge(label: String, outsideContent: Boolean, counterArea: Boolean = false): Boolean {
        if (photoMode.matches(label) || photoPosition.matches(label) ||
            (!outsideContent && photo.matches(label))) return true
        if (!counterArea) return false
        val (index, total) = counter.matchEntire(label)?.destructured ?: return false
        return total.toInt() >= 2 && index.toInt() <= total.toInt()
    }

    fun liveBadge(label: String, inHeader: Boolean): Boolean {
        val name = live.firstOrNull { marker(label, it) } ?: return false
        return !(inHeader && name == "live")
    }
}

// Positions are fractions of the active feed window. A cell may expose its
// plus and caption separately, as one button, or only as a caption.
class LiveGrid {
    private data class Point(val x: Float, val y: Float)
    private val requests = mutableSetOf<Point>()
    private val pluses = mutableSetOf<Point>()
    private var preview = false
    private var status = false

    fun add(label: String, x: Float, y: Float) {
        if (x !in 0f..1f || y !in 0.12f..0.94f) return
        if (label.contains("нажмите для просмотра") || label.contains("tap to watch")) preview = true
        if (label.contains("сейчас в эфире") || label.contains("live now")) status = true
        if (y > .78f) return
        if (label in plusLabels) pluses.add(Point(x, y))
        val button = request.matchEntire(label) ?: return
        val p = Point(x, y)
        requests.add(p)
        if (button.groupValues[1].isNotEmpty()) pluses.add(p)
    }

    fun matches(): Boolean {
        if (!preview && !status) return false
        val row = requests.any { a -> requests.any { b ->
            kotlin.math.abs(a.y - b.y) <= .045f && kotlin.math.abs(a.x - b.x) >= .14f
        } }
        val paired = requests.any { cell -> pluses.any { plus ->
            kotlin.math.abs(cell.x - plus.x) <= .075f && cell.y - plus.y in -0.01f..0.12f
        } }
        return (row && paired) || (preview && status && (row || paired))
    }

    companion object {
        private val plusLabels = setOf("+", "＋", "➕", "плюс", "plus")
        private val request = Regex("([+＋➕]|плюс|plus)?[ ,:·]*(?:запросить|request)(?:[ ,:·]+(?:кнопка|button))?")
    }
}

data class VideoState(val liked: Boolean, val comments: String?, val shares: String?) {
    fun changedTo(next: VideoState): Boolean {
        // A delayed like on the old video is not a transition.
        if (liked && !next.liked) return true
        return comments != null && next.comments != null && comments != next.comments &&
            shares != null && next.shares != null && shares != next.shares
    }
}

data class Swipe(val source: Screen, val identity: String, val retry: Boolean = false,
                 val video: VideoState? = null) {
    val x get() = if (retry) .42f else .50f

    fun canRetry(screen: Screen, label: String) =
        !retry && screen == source && label.isNotBlank() && label == identity

    companion object {
        const val START = .86f
        const val END = .13f
        const val DURATION_MS = 500L
        const val CHECK_DELAY_MS = 300L
    }
}

class ActionGap {
    private var nextAt = 0L
    fun waitTime(now: Long) = (nextAt - now).coerceAtLeast(0L)
    fun acted(now: Long) { nextAt = now + 1000L }
}

class FocusGrace {
    private var since: Long? = null
    private var foreignSince: Long? = null
    val holding get() = since != null
    fun blocked(now: Long, foreignApp: Boolean): WindowDecision {
        val started = since ?: now.also { since = it }
        if (foreignApp) {
            val foreign = foreignSince ?: now.also { foreignSince = it }
            if (now - foreign >= 2000L) return WindowDecision.STOP
        } else foreignSince = null
        return if (now - started >= 12000L) WindowDecision.STOP else WindowDecision.WAIT
    }
    fun ready(now: Long): Long {
        val duration = since?.let { now - it } ?: 0L
        since = null
        foreignSince = null
        return duration
    }
}

class Session(val length: Long) {
    var remaining = length
        private set
    var viewed = 0
        private set
    var paused = false
    private var last = 0L
    fun advance(now: Long) {
        if (!paused && last != 0L) remaining = (remaining - (now - last)).coerceAtLeast(0)
        last = now
    }
    fun moved(from: Screen, previous: String, current: String, videoChanged: Boolean = false): Boolean {
        if (current.isBlank() || (previous == current && !(from == Screen.FEED && videoChanged))) return false
        if (from == Screen.FEED) viewed++
        return true
    }
}
