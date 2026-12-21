package dev.progrev.app

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private val feed = listOf("рекомендации", "лайк", "поделиться")
    private fun classify(extra: String = "", live: Boolean = false, blocked: Boolean = false) =
        Rules.classify(feed + extra, live, blocked)

    @Test fun russian() = assertEquals(Screen.FEED, classify())
    @Test fun english() = assertEquals(Screen.FEED, Rules.classify(listOf("for you", "like, 12", "share"), false, false))
    @Test fun notEnoughEvidence() = assertEquals(Screen.UNKNOWN, Rules.classify(listOf("лайк", "поделиться"), false, false))
    @Test fun errorOverridesLive() = assertEquals(Screen.ERROR, classify("ошибка сети", live = true))
    @Test fun inputStops() = assertEquals(Screen.UNKNOWN, classify(blocked = true))
    @Test fun dialogStops() = assertEquals(Screen.UNKNOWN, classify("закрыть"))
    @Test fun liveBadge() = assertEquals(Screen.LIVE, classify(live = Rules.liveBadge("live", false)))
    @Test fun liveTabIsIgnored() = assertFalse(Rules.liveBadge("live", true))
    @Test fun captionIsNotLive() = assertFalse(Rules.liveBadge("смотрите live вечером", false))
    @Test fun copyOnlyExact() {
        assertEquals(Action.COPY, Rules.button("скопировать ссылку"))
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
    @Test fun neverSendToRecipient() {
        assertNull(Rules.button("отправить"))
        assertNull(Rules.button("send"))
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
}
