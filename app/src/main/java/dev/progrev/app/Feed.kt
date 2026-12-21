package dev.progrev.app

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

class Feed(root: AccessibilityNodeInfo) {
    val windowId = root.windowId
    val bounds = Rect().also(root::getBoundsInScreen)
    private val labels = mutableListOf<String>()
    private val targets = mutableMapOf<Action, AccessibilityNodeInfo>()
    private val ambiguous = mutableSetOf<Action>()
    private var blocked = false
    private var live = false
    private var nodes = 0
    var alreadyLiked = false
        private set
    val canCopy get() = Action.COPY in targets && Action.COPY !in ambiguous && !blocked
    val screen: Screen
    val identity: String

    init {
        read(root, 0, null)
        screen = Rules.classify(labels, live, blocked)
        identity = labels.filter { Rules.button(it) == null && !Rules.liked(it) && it.any(Char::isLetter) && !it.matches(TIME) }
            .joinToString("|")
    }

    private fun checked(node: AccessibilityNodeInfo): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 36)
            return node.checked != AccessibilityNodeInfo.CHECKED_STATE_FALSE
        @Suppress("DEPRECATION")
        return node.isChecked
    }

    private fun read(node: AccessibilityNodeInfo, depth: Int, parent: AccessibilityNodeInfo?) {
        if (++nodes > 450 || depth > 40) {
            blocked = true
            return
        }
        if (node.isEditable || node.isPassword || node.className?.endsWith("Dialog") == true)
            blocked = true
        val target = if (node.isClickable && node.isEnabled) node else parent
        if (node.isVisibleToUser) {
            val rect = Rect().also(node::getBoundsInScreen)
            for (text in listOfNotNull(node.text, node.contentDescription)) {
                val s = text.take(240).toString().trim().lowercase()
                if (s.isEmpty()) continue
                labels.add(s)
                if (Rules.liveBadge(s, rect.centerY() < bounds.top + bounds.height() / 7)) live = true
                if (Rules.liked(s)) alreadyLiked = true
                val key = Rules.button(s) ?: continue
                if (target != null && target.isVisibleToUser) {
                    if (key == Action.LIKE && (node.isSelected || target.isSelected ||
                            checked(node) || checked(target))) alreadyLiked = true
                    if (targets.put(key, target)?.let { it != target } == true) ambiguous.add(key)
                }
            }
        }
        for (i in 0 until node.childCount) {
            if (nodes > 450) break
            node.getChild(i)?.let { read(it, depth + 1, target) }
        }
    }

    fun click(action: Action): Boolean = !blocked && action !in ambiguous &&
        !(action == Action.LIKE && alreadyLiked) &&
        targets[action]?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

    companion object {
        private val TIME = Regex(".*\\d+[:/]\\d+.*")
    }
}
