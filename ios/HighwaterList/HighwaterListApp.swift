import SwiftUI

@main
struct HighwaterListApp: App {
  @State private var app: AppModel
  @State private var nav = Nav()

  init() {
    T.registerFonts()
    let model: AppModel
    if Launch.fresh {
      // Like a reinstall: the kit gives a new sign in, so forget the last run's owner too, or the new id reads as an
      // account switch that reloads the store in the middle of setup.
      UserDefaults.standard.removeObject(forKey: AppModel.ownerKey)
      let temp = FileManager.default.temporaryDirectory.appending(path: "hw-fresh-\(UUID().uuidString)")
      model = AppModel(folder: temp, online: !Launch.offline)
    } else {
      model = AppModel(online: !Launch.offline)
    }
    #if DEBUG
    if let out = Launch.value("-renderIcon") { Icon.render(to: out); exit(0) }
    if Launch.screen == "S2" { model.prefs.tourDone = true; model.savePrefs() }
    if Launch.seed { model.seedForScreens(); Task { await model.seedLedger() } }
    #endif
    _app = State(initialValue: model)
  }

  var body: some Scene {
    WindowGroup {
      Launcher.root
        .environment(app)
        .environment(nav)
        .tint(T.p.link)
        // The reader's own text size; a debug run with -textScale pins the largest standard size for screen tests.
        .dynamicTypeSize(Launch.textScale == nil ? DynamicTypeSize.xSmall...DynamicTypeSize.accessibility5 : DynamicTypeSize.xxxLarge...DynamicTypeSize.xxxLarge)
        .onOpenURL { GoogleSignInReturn.handle($0) }
        .sheet(isPresented: .constant(!app.syncConflicts.isEmpty)) {
          if let c = app.syncConflicts.first { ConflictSheet(change: c).environment(app) }
        }
    }
  }
}

/// S1 once per install, then S2 when there is no claim, then the four tabs: List, Policy, Send, More.
struct RootView: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var launched = false

  var body: some View {
    @Bindable var nav = nav
    Group {
      if app.storeUnreadable {
        // A damaged or locked file: say so and save nothing until it reads (never start empty over it).
        VStack(alignment: .leading, spacing: T.gap) {
          ErrorLine(text: S.t("err.load"))
          Button(S.t("common.retry")) { app.retryLoad() }.buttonStyle(.sandbag).accessibilityIdentifier("store-retry")
        }
        .padding(T.pad)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(T.p.background)
      } else if !app.prefs.tourDone {
        TourScreen { app.finishTour(skipped: $0) }
      } else if app.claim == nil {
        SetupScreen { nav.tab = .list }
      } else {
        MainTabs()
      }
    }
    .background(T.p.background.ignoresSafeArea())
    .frame(maxWidth: Launch.value("-width").flatMap(Double.init).map { CGFloat($0) } ?? .infinity)
    .fullScreenCover(item: $nav.sheet) { sheet in
      SheetHost(sheet: sheet)
        .environment(app).environment(nav)
        .tint(T.p.link)
        // A debug run with -width shows the sheets at that width too.
        .frame(maxWidth: Launch.value("-width").flatMap(Double.init).map { CGFloat($0) } ?? .infinity)
        .frame(maxWidth: .infinity)
        .background(T.p.background.ignoresSafeArea())
    }
    .onAppear {
      guard !launched else { return }
      launched = true
      Launcher.apply(app: app, nav: nav)
    }
  }
}

struct MainTabs: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  var body: some View {
    @Bindable var nav = nav
    VStack(spacing: T.space.none) {
      // A room has its own first row (Back and the status chips), so the app name bar steps aside.
      if !(nav.tab == .list && !nav.listPath.isEmpty) {
        TopBar(title: nil, showStatus: { nav.sheet = .status }, openLedger: { nav.sheet = .ledger })
      }
      ZStack {
        switch nav.tab {
        case .list: ListScreen()
        case .policy: PolicyScreen()
        case .send: SendScreen()
        case .more: MoreScreen()
        }
      }
      if showBar { BottomBar(tab: $nav.tab) }
    }
    .background(T.p.background.ignoresSafeArea())
  }

  private var showBar: Bool { true }
}
