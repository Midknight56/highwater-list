import SwiftUI

/// S6 Typed line: a few typed words in, rows out. On iPhone this is the main capture path.
struct LineScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let roomId: String
  @State private var text = ""
  @State private var busy = false
  @State private var ids: [String] = []
  @State private var movedRows: [Item] = []
  @State private var putIn: String?
  @State private var note: String?
  @State private var error: String?
  @State private var request: AppModel.SendRequest?
  @State private var task: Task<Void, Never>?
  @State private var left: [AIChecks.LeftRow] = []
  @State private var showLeft = false

  var body: some View {
    ScreenFrame(title: S.t("line.title"), close: { task?.cancel(); nav.close() }) {
      ModelBanner(roomId: roomId, openType: nil).padding(.horizontal, -T.edge)
      FieldBox(label: "What was here?", error: text.count > 300 ? "A line is up to 300 letters" : error) {  // words-ok: no key
        TextField("", text: $text, prompt: Text(S.t("line.hint")).foregroundStyle(T.p.secondText), axis: .vertical)
          .lineLimit(2...5)
          .textInputAutocapitalization(.never)
          .disabled(busy)
      }
      Text("\(text.count) of 300").font(T.moneyFine).foregroundStyle(T.p.secondText)  // words-ok: no key
      if busy {
        ReadingMark()
        Button(S.t("common.stop")) { task?.cancel(); busy = false }.buttonStyle(.sandbagSecond)
      } else {
        Button(S.t("line.add")) { submit(grant: false) }.buttonStyle(.sandbag).disabled(text.trimmingCharacters(in: .whitespaces).isEmpty || text.count > 300)
      }
      if let note {
        WaitCard(title: note)
      }
      if !left.isEmpty {
        LeftOutLine(text: AppModel.leftOutWords(left.count), id: "line.left_out") { showLeft = true }
      }
      if let putIn {
        HStack {
          Text(S.t("line.put_in", ["room": putIn])).font(T.small).foregroundStyle(T.p.text)
          Spacer()
          Button(S.t("common.undo")) { app.move(ids.compactMap(app.item), to: roomId); self.putIn = nil }.buttonStyle(QuietButtonStyle())
        }
      }
      if !ids.isEmpty {
        Text("Check each row").font(T.bodyBold).foregroundStyle(T.p.text)  // words-ok: no key
        ProposalReview(ids: ids, showAge: true) { nav.close() }
      }
    }
    .onAppear {
      #if DEBUG
      if Launch.demo, text.isEmpty, ids.isEmpty { text = "microwave 2 years, 2 bar stools"; submit(grant: false) }  // words-ok: no key
      #endif
    }
    .sheet(isPresented: $showLeft) {
      LeftOutSheet(title: S.t("line.left_title"), entries: AppModel.leftOutEntries(left), id: "line.left_sheet") { showLeft = false }
    }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; app.recordSend(req); submit(grant: true) }, onNotNow: { request = nil; submitPlainOnly() }).environment(app)
    }
  }

  private func submit(grant: Bool) {
    busy = true
    error = nil
    task = Task {
      let r = await app.submitLine(text, roomId: roomId, grantSend: grant)
      busy = false
      switch r {
      case let .added(rows, moved, n, out):
        link(rows)
        left = out
        #if DEBUG
        if Launch.demoLeftSheet, !out.isEmpty { showLeft = true }
        #endif
        ids = rows.map(\.id)
        putIn = moved
        note = n
        text = ""
      case let .needsSend(req): request = req
      case let .failed(why): error = why
      }
    }
  }

  /// "Not now": nothing that can send later is made. The line becomes one row by plain code.
  private func submitPlainOnly() {
    let plain = AIChecks.plainRow(text)
    let rows = app.addProposals([(plain.row.name, 1, "other", nil)], roomId: roomId, source: "typed", madeBy: "line", originalWords: plain.originalWords)
    link(rows)
    ids = rows.map(\.id)
    text = ""
  }

  /// A line typed after "Type them" on a photo links its rows to that photo.
  private func link(_ rows: [Item]) {
    guard let p = app.pendingPhotoLink else { return }
    for r in rows { var x = r; x.photoIds = [p]; app.commit([("item", x.id, x)]) }
  }
}

import HighwaterLogic
