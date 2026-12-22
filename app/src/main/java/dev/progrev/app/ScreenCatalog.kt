package dev.progrev.app

/** Labels are normalized by Rules. Match whole control labels or a punctuation-delimited state. */
object ScreenCatalog {
    private fun terms(vararg values: String) = values.toSet()
    private fun has(labels: List<String>, terms: Set<String>) = labels.any { matches(it, terms) }
    private fun matches(label: String, terms: Set<String>): Boolean {
        if (label in terms) return true
        for (i in label.indices) {
            if ((label[i] in ",.:!?" || label.startsWith(" ·", i)) && label.substring(0, i) in terms)
                return true
        }
        return false
    }

    private val navigation = terms("för dig", "sinulle", "für dich", "para ti", "pour toi", "para você",
        "首页", "推荐", "おすすめ")
    private val likes = terms("gilla", "tykkää", "gefällt mir", "me gusta", "jaime", "curtir",
        "点赞", "いいね")
    private val shares = terms("dela", "jaa", "teilen", "compartir", "partager", "compartilhar",
        "分享", "シェア")
    private val copies = terms("kopiera länk", "kopioi linkki", "link kopieren", "copiar enlace",
        "copier le lien", "copiar link", "复制链接", "リンクをコピー")
    private val favorites = terms("lägg till i favoriter", "lisää suosikkeihin", "zu favoriten hinzufügen",
        "añadir a favoritos", "ajouter aux favoris", "adicionar aos favoritos", "添加到收藏", "お気に入りに追加")
    private val alreadyLiked = terms("gillad", "ta bort gilla", "tykätty", "gefällt mir nicht mehr",
        "ya te gusta", "retirer jaime", "descurtir", "取消点赞")
    private val alreadySaved = terms("ta bort från favoriter", "poista suosikeista",
        "aus favoriten entfernen", "eliminar de favoritos", "retirer des favoris", "remover dos favoritos")
    private val live = terms("live nu", "direktsändning", "suora lähetys", "live nyt", "jetzt live",
        "en directo", "en vivo", "en direct", "ao vivo", "直播", "ライブ配信",
        "live broadcast", "live preview", "live-трансляция", "превью прямого эфира", "много гостей")
    private val photos = terms("foto-modus", "fotoläge", "kuvatila", "modo foto", "mode photo",
        "modo de foto", "图片模式", "フォトモード", "photo carousel", "carousel post",
        "пост с фотографиями", "карусель фотографий", "листайте фотографии", "swipe through photos")

    private val sponsored = terms("реклама", "спонсировано", "спонсорский контент", "платное партнёрство",
        "платное партнерство", "рекламный контент", "продвижение", "sponsored", "paid partnership",
        "promotional content", "advertisement", "gesponsert", "bezahlte partnerschaft",
        "sponsrad", "betalt partnerskap", "sponsoroitu", "maksettu kumppanuus",
        "patrocinado", "partenariat rémunéré", "publicité", "parceria paga", "广告", "広告")
    private val shopping = terms("купить сейчас", "перейти в магазин", "посмотреть товар", "tiktok shop",
        "shop now", "view product", "buy now", "add to cart", "добавить в корзину", "оформить заказ",
        "jetzt einkaufen", "handla nu", "osta nyt", "comprar ahora", "acheter maintenant")
    private val suggestions = terms("возможно, вы знакомы", "люди, которых вы можете знать",
        "рекомендуемые аккаунты", "предлагаемые аккаунты", "people you may know", "suggested accounts",
        "accounts you may like", "vorgeschlagene konten", "personer du kanske känner",
        "ehdotetut tilit", "personas que quizá conozcas", "comptes suggérés")
    private val story = terms("смотреть историю", "посмотреть историю", "ответить на историю",
        "watch story", "view story", "reply to story", "visa story", "katso tarina", "story ansehen",
        "ver historia", "voir la story", "故事", "ストーリーを見る")
    private val unavailable = terms("видео недоступно", "это видео недоступно", "публикация недоступна",
        "видео удалено", "контент недоступен", "видео больше недоступно",
        "video unavailable", "this video is unavailable", "post unavailable", "this post is unavailable",
        "this video has been removed", "video not available", "video nicht verfügbar",
        "videon är inte tillgänglig", "video ei ole saatavilla", "video no disponible", "vidéo indisponible")
    private val sensitive = terms("деликатный контент", "предупреждение о содержании",
        "предупреждение о контенте", "это видео может содержать чувствительный контент",
        "это видео может вас расстроить", "sensitive content", "content warning",
        "this video may be disturbing", "this content may be sensitive",
        "graphic content", "sensible inhalte", "känsligt innehåll", "arkaluonteinen sisältö",
        "contenido sensible", "contenu sensible")
    private val poll = terms("опрос", "голосование", "оцените видео", "ваше мнение важно",
        "survey", "poll", "rate this video", "how was your experience", "tell us what you think",
        "feedback survey", "umfrage", "enkät", "kysely", "encuesta", "sondage")
    private val submit = terms("отправить", "голосовать", "подтвердить ответ", "submit", "send", "vote",
        "absenden", "skicka", "rösta", "lähetä", "äänestä", "enviar", "envoyer", "voter")
    private val pollChoices = terms("да", "нет", "не знаю", "в некоторой степени", "согласен", "не согласен",
        "yes", "no", "not sure", "somewhat", "agree", "disagree", "ja", "nej", "kyllä", "ei",
        "oui", "non", "sí", "nein")

    private val network = terms("нет сети", "нет подключения", "нет подключения к интернету",
        "нет интернет-соединения", "нет интернета", "не удалось загрузить", "ошибка сети", "сервер недоступен", "ошибка сервера",
        "проверьте подключение к интернету", "no network connection", "no internet connection",
        "no internet", "network error", "connection lost", "couldn't load", "couldnt load", "server error",
        "failed to load", "check your internet connection", "keine internetverbindung", "netzwerkfehler",
        "ingen internetanslutning", "nätverksfel", "ei internetyhteyttä", "verkkovirhe",
        "sin conexión a internet", "pas de connexion internet", "sem conexão com a internet")
    private val loading = terms("загрузка", "загрузка…", "загрузка...", "подождите", "loading", "loading…",
        "loading...", "please wait", "wird geladen", "läser in", "ladataan", "cargando", "chargement")
    private val retry = terms("повторить попытку", "попробовать снова", "повторить", "retry", "try again",
        "erneut versuchen", "försök igen", "yritä uudelleen", "reintentar", "réessayer")

    private val account = terms("ваш аккаунт заблокирован", "аккаунт заблокирован", "аккаунт временно заблокирован",
        "доступ к аккаунту ограничен", "действие запрещено", "действие временно недоступно",
        "службы недоступны в вашем регионе", "ваша учетная запись ограничена", "ваш аккаунт временно ограничен", "ограничение действий",
        "your account is temporarily suspended", "your account has been banned", "account suspended",
        "account restricted", "action blocked", "feature temporarily unavailable",
        "services not available in your country or region", "try again in 24 hours",
        "konto gesperrt", "kontot är avstängt", "tili on jäädytetty", "cuenta suspendida")
    private val verification = terms("подтвердите возраст", "подтвердите дату рождения", "укажите дату рождения",
        "введите код подтверждения", "проверка безопасности", "подтвердите личность", "подтвердите номер телефона",
        "введите пароль", "введите код доступа", "двухэтапная проверка", "слишком много попыток входа",
        "verify your age", "confirm your age", "confirm your date of birth", "verify your identity",
        "security verification", "enter verification code", "enter your password", "enter your passcode",
        "two-step verification", "two-factor authentication", "too many login attempts", "verify that you are human", "slide to verify", "подтвердите, что вы не робот",
        "bekräfta din ålder", "vahvista ikäsi", "bestätige dein alter", "verifica tu edad")
    private val wellbeing = terms("достигнут лимит экранного времени", "лимит экранного времени",
        "время сделать перерыв", "пора сделать перерыв", "напоминание о сне", "пора спать",
        "семейные настройки", "экранное время истекло", "screen time limit", "daily screen time",
        "time to take a break", "screen time break", "sleep reminder", "ready to close tiktok",
        "family pairing", "time away", "bildschirmzeit", "skärmtidsgräns", "ruutuaikaraja")
    private val permission = terms("разрешить доступ к контактам", "разрешить доступ к камере",
        "разрешить доступ к микрофону", "разрешить доступ к местоположению",
        "разрешить доступ к фото и видео", "разрешить приложению отправлять уведомления",
        "allow access to contacts", "allow access to camera", "allow access to microphone",
        "allow access to location", "allow access to photos", "allow tiktok to send notifications",
        "accept the terms of service", "terms of service", "условия использования",
        "принять условия использования", "обновление обязательно", "update required",
        "введите платежные данные", "confirm purchase", "payment required")
    private val optional = terms("синхронизировать контакты", "синхронизируйте контакты",
        "синхронизация контактов", "найдите друзей", "включите уведомления", "включить уведомления",
        "оцените приложение", "добавьте tiktok на главный экран",
        "sync your contacts", "sync contacts", "find your friends", "turn on notifications",
        "enable notifications", "rate tiktok", "rate this app", "add tiktok to home screen",
        "kontakter synchronisieren", "synkronisera kontakter", "ota ilmoitukset käyttöön")
    private val decline = terms("не сейчас", "позже", "нет, спасибо", "пропустить",
        "not now", "maybe later", "no thanks", "no, thanks", "skip",
        "nicht jetzt", "später", "inte nu", "senare", "ei nyt", "myöhemmin",
        "ahora no", "más tarde", "pas maintenant", "plus tard")

    fun isNav(label: String) = matches(label, navigation)
    fun isLiked(label: String) = matches(label, alreadyLiked)
    fun isSaved(label: String) = matches(label, alreadySaved)
    fun isLive(label: String) = matches(label, live)
    fun isPhoto(label: String) = matches(label, photos)
    private fun controlName(label: String) = when {
        label.endsWith(", кнопка") -> label.removeSuffix(", кнопка")
        label.endsWith(", button") -> label.removeSuffix(", button")
        else -> label
    }

    fun action(label: String): Action? = when {
        matches(label, likes) -> Action.LIKE
        matches(label, shares) -> Action.SHARE
        matches(label, copies) -> Action.COPY
        matches(label, favorites) -> Action.SAVE
        controlName(label) in decline -> Action.DISMISS
        controlName(label) in retry -> Action.RETRY
        else -> null
    }

    fun card(labels: List<String>): String? = when {
        has(labels, sponsored) -> "Реклама"
        has(labels, shopping) -> "Товар"
        has(labels, suggestions) -> "Рекомендации аккаунтов"
        has(labels, story) -> "История"
        has(labels, unavailable) -> "Недоступная публикация"
        has(labels, sensitive) -> "Предупреждение о содержании"
        else -> null
    }
    fun survey(labels: List<String>) = has(labels, poll) && has(labels, submit) &&
        (labels.count { matches(it, pollChoices) } >= 2 || labels.any { it == "голосовать" || it == "vote" })
    fun manual(labels: List<String>): String? = when {
        has(labels, account) -> "Ограничение аккаунта или сервиса"
        has(labels, verification) -> "Проверка аккаунта или возраста"
        has(labels, wellbeing) -> "Напоминание или лимит экранного времени"
        has(labels, permission) -> "Разрешение, согласие, обновление или оплата"
        else -> null
    }
    fun transient(labels: List<String>) = has(labels, network) || has(labels, loading)
    fun networkError(labels: List<String>) = has(labels, network)
    fun optionalPrompt(labels: List<String>) = has(labels, optional) && labels.any { controlName(it) in decline }

    private val photoRatio = Regex("^(\\d{1,2})\\s*/\\s*(\\d{1,2})$")
    fun photoCounter(label: String, mediaCorner: Boolean): Boolean {
        if (!mediaCorner) return false
        val match = photoRatio.matchEntire(label) ?: return false
        val (current, total) = match.destructured
        return total.toInt() in 2..99 && current.toInt() in 1..total.toInt()
    }
    fun systemPermissionPackage(pkg: String) = pkg in setOf("com.android.permissioncontroller",
        "com.google.android.permissioncontroller", "com.android.packageinstaller",
        "com.google.android.packageinstaller", "com.coloros.safecenter", "com.oplus.securitypermission")
    const val maxMinutes = 720
    fun sessionMinutes(value: Int) = value.coerceIn(1, maxMinutes)
}
