package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.midknightltd.highwaterlist.data.Core

@Composable
fun HighwaterListApp(
    core: Core,
    initialScreen: Screen? = null,
) {
    val ws by core.workspace.collectAsState()
    val privateData by core.privateData.collectAsState()
    // The board's light or dark palette follows the system (set before the screens below read it).
    Tokens.followSystem(androidx.compose.foundation.isSystemInDarkTheme())

    val defaultScreen = when {
        // A saved list that could not be read opens on the List with its error, never the tour or a new claim.
        core.loadProblem.value != null -> Screen.Main(MainTab.List)
        !ws.tourDone -> Screen.Tour
        ws.claim == null -> Screen.Setup
        else -> Screen.Main(MainTab.List)
    }

    val nav = rememberNavState(initialScreen ?: defaultScreen, core)
    // After Delete my data the app starts over at the tour, as web does (it reloads the page).
    // Only on that change (the tour was done, now it is not): a screen opened on an empty list stays where it is.
    val tourWasDone = androidx.compose.runtime.remember { booleanArrayOf(ws.tourDone) }
    LaunchedEffect(ws.tourDone) {
        if (tourWasDone[0] && !ws.tourDone && nav.current.value !is Screen.Tour) nav.replace(Screen.Tour)
        tourWasDone[0] = ws.tourDone
    }
    val online by core.env.signal.online.collectAsState()
    val account by core.env.account.state.collectAsState()
    val sheetOpen = core.sheetFlow.collectAsState().value != null
    LaunchedEffect(Unit) { core.launchStart() }
    LaunchedEffect(online) { if (online) core.launchOnSignal() }
    val currentScreen = nav.current.value
    // The system Back goes back one screen, as the on screen back button does (it closed the whole app before).
    androidx.activity.compose.BackHandler(enabled = !sheetOpen && nav.backTarget() != null) { nav.systemBack() }

    ProvideHead {
    Box(modifier = Modifier.fillMaxSize().background(Tokens.p.background)) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            // While the What goes up sheet is open, the screen behind it is hidden from the screen reader.
            .then(if (sheetOpen) Modifier.clearAndSetSemantics { } else Modifier),
    ) {
        val isFirstRun = currentScreen is Screen.Tour || currentScreen is Screen.Setup

        // At a large text size the header scrolls with the page (LocalPageHead); at normal text it is pinned here.
        val header: @Composable () -> Unit = {
            Column {
                TopBar(
                    online = online,
                    syncWords = com.midknightltd.highwaterlist.data.syncChipWords(
                        privateData.consent?.syncOn == true, account is com.midknightltd.hybridkit.base.SignInState.SignedIn, ws.unsynced.size,
                    ),
                    syncIcon = syncChipIcon(
                        privateData.consent?.syncOn == true, account is com.midknightltd.hybridkit.base.SignInState.SignedIn, ws.unsynced.size,
                    ),
                    onOpenLedger = { nav.to(Screen.LedgerScreen) },
                )
                val gateNow by core.gate.state.collectAsState()
                ModelBar(gateNow)
            }
        }
        val headInPage = !isFirstRun && LocalDensity.current.fontScale > 1.3f
        if (!isFirstRun && !headInPage) header()

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(bottom = if (currentScreen.tab() != null) Tokens.gap else 0.dp),
        ) {
            CompositionLocalProvider(LocalPageHead provides if (headInPage) header else null) {
            when (currentScreen) {
                is Screen.Tour -> TourScreen(core = core, nav = nav)
                is Screen.Setup -> SetupScreen(core = core, nav = nav)
                is Screen.Main -> {
                    when (currentScreen.tab) {
                        MainTab.List -> ListScreen(core = core, nav = nav)
                        MainTab.Policy -> ScreensPolicy(
                            core = core,
                            onOpenPage = { nav.to(Screen.PersonalPageScreen) },
                            onOpenBooklet = { nav.to(Screen.Booklet) },
                            onOpenCard = { cardId -> nav.to(Screen.RuleCardDetail(cardId)) },
                            onAddLimit = { nav.to(Screen.RuleCardDetail(NEW_CARD, "sub_limit")) },
                            onAddDate = { nav.to(Screen.RuleCardDetail(NEW_CARD, "deadline")) },
                        )
                        MainTab.Send -> ScreensSend(
                            core = core,
                            onOpenLetter = { nav.to(Screen.LetterScreen) },
                            onOpenExport = { nav.to(Screen.ExportScreen) },
                            onOpenOfferCheck = { nav.to(Screen.OfferCheckScreen) },
                            onOpenPrices = { nav.to(Screen.Prices) },
                            onOpenDoubles = { nav.to(Screen.Doubles) },
                            onOpenRoom = { roomId -> nav.to(Screen.RoomDetail(roomId)) },
                            onOpenItem = { itemId -> nav.to(Screen.ItemDetail(itemId)) },
                            onOpenPage = { nav.to(Screen.PersonalPageScreen) },
                            onOpenList = { nav.to(Screen.Main(MainTab.List)) },
                        )
                        MainTab.More -> ScreensMore(
                            core = core,
                            onOpenGate = { nav.to(Screen.GateScreen) },
                            onOpenLedger = { nav.to(Screen.LedgerScreen) },
                            onOpenWhatGoesUp = { ask -> nav.to(Screen.WhatGoesUpScreen(ask)) },
                            onOpenAbout = { nav.to(Screen.AboutScreen) },
                            onOpenExport = { nav.to(Screen.ExportScreen) },
                            onOpenList = { nav.to(Screen.Main(MainTab.List)) },
                        )
                    }
                }
                is Screen.RoomDetail -> RoomScreen(core = core, roomId = currentScreen.roomId, nav = nav)
                is Screen.PhotoReview -> PhotoScreen(core = core, roomId = currentScreen.roomId, nav = nav)
                is Screen.LineScreen -> LineScreen(core = core, roomId = currentScreen.roomId, nav = nav, photoId = currentScreen.photoId)
                is Screen.ItemDetail -> ItemScreen(core = core, itemId = currentScreen.itemId, nav = nav)
                is Screen.Doubles -> DoublesScreen(core = core, nav = nav)
                is Screen.WhatElse -> ScreensWhatElse(core = core, roomId = currentScreen.roomId, onDone = { nav.back() })
                is Screen.Prices -> ScreensPrices(core = core, onDone = { nav.back() })
                is Screen.RoomPrices -> ScreensPrices(core = core, roomId = currentScreen.roomId, onDone = { nav.back() })
                is Screen.PersonalPageScreen -> ScreensPage(core = core, onBack = { nav.back() })
                is Screen.Booklet -> ScreensBooklet(core = core, onBack = { nav.back() })
                is Screen.RuleCardDetail -> ScreensCard(core = core, cardId = currentScreen.cardId, kind = currentScreen.kind, onBack = { nav.back() })
                is Screen.LetterScreen -> ScreensLetter(core = core, onBack = { nav.back() })
                is Screen.ExportScreen -> ScreensExport(core = core, onBack = { nav.back() }, onOpenPage = { nav.to(Screen.PersonalPageScreen) }, onOpenLetter = { nav.to(Screen.LetterScreen) })
                is Screen.OfferCheckScreen -> ScreensOffer(core = core, onBack = { nav.back() }, onOpenAbout = { nav.to(Screen.AboutScreen) })
                is Screen.GateScreen -> ScreensModel(core = core, onBack = { nav.back() })
                is Screen.WhatGoesUpScreen -> ScreensWhatGoesUp(core = core, onBack = { nav.back() }, ask = currentScreen.ask)
                is Screen.LedgerScreen -> ScreensLedger(core = core, onBack = { nav.back() })
                is Screen.AboutScreen -> ScreensAbout(onBack = { nav.back() })
                is Screen.PhotoScreen -> ScreensPhotoView(core = core, photoId = currentScreen.photoId, onBack = { nav.back() })
            }
            }
        }

        val barTab = currentScreen.tab()
        // A task screen pins its next step at the bottom; the tab bar hides while it shows.
        // At a large text size the tabs also give their room to the page while the keyboard is up.
        val keyboardUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        if (barTab != null && !LocalHead.current.hasBottom && !(keyboardUp && headInPage)) {
            BottomBar(
                current = barTab,
                onSelect = { tab -> nav.replace(Screen.Main(tab)) },
            )
        }
    }
    UpSheetHost(core)
    ConflictSheetHost(core)
    }
    }
}
