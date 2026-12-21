package dev.progrev.app

enum class Screen { FEED, LIVE, ERROR, UNKNOWN }
enum class Action { LIKE, SHARE, COPY }

object Rules {
    private val like = Regex("^(лайк|нравится|поставить лайк|like|like video)([ ,.:·].*)?$")
    private val share = Regex("^(поделиться|share|share video)([ ,.:·].*)?$")
    private val failures = listOf("что-то пошло не так", "ошибка", "нет подключения", "повторить попытку",
        "нет интернета", "не удалось загрузить", "something went wrong", "network error", "try again",
        "no internet", "verify to continue", "подтвердите, что вы", "captcha")
    private val live = setOf("live", "прямой эфир", "в прямом эфире", "смотреть live", "watch live",
        "войти в эфир", "нажмите, чтобы смотреть live", "tap to watch live")
    private val navigation = setOf("рекомендации", "рекомендуем", "для вас", "for you", "главная", "home")
    private val excluded = setOf("изменить профиль", "войти", "log in",
        "настройки", "settings", "закрыть", "close", "отмена", "cancel")

    fun liked(label: String) = label.startsWith("убрать лайк") || label.startsWith("unlike") ||
        label.startsWith("отменить лайк") || label.startsWith("вы поставили лайк") ||
        label == "liked"

    fun button(label: String): Action? = when {
        like.matches(label) -> Action.LIKE
        share.matches(label) -> Action.SHARE
        label == "скопировать ссылку" || label == "copy link" -> Action.COPY
        else -> null
    }

    fun classify(labels: List<String>, liveBadge: Boolean, blocked: Boolean): Screen {
        if (labels.any { s -> failures.any { s.startsWith(it) } }) return Screen.ERROR
        if (blocked || labels.any { it in excluded })
            return Screen.UNKNOWN
        if (labels.none { it in navigation }) return Screen.UNKNOWN
        if (liveBadge) return Screen.LIVE
        val controls = labels.any { share.matches(it) } && labels.any { like.matches(it) || liked(it) }
        return if (controls) Screen.FEED else Screen.UNKNOWN
    }

    fun liveBadge(label: String, inHeader: Boolean) = label in live && !(inHeader && label == "live")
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
