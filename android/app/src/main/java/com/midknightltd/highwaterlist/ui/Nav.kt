package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

enum class MainTab(val title: String) {
    List("List"),
    Policy("Policy"),
    Send("Send"),
    More("More")
}

sealed interface Screen {
    data object Tour : Screen
    data object Setup : Screen
    data class Main(val tab: MainTab = MainTab.List) : Screen
    data class RoomDetail(val roomId: String) : Screen
    data class ItemDetail(val itemId: String) : Screen
    data object Prices : Screen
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
    data class LineScreen(val roomId: String) : Screen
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

    fun replace(screen: Screen) {
        stack.clear()
        current.value = screen
    }
}

@Composable
fun rememberNavState(initial: Screen = Screen.Main(MainTab.List)): NavState {
    return remember { NavState(initial) }
}
