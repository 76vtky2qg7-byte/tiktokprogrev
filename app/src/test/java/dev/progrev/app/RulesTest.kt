package dev.progrev.app

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class RulesTest {
    private val feed = listOf("рекомендации", "лайк", "поделиться")
    private fun classify(extra: String = "", live: Boolean = false, blocked: Boolean = false) =
        Rules.classify(feed + extra, live, blocked)

    @Test fun loginIsNotAFeed() {
        assertTrue(Rules.loginRequired(listOf("log in to tiktok", "use phone / email / username")))
        assertTrue(Rules.loginRequired(listOf("вход в tiktok")))
        assertEquals(Screen.UNKNOWN, classify("log in to tiktok"))
        assertFalse(Rules.loginRequired(listOf("home", "for you")))
    }

    @Test fun richRussianLabels() {
        val labels = listOf("Рекомендации, вкладка 2 из 2", "Поставить отметку «Нравится»", "Поделиться видео")
            .map(Rules::normalize)
        assertEquals(Screen.FEED, Rules.classify(labels, false, false))
        assertTrue(Rules.liked(Rules.normalize("Убрать отметку «Нравится», кнопка")))
        assertEquals(Action.COPY, Rules.button(Rules.normalize("Копировать ссылку, кнопка")))
    }
    @Test fun likedStatusKeepsSameFeed() {
        for ((like, status, comments) in listOf(
            Triple("Like video. 87.5K likes", "Video liked", "Read or add comments. 713 comments"),
            Triple("Поставить лайк. Число лайков: 87,5 тыс.", "Вам понравилось это видео",
                "Прочитать или оставить комментарии. Число комментариев: 713")
        )) {
            val before = listOf("Рекомендации", "Поделиться видео", comments, like).map(Rules::normalize)
            val after = before.dropLast(1) + Rules.normalize(status)
            assertTrue(Rules.isComments(before[2]))
            assertEquals(Action.LIKE, Rules.button(before.last()))
            assertTrue(Rules.liked(after.last()))
            assertNull(Rules.button(after.last()))
            assertEquals(Screen.FEED, Rules.classify(before, false, false))
            assertEquals(Screen.FEED, Rules.classify(after, false, false))
        }
        assertFalse(Rules.liked("вы убрали лайк с этого видео"))
        assertFalse(Rules.liked("video unliked"))
    }

    @Test fun officialFeedControls() {
        val labels = listOf("Home", "For You", "Like video. 171.0K likes",
            "Read or add comments. 192 comments", "Share video. 783 shares").map(Rules::normalize)
        assertEquals(Screen.FEED, Rules.classify(labels, false, false))
        assertEquals(Action.LIKE, Rules.button(labels[2]))
        assertTrue(Rules.isComments(labels[3]))
        assertEquals(Action.SHARE, Rules.button(labels[4]))
    }
    @Test fun combinedEnglishLabels() {
        val labels = listOf("Selected, For You, tab", "Button, Like video", "Share, 28 shares").map(Rules::normalize)
        assertEquals(Screen.FEED, Rules.classify(labels, false, false))
    }
    @Test fun noTabsNeedsSeparateActionGroup() {
        val labels = listOf("нравится", "поделиться", "комментарии")
        assertEquals(Screen.UNKNOWN, Rules.classify(labels, false, false))
        assertEquals(Screen.FEED, Rules.classify(labels, false, false, actionGroup = true))
        assertEquals(Screen.UNKNOWN, Rules.classify(labels, false, true, actionGroup = true))
    }
    @Test fun russian() = assertEquals(Screen.FEED, classify())
    @Test fun english() = assertEquals(Screen.FEED, Rules.classify(listOf("for you", "like, 12", "share"), false, false))
    @Test fun notEnoughEvidence() = assertEquals(Screen.UNKNOWN, Rules.classify(listOf("лайк", "поделиться"), false, false))
    @Test fun networkWaitOverridesLive() = assertEquals(Screen.WAIT, classify("ошибка сети", live = true))
    @Test fun inputStops() = assertEquals(Screen.UNKNOWN, classify(blocked = true))
    @Test fun dialogStops() = assertEquals(Screen.UNKNOWN, classify("закрыть"))
    @Test fun liveBadge() = assertEquals(Screen.LIVE, classify(live = Rules.liveBadge("live", false)))
    @Test fun liveTabIsIgnored() = assertFalse(Rules.liveBadge("live", true))
    @Test fun captionIsNotLive() = assertFalse(Rules.liveBadge("смотрите live вечером", false))
    @Test fun copyOnlyExact() {
        assertEquals(Action.COPY, Rules.button("скопировать ссылку"))
        assertEquals(Action.COPY, Rules.button(Rules.normalize("Ссылка")))
        assertEquals(Action.COPY, Rules.button(Rules.normalize("Ссылка, кнопка")))
        assertEquals(Action.COPY, Rules.button(Rules.normalize("Link")))
        assertNull(Rules.button("ссылка на профиль"))
        assertNull(Rules.button("отправить ссылку"))
        assertNull(Rules.button("facebook"))
        assertNull(Rules.button("sms"))
        assertNull(Rules.button("email"))
        assertNull(Rules.button("скопировать ссылку на профиль"))
        assertNull(Rules.button("убрать лайк"))
    }
    @Test fun unchangedAndLiveAreNotCounted() {
        val s = Session(1000)
        assertFalse(s.moved(Screen.FEED, "a", "a"))
        assertTrue(s.moved(Screen.LIVE, "a", "b"))
        assertEquals(0, s.viewed)
        assertTrue(s.moved(Screen.FEED, "b", "c"))
        assertEquals(1, s.viewed)
    }
    @Test fun noLikeOnLikedClip() {
        for (label in listOf("убрать лайк", "unlike, 21", "отменить лайк", "вы поставили лайк")) {
            assertTrue(Rules.liked(label))
            assertNull(Rules.button(label))
            assertEquals(Screen.FEED, Rules.classify(listOf("for you", label, "share"), false, false))
        }
        assertFalse(Rules.liked("лайк"))
    }
    @Test fun liveWithoutActionButtons() {
        assertEquals(Screen.LIVE, Rules.classify(listOf("рекомендации", "прямой эфир"), true, false))
        assertEquals(Screen.UNKNOWN, Rules.classify(listOf("live"), true, false))
    }
    @Test fun realRussianLivePreview() {
        val labels = listOf("Рекомендации", "Сейчас в эфире", "Нажмите для просмотра", "Запросить").map(Rules::normalize)
        assertTrue(Rules.liveBadge(labels[1], false))
        assertEquals(Screen.LIVE, Rules.classify(labels, true, false))
        assertFalse(Rules.liveBadge(labels[2], false))
    }
    @Test fun recognizedLiveInEstablishedFeedNeedsNoOtherButtons() {
        for (label in listOf("LIVE", "Нажмите, чтобы посмотреть прямой эфир", "Watch LIVE now", "Смотреть трансляцию")) {
            val normalized = Rules.normalize(label)
            assertTrue(Rules.liveBadge(normalized, false))
            assertEquals(Screen.LIVE, Rules.classify(listOf(normalized), true, false, knownFeedWindow = true))
            assertEquals(Screen.UNKNOWN, Rules.classify(listOf(normalized), true, true, knownFeedWindow = true))
        }
        assertEquals(Screen.UNKNOWN, Rules.classify(listOf("unknown"), false, false, knownFeedWindow = true))
        assertFalse(Rules.liveBadge("live", true))
        assertTrue(Rules.liveBadge("нажмите, чтобы посмотреть прямой эфир, кнопка", false))
        assertEquals(Screen.ERROR, Rules.classify(listOf("captcha"), true, false, knownFeedWindow = true))
    }
    @Test fun neverSendToRecipient() {
        assertNull(Rules.button("отправить"))
        assertNull(Rules.button("send"))
        assertNull(Rules.button("whatsapp"))
        assertNull(Rules.button("telegram"))
        assertNull(Rules.button("поделиться в whatsapp"))
        assertNull(Rules.button("share to telegram"))
        assertEquals(Action.SHARE, Rules.button("поделиться"))
        assertEquals(Action.COPY, Rules.button("copy link"))
    }

    @Test fun pauseAndDeadline() {
        val s = Session(1000)
        s.advance(100)
        s.advance(300)
        s.paused = true
        s.advance(4000)
        assertEquals(800L, s.remaining)
        s.paused = false
        s.advance(4900)
        assertEquals(0L, s.remaining)
    }
    @Test fun photoPostWithOrWithoutVideoControls() {
        for (raw in listOf("Фото", "Фотографии", "Photo mode", "Photo slideshow",
            "Фото 1 из 5", "Photo 2 of 4", "Фото 3/8", "Image 1 of 2")) {
            val label = Rules.normalize(raw)
            assertTrue(raw, Rules.photoBadge(label, false))
            assertEquals(Screen.PHOTO, Rules.classify(listOf("рекомендации", label), false, false, photoBadge = true))
            assertEquals(Screen.PHOTO, Rules.classify(feed + label, false, false, photoBadge = true))
            assertEquals(Screen.PHOTO, Rules.classify(listOf(label), false, false, knownFeedWindow = true, photoBadge = true))
            assertEquals(Screen.UNKNOWN, Rules.classify(listOf(label), false, false, photoBadge = true))
        }
    }
    @Test fun photoDoesNotOverrideSafetyOrLive() {
        assertFalse(Rules.photoBadge("фото профиля", false))
        assertFalse(Rules.photoBadge("profile photo", false))
        assertFalse(Rules.photoBadge("люблю делать фото", false))
        assertFalse(Rules.photoBadge("фото", true))
        assertEquals(Screen.UNKNOWN, Rules.classify(feed, false, true, photoBadge = true))
        assertEquals(Screen.ERROR, Rules.classify(feed + "captcha", false, false, photoBadge = true))
        assertEquals(Screen.LIVE, Rules.classify(feed, true, false, photoBadge = true))
        assertEquals(Screen.FEED, classify())
    }
    @Test fun photoSwipeLongerAndNotCounted() {
        val video = Rules.swipeSpec(Screen.FEED)
        val photo = Rules.swipeSpec(Screen.PHOTO)
        assertTrue(photo.start - photo.end > video.start - video.end)
        assertTrue(photo.duration >= video.duration)
        assertTrue(photo.start < 1f && photo.end > 0f)
        assertEquals(photo, Rules.swipeSpec(Screen.LIVE))
        val s = Session(1000)
        assertTrue(s.moved(Screen.PHOTO, "photo a", "video b"))
        assertEquals(0, s.viewed)
    }


    @Test fun inFeedSurveyIsNotVideoOrUnknown() {
        val survey = listOf("Рекомендации", "Это видео слишком похоже на рекламу?",
            "Да", "В некоторой степени", "Нет", "Не знаю", "Отправить").map(Rules::normalize)
        assertEquals("SURVEY", Rules.classify(survey, false, false).name)
        assertEquals("SURVEY", Rules.classify(survey + feed, false, false).name)
        assertEquals("SURVEY", Rules.classify(survey.drop(1), false, false, knownFeedWindow = true).name)
        assertEquals(Screen.UNKNOWN, Rules.classify(survey.drop(1), false, false))
        assertEquals(Screen.UNKNOWN, Rules.classify(survey, false, true))
        assertEquals(Screen.ERROR, Rules.classify(survey + "captcha", false, false))
        assertNull(Rules.button("отправить"))
        assertEquals(Screen.UNKNOWN, Rules.classify(listOf("рекомендации", "отправить", "да", "нет"), false, false))
    }

    @Test fun englishSurveyAndGenericChoices() {
        val english = listOf("for you", "Does this video feel too much like an ad?", "yes",
            "somewhat", "no", "not sure", "submit")
        assertEquals("SURVEY", Rules.classify(english, false, false).name)
        val russian = listOf("рекомендации", "отправить", "да", "в некоторой степени", "нет", "не знаю")
        assertEquals("SURVEY", Rules.classify(russian, false, false).name)
        assertEquals(Screen.UNKNOWN, Rules.classify(russian - "отправить", false, false))
    }

    @Test fun surveySkipUsesLongSwipeAndIsNotCounted() {
        val survey = Rules.classify(listOf("рекомендации", "это видео слишком похоже на рекламу?",
            "да", "нет", "отправить"), false, false)
        assertEquals("SURVEY", survey.name)
        assertEquals(Rules.swipeSpec(Screen.PHOTO), Rules.swipeSpec(survey))
        val session = Session(1000)
        assertFalse(session.moved(survey, "survey", "survey"))
        assertTrue(session.moved(survey, "survey", "video"))
        assertEquals(0, session.viewed)
    }

    @Test fun speedWarningOverridesFeedAndSurvey() {
        for (message in listOf("Вы нажимаете слишком быстро, сделайте передышку",
            "Вы нажимаете слишком быстро. Сделайте передышку!",
            "You're tapping too fast. Take a break.", "You are tapping too fast. Take a break.")) {
            val label = Rules.normalize(message)
            assertEquals("LIMIT", Rules.classify(feed + label, false, false).name)
            assertEquals("LIMIT", Rules.classify(listOf(label), true, true, knownFeedWindow = true).name)
        }
    }

    @Test fun pacingHonorsRestAndMinimumInterval() {
        val pace = ActionPacer()
        assertEquals(0L, pace.waitTime(1000L))
        pace.acted(1000L)
        assertTrue(pace.waitTime(1000L) in 1000L..2500L)
        assertEquals(0L, pace.waitTime(5000L))
        assertTrue(pace.warned(5100L))
        assertEquals(30000L, pace.restTime(5100L))
        assertFalse(pace.warned(6000L))
        assertEquals(1L, pace.restTime(35099L))
        assertEquals(0L, pace.restTime(35100L))
        assertTrue(pace.warned(35100L))
        assertEquals(30000L, pace.waitTime(35100L))
    }

    @Test fun delayIsSampledOncePerCommand() {
        val pace = ActionPacer(Random(517))
        val delays = (1..200).map {
            val now = it * 3000L
            pace.acted(now)
            val delay = pace.waitTime(now)
            assertTrue(delay in 1000L..2500L)
            assertEquals(delay - 600L, pace.waitTime(now + 600L))
            assertEquals(0L, pace.waitTime(now + delay))
            delay
        }
        assertTrue(delays.toSet().size > 1)
    }

    @Test fun threePlansAndCopyOnlySwitch() {
        val random = Random(42)
        val plans = List(100) { Rules.afterLike(true, random) }
        assertEquals(setOf(false to true, true to false, true to true),
            plans.map { it.save to it.copy }.toSet())
        repeat(10) { assertEquals(AfterLike.COPY, Rules.afterLike(false, random)) }
        assertTrue(Rules.saved("remove from favorites"))
        assertTrue(Rules.saved("удалить из избранного"))
    }

    @Test fun shareSheetCanBeActiveOrFocusedInTheSameApp() {
        assertEquals(WindowChoice.FOCUSED, Rules.shareWindow(4, 4, 7, "app", "app", true))
        assertEquals(WindowChoice.ACTIVE, Rules.shareWindow(4, 7, 4, "app", "app", true))
    }

    @Test fun closingOrAmbiguousSheetWaitsWithoutClicking() {
        assertEquals(WindowChoice.WAIT, Rules.shareWindow(4, 4, 7, "app", "app", false))
        assertEquals(WindowChoice.WAIT, Rules.shareWindow(4, 7, 8, "app", "app", true))
        assertEquals(WindowChoice.WAIT, Rules.shareWindow(4, 4, 7, null, "app", true))
    }

    @Test fun foreignFocusAlwaysStops() {
        for (opening in listOf(true, false))
            assertEquals(WindowChoice.STOP, Rules.shareWindow(4, 4, 7, "other", "app", opening))
    }

    @Test fun favoriteOnlyNotDownloadOrRemove() {
        assertEquals("SAVE", Rules.button(Rules.normalize("Добавить в избранное"))?.name)
        assertEquals("SAVE", Rules.button(Rules.normalize("Add to Favorites, button"))?.name)
        assertNull(Rules.button("сохранить видео"))
        assertNull(Rules.button("download video"))
        assertNull(Rules.button("remove from favorites"))
        assertNull(Rules.button("удалить из избранного"))
    }

    @Test fun groupLivePreviewWithoutVideoButtons() {
        val labels = listOf("Рекомендации", "Ведущий", "Запросить", "Нажмите для просмотра",
            "Репост подписчикам").map(Rules::normalize)
        assertEquals(Screen.LIVE, Rules.classify(labels, false, false))
        assertEquals(Screen.LIVE, Rules.classify(labels.drop(1), false, false, knownFeedWindow = true))
        assertEquals(Screen.UNKNOWN, Rules.classify(labels.drop(1), false, false))
        assertEquals(Screen.UNKNOWN, Rules.classify(labels, false, true))
        assertEquals(Screen.ERROR, Rules.classify(labels + "captcha", false, false))
        assertEquals(Screen.FEED, Rules.classify(feed + "нажмите для просмотра", false, false))
    }

    @Test fun numberedPhotosAtScreenEdgeAreRecognized() {
        for (label in listOf("Фото, 2 из 5", "Слайд 1 из 4", "Photo 3 of 6", "Photo, 1/5")) {
            assertTrue(label, Rules.photoBadge(Rules.normalize(label), true))
        }
        assertFalse(Rules.photoBadge("фото", true))
        assertFalse(Rules.photoBadge("12/20", true))
        assertFalse(Rules.photoBadge("фото профиля", true))
    }

    @Test fun liveSkipIsLongEnoughForGroupTiles() {
        assertTrue(Rules.longSkip(Screen.LIVE))
        val swipe = Rules.swipeSpec(Screen.LIVE)
        assertTrue(swipe.start - swipe.end >= .60f)
        assertNotEquals(swipe.x, Rules.swipeSpec(Screen.LIVE, 1).x)
        assertNotEquals(Rules.swipeSpec(Screen.LIVE, 1).x, Rules.swipeSpec(Screen.LIVE, 2).x)
    }
    @Test fun catalogRecognizesFeedCardsWithoutEngagement() {
        val cases = listOf(
            listOf("Реклама", "Перейти на сайт"),
            listOf("Sponsored", "Shop now"),
            listOf("Платное партнёрство"),
            listOf("People you may know", "Follow"),
            listOf("Возможно, вы знакомы", "Подписаться"),
            listOf("Смотреть историю"),
            listOf("This video may be disturbing"),
            listOf("Видео недоступно"),
            listOf("Video unavailable"),
            listOf("Gesponsert", "Jetzt einkaufen"),
            listOf("Sponsrad", "Handla nu"),
            listOf("Maksettu kumppanuus")
        )
        for (labels in cases) assertEquals(labels.toString(), "SKIP",
            Rules.classify((feed + labels).map(Rules::normalize), false, false).name)
        assertEquals(Screen.UNKNOWN, Rules.classify(listOf("sponsored"), false, false))
        assertEquals(Screen.FEED, Rules.classify(feed + "сегодня видел рекламу", false, false))
    }

    @Test fun catalogKeepsAccountAndSystemWarningsManual() {
        for (notice in listOf("Your account is temporarily suspended", "Подтвердите возраст",
            "Enter your passcode", "Достигнут лимит экранного времени", "Time to take a break?",
            "Sleep reminder", "Services not available in your country or region",
            "Accept the terms of service", "Your account has been banned", "Allow access to contacts",
            "Введите код подтверждения", "Bekräfta din ålder")) {
            assertEquals(notice, "HOLD", Rules.classify(feed + Rules.normalize(notice), false, true).name)
        }
    }

    @Test fun catalogWaitsForTransientScreens() {
        for (notice in listOf("No network connection", "Нет подключения к интернету", "Загрузка…",
            "Keine Internetverbindung", "Ingen internetanslutning", "Ei internetyhteyttä")) {
            assertEquals(notice, "WAIT", Rules.classify(feed + Rules.normalize(notice), false, false).name)
        }
        assertEquals(Screen.ERROR, Rules.classify(feed + "captcha", false, false))
    }

    @Test fun optionalPromptNeedsSpecificTitleAndDecline() {
        assertEquals("PROMPT", Rules.classify(listOf("Sync your contacts", "Not now").map(Rules::normalize), false, true,
            knownFeedWindow = true).name)
        assertEquals("PROMPT", Rules.classify(listOf("Включите уведомления", "Не сейчас").map(Rules::normalize), false, true,
            knownFeedWindow = true).name)
        assertEquals(Screen.UNKNOWN, Rules.classify(listOf("не сейчас"), false, true))
        assertEquals(Screen.UNKNOWN, Rules.classify(listOf("sync your contacts", "allow"), false, true))
        assertEquals("HOLD", Rules.classify(listOf("Enter your passcode", "Not now").map(Rules::normalize), false, true).name)
        assertEquals("DISMISS", Rules.button("не сейчас")?.name)
        assertNull(Rules.button("разрешить"))
    }

    @Test fun photoCounterAndSessionDurationBoundaries() {
        assertTrue(ScreenCatalog.photoCounter("2/7", true))
        assertFalse(ScreenCatalog.photoCounter("2/7", false))
        assertFalse(ScreenCatalog.photoCounter("8/7", true))
        assertFalse(ScreenCatalog.photoCounter("0/8", true))
        assertFalse(ScreenCatalog.photoCounter("1:07", true))
        assertEquals(720, ScreenCatalog.sessionMinutes(721))
        assertEquals(1, ScreenCatalog.sessionMinutes(0))
        val session = Session(720 * 60000L)
        session.advance(1000L)
        session.advance(1000L + 12 * 60 * 60000L)
        assertEquals(0L, session.remaining)
    }

    @Test fun localizedNavigationAndPhotoPosts() {
        assertEquals(Screen.FEED, Rules.classify(listOf("för dig", "gilla", "dela"), false, false))
        assertEquals(Screen.FEED, Rules.classify(listOf("sinulle", "tykkää", "jaa"), false, false))
        assertEquals(Screen.PHOTO, Rules.classify(listOf("für dich", "foto-modus"), false, false))
        assertEquals(Screen.LIVE, Rules.classify(listOf("för dig", "live nu"), false, false))
    }

    @Test fun localizedControlsAndStatusSuffixes() {
        for (like in listOf("J'aime", "J’aime")) {
            assertEquals(Action.LIKE, Rules.button(Rules.normalize(like)))
        }
        assertTrue(Rules.liked("video liked, button"))
        assertTrue(Rules.liked("вам понравилось это видео. число лайков: 4"))
        assertFalse(Rules.liked("video liked by friends"))
        assertEquals(Screen.LIMIT, classify(Rules.normalize("You're going too fast")))
        assertEquals(Screen.HOLD, classify("подтвердите, что вы не робот!"))
        assertEquals(Screen.SKIP, classify("sponsored · brand"))
        assertEquals(Screen.FEED, classify("sponsored by friends"))
    }

    @Test fun promptActionsRequireUnambiguousLabels() {
        assertNull(Rules.button("skip: allow contacts"))
        assertNull(Rules.button("повторить: отправить сообщение"))
        assertFalse(ScreenCatalog.optionalPrompt(listOf("sync contacts", "skip: allow contacts")))
        assertEquals(Action.DISMISS, Rules.button("нет, спасибо"))
        assertEquals(Action.RETRY, Rules.button("try again"))
    }

    @Test fun androidButtonSuffixesKeepPromptAndRetryActions() {
        val prompt = listOf("Синхронизация контактов", "Нет, спасибо, кнопка").map(Rules::normalize)
        assertEquals(Screen.PROMPT, Rules.classify(feed + prompt, false, false))
        assertEquals(Action.DISMISS, Rules.button(prompt.last()))
        assertEquals(Action.RETRY, Rules.button(Rules.normalize("Try again, Button")))
        assertNull(Rules.button("try again, send message, button"))
        assertNull(Rules.button("не сейчас, разрешить доступ, кнопка"))
    }

    @Test fun manualWarningsOverrideOptionalActions() {
        for (warning in listOf("подтвердите возраст", "введите пароль", "allow access to contacts")) {
            val labels = feed + listOf(warning, "sync contacts", "not now, button", "try again", "network error")
            assertEquals(Screen.HOLD, Rules.classify(labels, false, false))
        }
    }
}
