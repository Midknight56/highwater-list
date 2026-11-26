import SwiftUI

/// S6 Typed line: a few typed words in, rows out. On iPhone this is the main capture path.
struct LineScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let roomId: String
  @State private var text = ""
  @FocusState private var lineFocused: Bool
  @State private var credentialWait = CredentialWaitStatus()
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
      FieldBox(label: S.t("line.label"), error: text.count > 300 ? S.t("line.long", ["max": 300]) : error) {
        TextField("", text: $text, prompt: Text(S.t("line.hint")).foregroundStyle(T.p.secondText), axis: .vertical)
          .lineLimit(2...5)
          .textInputAutocapitalization(.never)
          .focused($lineFocused)
          .disabled(busy)
      }
      .pointTarget("line.field")
      Text(S.t("line.count", ["n": text.count, "max": 300])).font(T.moneyFine).foregroundStyle(T.p.secondText)
      if busy {
        ReadingMark(word: credentialWait.words ?? S.t("common.reading"))
        Button(S.t("common.stop")) { task?.cancel(); busy = false }.buttonStyle(.sandbagSecond)
      } else {
        MainButton(title: S.t("line.add"), id: "line.add",
                   why: text.trimmingCharacters(in: .whitespaces).isEmpty ? S.t("line.empty") : (text.count > 300 ? S.t("line.long", ["max": 300]) : nil),
                   fix: .point("line.field")) { submit(grant: false) }
      }
      let scanText = String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(300))
      let cloudCanRead = app.canReadInCloud(scanText)
      ReadModelCard(model: app.gateState, cloudCanRead: cloudCanRead) { lineFocused = true }
      if let note, note != S.t("line.error") || !ReadModelCard.isVisible(model: app.gateState, cloudCanRead: cloudCanRead) {
        WaitCard(title: note)
      }
      if !left.isEmpty {
        let words = AppModel.leftOutWords(left.count, includesMeasurement: left.contains { $0.why == .measurement })
        LeftOutLine(text: words, id: "line.left_out") { showLeft = true }
      }
      if let putIn {
        HStack {
          Text(S.t("line.put_in", ["room": putIn])).font(T.small).foregroundStyle(T.p.text)
          Spacer()
          Button(S.t("common.undo")) { app.move(ids.compactMap(app.item), to: roomId); self.putIn = nil }.buttonStyle(QuietButtonStyle())
        }
      }
      if !ids.isEmpty {
        Text(S.t("line.check_rows")).font(T.bodyBold).foregroundStyle(T.p.text)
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
    let status = CredentialWaitStatus()
    credentialWait = status
    task = Task {
      let r = await status.run { await app.submitLine(text, roomId: roomId, grantSend: grant) }
      guard !Task.isCancelled else { return }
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
        if n != S.t("line.none") { text = "" }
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
    putIn = nil
    note = nil
    left = []
    text = ""
  }

  /// A line typed after "Type them" on a photo links its rows to that photo.
  private func link(_ rows: [Item]) {
    guard let p = app.pendingPhotoLink else { return }
    for r in rows { var x = r; x.photoIds = [p]; app.commit([("item", x.id, x)]) }
  }
}

import HighwaterLogic
