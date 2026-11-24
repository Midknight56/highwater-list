package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

/** The four tabs. Their names come from the shared table (tab.list and the rest), the words web and iPhone show. */
enum class MainTab(val key: String, val icon: String) {
    List("tab.list", "list_alt"),
    Policy("tab.policy", "description"),
    Send("tab.send", "send"),
    More("tab.more", "more_horiz");

    val title: String get() = S(key)
}

sealed interface Screen {
    data object Tour : Screen
    data object Setup : Screen
    data class Main(val tab: MainTab = MainTab.List) : Screen
    data class RoomDetail(val roomId: String) : Screen
    data class ItemDetail(val itemId: String) : Screen
    data object Prices : Screen
    data class RoomPrices(val roomId: String) : Screen
    data object Doubles : Screen
    data class WhatElse(val roomId: String) : Screen
    data object PersonalPageScreen : Screen
    data object Booklet : Screen
    data class RuleCardDetail(val cardId: String, val kind: String? = null) : Screen
    data object LetterScreen : Screen
    data object ExportScreen : Screen
    data object OfferCheckScreen : Screen
    data object GateScreen : Screen
    data class WhatGoesUpScreen(val ask: Boolean = false) : Screen
    data object LedgerScreen : Screen
    data object AboutScreen : Screen
    data class PhotoScreen(val photoId: String) : Screen
    data class PhotoReview(val roomId: String) : Screen
    /** S6; [photoId] links the rows to a saved photo ("Type them" from S5). */
    data class LineScreen(val roomId: String, val photoId: String? = null) : Screen
}

/**
 * The tab a screen belongs to, so the tab bar shows on it, as web's tabOf() (route.ts). null hides the bar, as web's
 * FULL set does: the first run, photo capture, an item and a photo.
 */
fun Screen.tab(): MainTab? = when (this) {
    is Screen.Main -> tab
    Screen.Tour, Screen.Setup, is Screen.PhotoReview, is Screen.ItemDetail, is Screen.PhotoScreen -> null
    Screen.PersonalPageScreen, Screen.Booklet, is Screen.RuleCardDetail -> MainTab.Policy
    Screen.LetterScreen, Screen.ExportScreen, Screen.OfferCheckScreen -> MainTab.Send
    Screen.GateScreen, is Screen.WhatGoesUpScreen, Screen.LedgerScreen, Screen.AboutScreen -> MainTab.More
    is Screen.RoomDetail, is Screen.LineScreen, is Screen.WhatElse, Screen.Prices, is Screen.RoomPrices, Screen.Doubles -> MainTab.List
}

class NavState(initial: Screen) {
    val current: MutableState<Screen> = mutableStateOf(initial)
    private val stack = mutableListOf<Screen>()

    fun to(screen: Screen) {
        stack.add(current.value)
        current.value = screen
    }

    fun back(): Boolean {
        if (stack.isNotEmpty()) {
            current.value = stack.removeAt(stack.size - 1)
            return true
        }
        return false
    }

    /**
     * Where the system Back goes: the screen before this one; with none, the List tab; on the List (and the first
     * run screens) null, so the system closes the app as on any Android app.
     */
    fun backTarget(): Screen? {
        if (stack.isNotEmpty()) return stack.last()
        val c = current.value
        if (c is Screen.Tour || c is Screen.Setup) return null
        if (c is Screen.Main && c.tab == MainTab.List) return null
        return Screen.Main(MainTab.List)
    }

    /** The system Back. True when the app took it. */
    fun systemBack(): Boolean {
        if (back()) return true
        val to = backTarget() ?: return false
        replace(to)
        return true
    }

    fun replace(screen: Screen) {
        stack.clear()
        current.value = screen
    }
}

/**
 * The stack lives in [core] (navHolder) with the screen it started on, so an activity made again with the same start
 * opens on the screen it was on, not the first tab. A different start screen gets a new stack.
 */
@Composable
fun rememberNavState(initial: Screen = Screen.Main(MainTab.List), core: com.midknightltd.highwaterlist.data.Core? = null): NavState {
    return remember {
        val kept = core?.navHolder as? Pair<*, *>
        (kept?.takeIf { it.first == initial }?.second as? NavState) ?: NavState(initial).also { core?.navHolder = initial to it }
    }
}
