package dev.progrev.app

import org.junit.Assert.*
import org.junit.Test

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
    @Test fun errorOverridesLive() = assertEquals(Screen.ERROR, classify("ошибка сети", live = true))
    @Test fun longCaptionIsNotAnError() {
        assertEquals(Screen.FEED, classify("ошибка, которую совершают все новички в спортзале"))
        assertEquals(Screen.ERROR, classify("ошибка сети"))
        assertEquals(Screen.ERROR, classify("подтвердите, что вы человек, чтобы продолжить просмотр"))
    }
    @Test fun tooFastWarningIsDetected() {
        assertTrue(Rules.tooFast(Rules.normalize("Вы нажимаете слишком быстро. Подождите")))
        assertTrue(Rules.tooFast(Rules.normalize("You’re tapping too fast. Take a break!")))
        assertTrue(Rules.tooFast(Rules.normalize("You’re going too fast")))
        assertTrue(Rules.tooFast(Rules.normalize("You're going too fast")))
        assertFalse(Rules.tooFast(Rules.normalize("Время летит слишком быстро")))
    }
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
    @Test fun photoMarkersAtScreenEdgesStillSkipThePost() {
        for (raw in listOf("Фото, 2 из 5", "Картинка 3/8", "Изображение 1 из 2",
            "Слайд 2 из 4", "Photo 3 of 6", "Image, 1/5", "Режим фото", "Photo mode, button")) {
            val label = Rules.normalize(raw)
            val badge = Rules.photoBadge(label, outsideContent = true)
            assertTrue(raw, badge)
            val screen = Rules.classify(feed + label, false, false, photoBadge = badge)
            assertEquals(Screen.PHOTO, screen)
            assertTrue(Rules.skipOnly(screen))
        }
        for (raw in listOf("Картинка", "Изображение", "Images", "Фото", "Фото профиля", "12/20"))
            assertFalse(raw, Rules.photoBadge(Rules.normalize(raw), outsideContent = true))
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
    @Test fun barePhotoCounterRequiresBadgeLocationAndValidPosition() {
        for (counter in listOf("1/5", "2 из 10", "3 of 3", "4 / 12")) {
            assertTrue(counter, Rules.photoBadge(counter, true, counterArea = true))
            assertFalse(counter, Rules.photoBadge(counter, false))
        }
        for (other in listOf("1/1", "0/5", "9/2", "1/2026", "01:15", "оценка 2/5", "1/5 лайков"))
            assertFalse(other, Rules.photoBadge(other, true, counterArea = true))
        for (marker in listOf("картинка", "изображения", "images", "фото"))
            assertTrue(marker, Rules.photoBadge(marker, false))
    }

    @Test fun longSwipeRetriesOnceToTheLeftOnSamePostOnly() {
        assertTrue(Swipe.START < 1f && Swipe.END > 0f && Swipe.START - Swipe.END >= .70f)
        assertEquals(300L, Swipe.CHECK_DELAY_MS)
        for (screen in listOf(Screen.FEED, Screen.PHOTO, Screen.SURVEY, Screen.LIVE)) {
            val first = Swipe(screen, "post")
            assertTrue(first.canRetry(screen, "post"))
            assertFalse(first.canRetry(screen, "next"))
            assertFalse(first.canRetry(Screen.UNKNOWN, "post"))
            assertFalse(first.canRetry(screen, ""))
            val second = first.copy(retry = true)
            assertTrue(first.x - second.x in 0.05f..0.12f)
            assertFalse(second.canRetry(screen, "post"))
        }
    }

    @Test fun identicalCaptionsNeedIndependentTransitionEvidence() {
        val old = VideoState(true, "comments, 12", "share, 5")
        assertFalse(old.changedTo(old))
        assertFalse(old.changedTo(old.copy(comments = "comments, 13")))
        assertFalse(old.copy(liked = false).changedTo(old))
        assertTrue(old.changedTo(old.copy(liked = false)))
        assertTrue(old.changedTo(VideoState(true, "comments, 22", "share, 9")))
        val session = Session(1000)
        assertFalse(session.moved(Screen.FEED, "same", "same"))
        assertFalse(session.moved(Screen.PHOTO, "same", "same", true))
        assertTrue(session.moved(Screen.FEED, "same", "same", true))
        assertEquals(1, session.viewed)
    }

    @Test fun passiveBottomFieldRequiresConfirmedPhotoFeed() {
        assertTrue(Rules.allowPhotoWithField(Screen.PHOTO, true, true, true, false))
        assertFalse(Rules.allowPhotoWithField(Screen.FEED, true, true, true, false))
        assertFalse(Rules.allowPhotoWithField(Screen.UNKNOWN, true, true, true, false))
        assertFalse(Rules.allowPhotoWithField(Screen.PHOTO, false, true, true, false))
        assertFalse(Rules.allowPhotoWithField(Screen.PHOTO, true, true, true, true))
        assertFalse(Rules.allowPhotoWithField(Screen.PHOTO, true, false, true, false))
        assertFalse(Rules.allowPhotoWithField(Screen.PHOTO, true, true, false, false))
    }

    @Test fun photoSwipeNotCounted() {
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
        assertTrue(Rules.skipOnly(survey))
        val session = Session(1000)
        assertFalse(session.moved(survey, "survey", "survey"))
        assertTrue(session.moved(survey, "survey", "video"))
        assertEquals(0, session.viewed)
    }

    @Test fun groupGridWithSeparatePlusAndMergedAccessibilityLabels() {
        val grid = LiveGrid()
        for (x in listOf(.16f, .50f, .83f)) {
            grid.add("+", x, .46f)
            grid.add("запросить", x, .50f)
        }
        assertFalse(grid.matches())
        grid.add("эфир, нажмите для просмотра", .50f, .72f)
        grid.add("сейчас в эфире", .15f, .80f)
        assertTrue(grid.matches())
        val joined = LiveGrid()
        joined.add("+ запросить, кнопка", .8f, .37f)
        joined.add("нажмите для просмотра", .5f, .7f)
        assertFalse(joined.matches())
        joined.add("сейчас в эфире", .2f, .8f)
        assertTrue(joined.matches())
    }

    @Test fun gridIgnoresDuplicateLabelsAndUnrelatedPlus() {
        val grid = LiveGrid()
        grid.add("сейчас в эфире", .14f, .8f)
        grid.add("нажмите для просмотра", .5f, .7f)
        grid.add("+", .9f, .4f)
        repeat(3) { grid.add("запросить", .16f, .48f) }
        assertFalse(grid.matches())
        grid.add("запросить", .5f, .48f)
        assertTrue(grid.matches())
    }

    @Test fun collapsedGroupCellsNeedAllFourMarkers() {
        val labels = listOf("ведущий", "+ запросить", "нажмите для просмотра", "сейчас в эфире")
        assertTrue(Rules.groupPreviewLabels(labels))
        for (label in labels) assertFalse(Rules.groupPreviewLabels(labels - label))
    }

    @Test fun groupLiveEditorMustBeInactive() {
        assertTrue(Rules.previewField(false, true, "другая подсказка"))
        assertTrue(Rules.previewField(false, false, "service+: задайте любой вопрос!"))
        assertFalse(Rules.previewField(true, true, "задайте вопрос"))
        assertFalse(Rules.previewField(false, false, "текст пользователя"))
    }
    @Test fun groupLiveRequiresLongSwipeWithoutVideoActions() {
        val group = listOf("ведущий", "запросить", "нажмите для просмотра")
        assertEquals(Screen.LIVE, Rules.classify(group, false, false, knownFeedWindow = true))
        assertEquals(Screen.UNKNOWN, Rules.classify(group, false, true, knownFeedWindow = true))
        assertEquals(Screen.FEED, Rules.classify(listOf("рекомендации", "лайк", "поделиться", "ведущий"), false, false))
        assertTrue(Rules.skipOnly(Screen.LIVE))
        assertTrue(Rules.liveBadge("сейчас в эфире. нажмите для просмотра", false))
    }
    @Test fun ordinaryAndGroupLivePreviews() {
        val group = listOf("Рекомендации", "Ведущий", "Запросить", "Запросить",
            "Нажмите для просмотра", "Сейчас в эфире", "Service+ Задайте любой вопрос!").map(Rules::normalize)
        assertEquals(Screen.LIVE, Rules.classify(group, false, false))
        assertTrue(Rules.livePrompt(group.last()))
        assertFalse(Rules.livePrompt("мой вопрос"))
        for (badge in listOf("сейчас в эфире", "прямой эфир", "tap to watch live")) {
            assertEquals(Screen.LIVE, Rules.classify(feed, Rules.liveBadge(badge, false), false))
            assertEquals(Screen.UNKNOWN, Rules.classify(feed, true, true))
        }
        assertEquals(Screen.FEED, Rules.classify(feed, Rules.liveBadge("live", true), false))
    }

    @Test fun consecutiveCommandsHaveOneSecondGap() {
        val p = ActionGap()
        assertEquals(0L, p.waitTime(100L))
        p.acted(100L)
        assertEquals(1000L, p.waitTime(100L))
        assertEquals(1L, p.waitTime(1099L))
        assertEquals(0L, p.waitTime(1100L))
    }

    @Test fun transientWindowDoesNotTerminateSession() {
        val g = FocusGrace()
        assertEquals(WindowDecision.WAIT, g.blocked(1000L, false))
        assertEquals(WindowDecision.WAIT, g.blocked(12999L, false))
        assertEquals(11999L, g.ready(12999L))
        assertEquals(WindowDecision.WAIT, g.blocked(13000L, false))
        assertEquals(WindowDecision.STOP, g.blocked(25000L, false))
    }

    @Test fun confirmedForeignApplicationStopsAfterGrace() {
        val g = FocusGrace()
        assertEquals(WindowDecision.WAIT, g.blocked(1000L, true))
        assertEquals(WindowDecision.WAIT, g.blocked(2999L, true))
        assertEquals(WindowDecision.STOP, g.blocked(3000L, true))
        assertEquals(2000L, g.ready(3000L))
        assertEquals(WindowDecision.WAIT, g.blocked(3100L, true))
        assertEquals(WindowDecision.WAIT, g.blocked(3200L, false))
        assertEquals(WindowDecision.WAIT, g.blocked(5000L, true))
    }
}
