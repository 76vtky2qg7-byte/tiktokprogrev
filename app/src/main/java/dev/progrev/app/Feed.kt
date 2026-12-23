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
    private val blocked: Boolean
    private var inputBlock: String? = null
    private val activeInput get() = inputBlock != null
    private var passiveField = false
    private var unfocusedText = false
    private var livePromptField = false
    val inputOrDialog get() = activeInput || passiveField
    private var live = false
    private val grid = LiveGrid()
    val groupPreview: Boolean
    private val photoLabels = mutableSetOf<String>()
    private var nodes = 0
    private var truncated = false
    private var likedTarget: AccessibilityNodeInfo? = null
    private var comments: AccessibilityNodeInfo? = null
    val tooFast get() = labels.any(Rules::tooFast)
    val needsLogin get() = Rules.loginRequired(labels)
    val obstructed get() = blocked || Rules.isBlocked(labels)
    val missing: String get() = when {
        truncated -> "слишком много элементов"
        blocked -> inputBlock ?: "неактивное поле ввода"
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
    val canShare get() = !Rules.skipOnly(screen) && Action.SHARE in targets && Action.SHARE !in ambiguous && !obstructed && !truncated
    val canCopy get() = screen != Screen.SURVEY && Action.COPY in targets && Action.COPY !in ambiguous && !blocked && !truncated
    val screen: Screen
    val identity: String
    val video: VideoState?

    init {
        read(root, 0, null)
        val group = setOf(targets[Action.LIKE] ?: likedTarget, targets[Action.SHARE], comments)
        val actions = null !in group && group.size == 3 && ambiguous.isEmpty()
        groupPreview = grid.matches() || Rules.groupPreviewLabels(labels)
        // A preview can expose the question prompt as editable text before the grid.
        // Only decide after visiting all nodes. Never override a focused input or dialog.
        val candidate = Rules.classify(labels, live || groupPreview, activeInput || truncated, actions, knownFeedWindow, photoLabels.isNotEmpty())
        val navigation = labels.any(Rules::isNavigation)
        val menu = Action.COPY in targets
        val livePreview = candidate == Screen.LIVE && !menu &&
            (navigation || (knownFeedWindow && (groupPreview || Rules.groupLive(labels))))
        if (unfocusedText && !activeInput && !(groupPreview && livePreview)) inputBlock = "поле с текстом"
        blocked = activeInput || (passiveField && !livePreview && (livePromptField ||
            !Rules.allowPhotoWithField(candidate, knownFeedWindow, actions, navigation, menu)))
        screen = if (blocked && candidate != Screen.ERROR) Screen.UNKNOWN else candidate
        // Only compare these controls across a swipe, never during the watch timer.
        video = if (screen == Screen.FEED && canShare && (alreadyLiked || Action.LIKE in targets)) {
            VideoState(alreadyLiked,
                labels.firstOrNull { it.any(Char::isDigit) && Rules.isComments(it) },
                labels.firstOrNull { it.any(Char::isDigit) && Rules.button(it) == Action.SHARE })
        } else null
        val contentIdentity = labels.filter { Rules.button(it) == null && !Rules.liked(it) && !Rules.isComments(it) &&
            (screen != Screen.PHOTO || it !in photoLabels) && it.any(Char::isLetter) && !it.matches(TIME) && !it.matches(COUNT) }
            .joinToString("|")
        identity = when (screen) {
            Screen.FEED -> "FEED|$contentIdentity"
            Screen.PHOTO -> "PHOTO|$contentIdentity"
            Screen.LIVE -> "LIVE|$contentIdentity"
            Screen.SURVEY -> "SURVEY|$contentIdentity"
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
            val rect = Rect().also(node::getBoundsInScreen)
            if (node.isPassword) {
                inputBlock = "поле пароля"
                return
            }
            if (node.className?.endsWith("Dialog") == true) inputBlock = "диалог"
            if (node.isEditable) {
                val value = Rules.normalize(node.text ?: "")
                val hint = node.isShowingHintText || (value.isNotBlank() && value == Rules.normalize(node.hintText ?: ""))
                if (node.isFocused) {
                    if (!activeInput) inputBlock = "поле в фокусе"
                    return
                }
                if (!Rules.previewField(false, hint, value)) unfocusedText = true
                passiveField = true
                // Only a confirmed LIVE preview may contain a floating or unpositioned hint.
                if (rect.isEmpty || rect.top < bounds.bottom - bounds.height() / 4 ||
                    !value.isBlank()) livePromptField = true
                if (Rules.livePrompt(value)) labels.add(value)
                return
            }
            val inHeader = rect.centerY() < bounds.top + bounds.height() / 7
            val x = (rect.centerX() - bounds.left).toFloat() / bounds.width()
            val y = (rect.centerY() - bounds.top).toFloat() / bounds.height()
            val outsideContent = inHeader || rect.centerY() > bounds.bottom - bounds.height() / 20
            // A bare fraction is only useful in a small badge at the top right.
            val counterArea = !rect.isEmpty && bounds.contains(rect.centerX(), rect.centerY()) &&
                rect.centerX() >= bounds.right - bounds.width() / 3 &&
                rect.centerY() < bounds.top + bounds.height() / 3 &&
                rect.width() <= bounds.width() / 3 && rect.height() <= bounds.height() / 10
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                node.stateDescription?.let { state ->
                    val label = Rules.normalize(state)
                    if (!rect.isEmpty) grid.add(label, x, y)
                    if (Rules.photoBadge(label, outsideContent, counterArea)) photoLabels.add(label)
                }
            }
            for (text in listOfNotNull(node.text, node.contentDescription)) {
                val s = Rules.normalize(text)
                if (s.isEmpty()) continue
                labels.add(s)
                if (!rect.isEmpty) grid.add(s, x, y)
                if (Rules.liveBadge(s, inHeader)) live = true
                if (Rules.photoBadge(s, outsideContent, counterArea)) photoLabels.add(s)
                if (Rules.isComments(s)) comments = target
                if (Rules.liked(s)) {
                    alreadyLiked = true
                    likedTarget = target
                }
                val key = Rules.button(s) ?: continue
                if (target != null && target.isVisibleToUser) {
                    if (key == Action.LIKE && (node.isSelected || target.isSelected ||
                            checked(node) || checked(target))) alreadyLiked = true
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

    fun click(action: Action): Boolean = !Rules.skipOnly(screen) && !blocked && !truncated && action !in ambiguous &&
        !(action == Action.LIKE && alreadyLiked) &&
        targets[action]?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

    companion object {
        private val COUNT = Regex("[\\d., ]+(k|m|b|тыс|млн|млрд)\\.?")
        private val TIME = Regex(".*\\d+[:/]\\d+.*")
    }
}
