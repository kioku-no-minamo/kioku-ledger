package com.kiokunominamo.ledger

/** Android 返回一次的语义结果（纯 Kotlin，便于单测）。 */
internal enum class BackAction {
    DISMISS_SHEET,
    WAIT_TRANSITION,
    EDITOR_TO_SINGLE,
    HIDE_KEYPAD,
    CLOSE_EDITOR,
    CLOSE_SECONDARY_PANE,
    CLEAR_HOME_SELECTION,
    NAVIGATE_BACK,
    FINISH
}

/**
 * 统一的返回优先级：
 * 底部面板 → 过渡动画 → 编辑页（拆分回单腿 / 收起内置键盘 / 关闭）→
 * 宽屏右栏 → 宽屏首页选中 → 当前页的来路 / 首页 → 退出。
 *
 * 系统返回、手势返回和 Esc 都走这一份规则。
 */
internal object BackPolicy {
    fun decide(
        sheetActive: Boolean,
        transforming: Boolean,
        editorOpen: Boolean,
        page: Int,
        draftSplit: Boolean,
        splitFromSimple: Boolean,
        keypadShown: Boolean,
        secondaryPaneOpen: Boolean,
        homeHasSelection: Boolean
    ): BackAction {
        if (sheetActive) return BackAction.DISMISS_SHEET
        if (transforming) return BackAction.WAIT_TRANSITION
        if (editorOpen || page == 3) {
            if (draftSplit) {
                return if (splitFromSimple) BackAction.EDITOR_TO_SINGLE else BackAction.CLOSE_EDITOR
            }
            if (keypadShown) return BackAction.HIDE_KEYPAD
            return BackAction.CLOSE_EDITOR
        }
        if (secondaryPaneOpen) return BackAction.CLOSE_SECONDARY_PANE
        if (page == 0 && homeHasSelection) return BackAction.CLEAR_HOME_SELECTION
        if (page != 0) return BackAction.NAVIGATE_BACK
        return BackAction.FINISH
    }

    /**
     * 二级页回到记录的来路；来路缺失 / 非法时回 Home，不能把二级页自己当来路造成死循环。
     * 顶层目的地（Stats / Reports / Settings）按惯例返回 Home。
     */
    fun backDestination(page: Int, origin: Int, secondaryPages: Set<Int>): Int {
        if (page == 0 || page !in secondaryPages) return 0
        return if (origin >= 0 && origin != page && origin !in secondaryPages) origin else 0
    }
}
