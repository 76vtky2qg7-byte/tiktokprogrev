package dev.progrev.app

import kotlin.random.Random

enum class Screen { FEED, PHOTO, LIVE, SURVEY, SKIP, PROMPT, WAIT, HOLD, LIMIT, ERROR, UNKNOWN }
enum class Action { LIKE, SHARE, COPY, SAVE, DISMISS, RETRY }
enum class AfterLike(val save: Boolean, val copy: Boolean) {
    COPY(false, true), SAVE(true, false), BOTH(true, true)
}
enum class WindowChoice { ACTIVE, FOCUSED, WAIT, STOP }

object Rules {
    private val whitespace = Regex("[\\s\\p{Z}]+")
    private val quotes = Regex("[«»„“”\"‘’']")
    private val like = Regex("^(лайк|нравится|мне нравится|поставить лайк|оценить видео|поставить (отметку )?нравится|отметить как понравившееся|like|like video|like this video)([ ,.:·].*)?$")
    private val unlike = Regex("^(убрать (лайк|отметку нравится)|снять лайк|убрать отметку мне нравится|снять отметку нравится|отменить (лайк|отметку нравится)|вы поставили лайк|unlike|liked)([ ,.:·].*)?$")
    private val share = Regex("^(поделиться( видео)?|share( video)?)([,.:·].*| (кнопка|button)( .*)?)?$")
    private val nav = Regex("^(рекомендации|рекомендуем|для вас|for you|главная|home)([,.:·].*| (вкладка|выбрано|выбрана|tab|selected|кнопка|button)( .*)?)?$")
    private val comments = Regex("^(комментарии|прочитать или оставить комментарии|открыть комментарии|просмотреть комментарии|читать или добавлять комментарии|комментировать|read or add comments|comments|view comments)([ ,.:·].*)?$")
    private val copy = Regex("^(скопировать ссылку|копировать ссылку|copy link|ссылка|link)(,? (кнопка|button))?$")

    private val save = Regex("^(добавить в избранное|добавить видео в избранное|add to favorites|add video to favorites|favorite video|bookmark video)([ ,.:·].*)?$")
    private val saved = Regex("^(удалить из избранного|убрать из избранного|в избранном|добавлено в избранное|remove from favorites|remove video from favorites|added to favorites|video favorited|remove bookmark|bookmarked)([ ,.:·].*)?$")

    fun saved(label: String) = saved.matches(label) || ScreenCatalog.isSaved(label)
    fun rateLimited(labels: List<String>) = labels.any {
        (it.contains("слишком быстро") && (it.contains("нажимаете") || it.contains("действия"))) ||
            it.contains("tapping too fast") || it.contains("liking too fast") || it.contains("following too fast") ||
            it.contains("commenting too fast") || it.contains("too many attempts") ||
            (it.startsWith("вы слишком часто") && (it.contains("лайк") || it.contains("нажимаете"))) ||
            it.contains("слишком много попыток") || it.contains("youre going too fast") || it.contains("you're going too fast")
    }
    fun afterLike(randomActions: Boolean, random: Random = Random.Default) =
        if (randomActions) AfterLike.entries.random(random) else AfterLike.COPY

    fun shareWindow(feedId: Int, activeId: Int, focusedId: Int, focusedPackage: String?,
                    target: String, opening: Boolean): WindowChoice = when {
        focusedPackage == null -> WindowChoice.WAIT
        focusedPackage != target -> WindowChoice.STOP
        !opening -> WindowChoice.WAIT
        activeId == feedId && focusedId != feedId -> WindowChoice.FOCUSED
        focusedId == feedId && activeId != feedId -> WindowChoice.ACTIVE
        else -> WindowChoice.WAIT
    }

    fun normalize(text: CharSequence): String {
        val label = whitespace.replace(quotes.replace(text.take(240), ""), " ").trim().lowercase()
        return label.removePrefix("кнопка, ").removePrefix("кнопка ").removePrefix("button, ")
            .removePrefix("button ").removePrefix("вкладка, ").removePrefix("вкладка ")
            .removePrefix("выбрано, ").removePrefix("выбрана, ").removePrefix("selected, ")
    }

    private val failures = listOf("что-то пошло не так", "ошибка", "нет подключения", "повторить попытку",
        "нет интернета", "не удалось загрузить", "something went wrong", "network error", "try again",
        "no internet", "verify to continue", "подтвердите, что вы", "captcha")
    private val live = setOf("live", "прямой эфир", "в прямом эфире", "сейчас в эфире", "live now", "смотреть live", "watch live",
        "войти в эфир", "нажмите, чтобы смотреть live", "tap to watch live",
        "смотреть прямой эфир", "смотреть трансляцию", "смотреть эфир", "смотреть трансляцию live",
        "нажмите, чтобы посмотреть live", "нажмите, чтобы посмотреть прямой эфир",
        "нажмите, чтобы смотреть прямой эфир", "нажмите, чтобы войти в эфир",
        "tap to enter live", "watch live now", "join live")
    private val photo = Regex("^(фото(графии|графия|пост)?|режим фото|фотопубликация|слайд-шоу|photo( mode| post| slideshow| carousel)?|photos|image carousel|slideshow)(,? (кнопка|button))?$")
    private val photoPosition = Regex("^(фото(графия)?|изображение|слайд|photo|image|slide)[ ,.:]+\\d+\\s*(из|of|/)\\s*\\d+([ ,.:].*)?$")
    private val excluded = setOf("изменить профиль", "войти", "log in",
        "настройки", "settings", "закрыть", "close", "отмена", "cancel")

    fun loginRequired(labels: List<String>) = labels.any {
        it == "log in to tiktok" || it == "войти в tiktok" || it == "вход в tiktok" ||
            it == "войдите в tiktok" || it == "sign up for tiktok" || it == "регистрация в tiktok"
    }

    fun liked(label: String) = previewLabel(label, "video liked") || previewLabel(label, "вам понравилось это видео") ||
        unlike.matches(label) || ScreenCatalog.isLiked(label)
    fun isNavigation(label: String) = nav.matches(label) || ScreenCatalog.isNav(label)
    fun isComments(label: String) = comments.matches(label)
    fun isBlocked(labels: List<String>) = labels.any { it in excluded }

    fun button(label: String): Action? = when {
        like.matches(label) -> Action.LIKE
        share.matches(label) -> Action.SHARE
        copy.matches(label) -> Action.COPY
        save.matches(label) -> Action.SAVE
        else -> ScreenCatalog.action(label)
    }

    fun isSurvey(labels: List<String>): Boolean {
        val send = labels.any { it == "отправить" || it == "submit" || it == "send" }
        val yes = labels.any { it == "да" || it == "yes" }
        val no = labels.any { it == "нет" || it == "no" }
        val partial = labels.any { it == "в некоторой степени" || it == "somewhat" || it == "to some extent" }
        val unsure = labels.any { it == "не знаю" || it == "not sure" || it == "i dont know" || it == "i don't know" }
        val question = labels.any { it.contains("это видео слишком похоже на рекламу") ||
            it.contains("does this video feel too much like an ad") ||
            it.contains("does this video look too much like an ad") ||
            it.contains("is this video too much like an ad") }
        return (send && yes && no && (question || (partial && unsure))) || ScreenCatalog.survey(labels)
    }

    private fun previewLabel(label: String, prefix: String): Boolean =
        label == prefix || label.startsWith("$prefix,") || label.startsWith("$prefix.") ||
            label.startsWith("$prefix:") || label.startsWith("$prefix ·")

    fun groupLive(labels: List<String>): Boolean {
        val preview = labels.any { label ->
            listOf("нажмите для просмотра", "tap to watch", "tap to view", "tap to join").any { previewLabel(label, it) }
        }
        val host = labels.any { previewLabel(it, "ведущий") || previewLabel(it, "host") }
        val invite = labels.any { previewLabel(it, "запросить") || previewLabel(it, "invite") }
        val liveStatus = labels.any { label -> listOf("сейчас в эфире", "в прямом эфире", "live now").any { previewLabel(label, it) } }
        return (preview && (liveStatus || host || invite)) || (host && invite)
    }

    fun longSkip(screen: Screen) = screen == Screen.PHOTO || screen == Screen.SURVEY || screen == Screen.LIVE || screen == Screen.SKIP
    fun skipOnly(screen: Screen) = longSkip(screen)

    fun classify(labels: List<String>, liveBadge: Boolean, blocked: Boolean, actionGroup: Boolean = false,
                 knownFeedWindow: Boolean = false, photoBadge: Boolean = false): Screen {
        if (ScreenCatalog.manual(labels) != null) return Screen.HOLD
        if (rateLimited(labels)) return Screen.LIMIT
        if (labels.any { it.startsWith("captcha") || it.startsWith("verify to continue") ||
                it.startsWith("подтвердите, что вы") }) return Screen.ERROR
        if (loginRequired(labels)) return Screen.UNKNOWN
        if (ScreenCatalog.transient(labels)) return Screen.WAIT
        if (labels.any { s -> failures.any { s.startsWith(it) } }) return Screen.ERROR
        val navigation = labels.any(::isNavigation)
        val inFeed = navigation || actionGroup || knownFeedWindow
        if (ScreenCatalog.optionalPrompt(labels) && (inFeed || blocked)) return Screen.PROMPT
        if (blocked || isBlocked(labels)) return Screen.UNKNOWN
        if (isSurvey(labels)) return if (navigation || knownFeedWindow) Screen.SURVEY else Screen.UNKNOWN
        if (liveBadge || groupLive(labels) || labels.any(ScreenCatalog::isLive)) return if (inFeed) Screen.LIVE else Screen.UNKNOWN
        if (photoBadge || labels.any(ScreenCatalog::isPhoto)) return if (inFeed) Screen.PHOTO else Screen.UNKNOWN
        if (ScreenCatalog.card(labels) != null) return if (inFeed) Screen.SKIP else Screen.UNKNOWN
        if (!navigation && !actionGroup) return Screen.UNKNOWN
        val controls = labels.any { button(it) == Action.SHARE } && labels.any { button(it) == Action.LIKE || liked(it) }
        return if (controls) Screen.FEED else Screen.UNKNOWN
    }

    fun photoBadge(label: String, outsideContent: Boolean): Boolean =
        photoPosition.matches(label) || ScreenCatalog.isPhoto(label) || (!outsideContent && photo.matches(label)) ||
            label in setOf("режим фото", "фотопубликация", "photo mode", "photo post", "photo slideshow", "photo carousel", "image carousel")

    data class SwipeSpec(val start: Float, val end: Float, val duration: Long, val x: Float = .5f)
    fun swipeSpec(screen: Screen, retry: Int = 0) = if (longSkip(screen))
        SwipeSpec(.85f, .13f, 500L, when (retry) { 1 -> .60f; 2 -> .25f; else -> .38f })
        else SwipeSpec(.77f, .34f, 300L)

    fun liveBadge(label: String, inHeader: Boolean): Boolean {
        if (ScreenCatalog.isLive(label)) return true
        val name = live.firstOrNull { previewLabel(label, it) } ?: return false
        return !(inHeader && name == "live")
    }
}

class ActionPacer(private val random: Random = Random.Default) {
    private var nextAction = 0L
    private var restUntil = 0L

    fun waitTime(now: Long) = (nextAction - now).coerceAtLeast(0L)
    fun restTime(now: Long) = (restUntil - now).coerceAtLeast(0L)

    fun acted(now: Long) {
        nextAction = maxOf(restUntil, now + random.nextLong(1000L, 2501L))
    }

    fun warned(now: Long): Boolean {
        if (restTime(now) > 0) return false
        restUntil = now + 30000L
        nextAction = maxOf(nextAction, restUntil)
        return true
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
    fun moved(from: Screen, previous: String, current: String): Boolean {
        if (previous == current || current.isBlank()) return false
        if (from == Screen.FEED) viewed++
        return true
    }
}
