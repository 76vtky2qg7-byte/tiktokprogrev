package dev.progrev.app

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

class Feed(root: AccessibilityNodeInfo, knownFeedWindow: Boolean = false) {
    val windowId = root.windowId
    val bounds = Rect().also(root::getBoundsInScreen)
    private val labels = mutableListOf<String>()
    private val targets = mutableMapOf<Action, AccessibilityNodeInfo>()
    private val ambiguous = mutableSetOf<Action>()
    private val ancestors = ArrayList<AccessibilityNodeInfo>()
    private var blocked = false
    private var sensitiveInput = false
    private var live = false
    private var photo = false
    private var nodes = 0
    private var truncated = false
    private var likedTarget: AccessibilityNodeInfo? = null
    private var comments: AccessibilityNodeInfo? = null
    private var alreadySaved = false
    val needsLogin get() = Rules.loginRequired(labels)
    val obstructed get() = blocked || Rules.isBlocked(labels)
    val missing: String get() = when {
        truncated -> "слишком много элементов"
        blocked -> "поле ввода или диалог"
        Rules.isBlocked(labels) -> "открыто меню или окно входа"
        labels.isEmpty() -> "нет доступных подписей"
        else -> listOfNotNull(
            "вкладка".takeUnless { labels.any(Rules::isNavigation) },
            "лайк".takeUnless { alreadyLiked || Action.LIKE in targets },
            "поделиться".takeUnless { Action.SHARE in targets },
            "комментарии".takeIf { comments == null && labels.none(Rules::isNavigation) }
        ).joinToString(", ").ifEmpty { "нет данных о ролике" }
    }
    var alreadyLiked = false
        private set
    val canShare get() = screen == Screen.FEED && Action.SHARE in targets && Action.SHARE !in ambiguous && !obstructed && !truncated
    val canCopy get() = screen in setOf(Screen.FEED, Screen.UNKNOWN) && Action.COPY in targets && Action.COPY !in ambiguous && !blocked && !truncated
    val canSave get() = screen == Screen.FEED && !alreadySaved && Action.SAVE in targets && Action.SAVE !in ambiguous && !obstructed && !truncated
    val canDismiss get() = screen == Screen.PROMPT && Action.DISMISS in targets && Action.DISMISS !in ambiguous && !sensitiveInput && !truncated
    val canRetry get() = screen == Screen.WAIT && ScreenCatalog.networkError(labels) && Action.RETRY in targets && Action.RETRY !in ambiguous && !sensitiveInput && !truncated
    val manualReason get() = ScreenCatalog.manual(labels)
    val cardReason get() = ScreenCatalog.card(labels)
    val screen: Screen
    val identity: String

    init {
        read(root, 0, null)
        val group = setOf(targets[Action.LIKE] ?: likedTarget, targets[Action.SHARE], comments)
        val actions = null !in group && group.size == 3 && Action.LIKE !in ambiguous && Action.SHARE !in ambiguous
        screen = Rules.classify(labels, live, blocked || truncated, actions, knownFeedWindow, photo)
        val contentIdentity = labels.filter { Rules.button(it) == null && !Rules.liked(it) && !Rules.saved(it) && !Rules.isComments(it) &&
            (screen != Screen.PHOTO || !Rules.photoBadge(it, false)) && it.any(Char::isLetter) && !it.matches(TIME) && !it.matches(COUNT) }
            .joinToString("|")
        identity = when (screen) {
            Screen.LIVE -> "LIVE|$contentIdentity"
            Screen.PHOTO -> "PHOTO|$contentIdentity"
            Screen.SURVEY -> "SURVEY|$contentIdentity"
            Screen.SKIP -> "SKIP|$contentIdentity"
            else -> contentIdentity
        }
    }

    private fun checked(node: AccessibilityNodeInfo): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 36)
            return node.checked != AccessibilityNodeInfo.CHECKED_STATE_FALSE
        @Suppress("DEPRECATION")
        return node.isChecked
    }

    private fun read(node: AccessibilityNodeInfo, depth: Int, parent: AccessibilityNodeInfo?) {
        if (++nodes > 900 || depth > 65) {
            truncated = true
            return
        }
        val target = if (node.isClickable && node.isEnabled) node else parent
        if (node.isVisibleToUser) {
            if (node.isEditable || node.isPassword) sensitiveInput = true
            if (sensitiveInput || node.className?.endsWith("Dialog") == true) blocked = true
            val rect = Rect().also(node::getBoundsInScreen)
            for (text in listOfNotNull(node.text, node.contentDescription)) {
                val s = Rules.normalize(text)
                if (s.isEmpty()) continue
                labels.add(s)
                if (Rules.liveBadge(s, rect.centerY() < bounds.top + bounds.height() / 7)) live = true
                if (Rules.photoBadge(s, rect.centerY() < bounds.top + bounds.height() / 7 ||
                        rect.centerY() > bounds.bottom - bounds.height() / 12)) photo = true
                if (ScreenCatalog.photoCounter(s, rect.centerX() > bounds.left + bounds.width() * .63f &&
                        rect.centerY() > bounds.top + bounds.height() * .10f &&
                        rect.centerY() < bounds.top + bounds.height() * .40f)) photo = true
                if (Rules.isComments(s)) comments = target
                if (Rules.liked(s)) {
                    alreadyLiked = true
                    likedTarget = target
                }
                if (Rules.saved(s)) alreadySaved = true
                val key = Rules.button(s) ?: continue
                if (target != null && target.isVisibleToUser) {
                    if (key == Action.LIKE && (node.isSelected || target.isSelected ||
                            checked(node) || checked(target))) alreadyLiked = true
                    if (key == Action.SAVE && (node.isSelected || target.isSelected || checked(node) || checked(target))) alreadySaved = true
                    val existing = targets[key]
                    if (existing == null) targets[key] = target
                    else if (existing != target && existing !in ancestors) ambiguous.add(key)
                }
            }
        }
        ancestors.add(node)
        for (i in 0 until node.childCount) {
            if (truncated) break
            node.getChild(i)?.let { read(it, depth + 1, target) }
        }
        ancestors.removeAt(ancestors.lastIndex)
    }

    fun click(action: Action): Boolean {
        val safe = when (action) {
            Action.DISMISS -> canDismiss
            Action.RETRY -> canRetry
            Action.LIKE -> screen == Screen.FEED && !alreadyLiked && !obstructed
            Action.SHARE -> canShare
            Action.COPY -> canCopy
            Action.SAVE -> canSave
        }
        return safe && !sensitiveInput && !truncated && action !in ambiguous &&
            targets[action]?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    companion object {
        private val COUNT = Regex("[\\d., ]+(k|m|b|тыс|млн|млрд)\\.?")
        private val TIME = Regex(".*\\d+[:/]\\d+.*")
    }
}
