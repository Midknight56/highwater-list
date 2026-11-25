import SwiftUI

/// Shows the screen for a sheet.
struct SheetHost: View {
  let sheet: Nav.Sheet
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  var body: some View {
    switch sheet {
    case let .photo(r): PhotoScreen(roomId: r)
    case let .line(r): LineScreen(roomId: r)
    case let .item(id):
      if let i = app.item(id) { ItemScreen(item: i, isNew: false) } else { Text("Gone").onAppear { nav.close() } }
    case let .newItem(r): ItemScreen(item: app.makeItem(roomId: r), isNew: true)
    case .doubles: DoublesScreen()
    case let .whatElse(r): WhatElseScreen(roomId: r)
    case let .prices(r): PricesScreen(roomId: r)
    case .page: PageScreen()
    case .booklet: BookletScreen()
    case .letter: LetterScreen()
    case .export: ExportScreen()
    case .offer: OfferScreen()
    case .gate: GateScreen()
    case .preview: PreviewScreen()
    case .ledger: LedgerScreen()
    case .about: AboutScreen()
    case .status: StatusSheet()
    case .claimDetails: ClaimDetailsScreen()
    case .account: AccountScreen()
    case let .photoView(id): PhotoViewScreen(photoId: id)
    case .addRoom: AddRoomSheet()
    case let .typedRule(k): TypedRuleSheet(kind: k)
    case .saveCopy: SaveCopyScreen()
    case .restore: RestoreScreen()
    case .older: OlderListsScreen()
    case .sendDemo:
      SendSheet(request: sendDemoRequest, onSend: { nav.close() }, onNotNow: { nav.close() })
    #if DEBUG
    case .damageDemo: DamageChoiceSheet { _ in nav.close() }
    #endif
    }
  }

  private var sendDemoRequest: AppModel.SendRequest {
    var request = app.sendRequest(feature: "F2_line", text: S.t("line.hint"))
    if let model = Launch.value("-sendModel") { request.modelName = model }
    return request
  }
}

/// `-screen <id>` opens a screen directly, for pictures and tests.
enum Launcher {
  @MainActor @ViewBuilder static var root: some View {
    #if DEBUG
    if Launch.screen == "S19clash" {
      ScrollView {
        ClashCard(mine: 120, mineSaved: "2026-11-20T09:00:00.000Z", theirs: 4_321, theirSaved: "2026-11-18T14:05:00.000Z",
                  busy: false, use: {}, keep: {})
          .padding(.horizontal, T.edge)
      }
      .accessibilityIdentifier("clash.viewport")
      .frame(width: 320, height: 568)
      .clipped()
      .frame(maxWidth: .infinity, maxHeight: .infinity)
      .background(T.p.background.ignoresSafeArea())
    } else {
      RootView()
    }
    #else
    RootView()
    #endif
  }

  @MainActor static func apply(app: AppModel, nav: Nav) {
    guard let id = Launch.screen else { return }
    let room = app.rooms.first { !app.items(in: $0.id).isEmpty } ?? app.rooms.first
    switch id {
    case "S3": nav.tab = .list
    case "S3add": nav.sheet = .addRoom
    case "Srule": nav.sheet = .typedRule("sub_limit")
    #if DEBUG
    case "Sdamage": nav.sheet = .damageDemo
    #endif
    case "S4": if let room { nav.listPath = [room.id] }
    case "S5": if let room { nav.sheet = .photo(room.id) }
    case "S6": if let room { nav.sheet = .line(room.id) }
    case "S7": if let i = app.confirmedItems.first { nav.sheet = .item(i.id) }
    case "S7new": if let room { nav.sheet = .newItem(room.id) }
    case "S8": nav.sheet = .doubles
    case "S9": if let room { nav.sheet = .whatElse(room.id) }
    case "S10": nav.sheet = .prices(nil)
    case "S11": nav.tab = .policy
    case "S12": nav.sheet = .page
    case "S13": nav.sheet = .booklet
    // The seeded cards share one time and get new ids each launch, so "first" changed from run to run: open the card
    // from the lowest page, which is the same card every time.
    case "S14": nav.tab = .policy; if let c = app.cards.min(by: { ($0.page ?? .max, $0.title) < ($1.page ?? .max, $1.title) }) { nav.policyPath = [c.id] }
    case "S15": nav.tab = .send
    case "S16": nav.sheet = .letter
    case "S17": nav.sheet = .export
    case "S18": nav.sheet = .offer
    case "S19": nav.tab = .more
    case "S20": nav.sheet = .gate
    case "S21": nav.sheet = .preview
    case "S21send": nav.sheet = .sendDemo
    case "S22": nav.sheet = .ledger
    case "S23": nav.sheet = .about
    case "S24": if let p = app.photos.first { nav.sheet = .photoView(p.id) }
    case "status": nav.sheet = .status
    case "claim": nav.sheet = .claimDetails
    case "account": nav.sheet = .account
    case "restore": nav.sheet = .restore
    case "older":
      if app.olderLists().isEmpty, let u = app.makeArchive() { _ = app.restore(from: u) }
      nav.sheet = .older
    default: break
    }
  }
}
