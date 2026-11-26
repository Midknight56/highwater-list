import HighwaterLogic
import HybridKit
import SwiftUI

/// S9 What else was here? Up to 8 suggestion pills. Tap a pill to add it as an unconfirmed row; tap again to remove it.
struct WhatElseScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let roomId: String
  @State private var pills: [AIChecks.Pill] = []
  @State private var side: SourceChip.Side?
  @State private var added: [String: String] = [:]
  @State private var credentialWait = CredentialWaitStatus()
  @State private var busy = true
  @State private var request: AppModel.SendRequest?
  @State private var asked = 0

  var body: some View {
    ScreenFrame(title: S.t("else.title"), close: { finish() }, closeLabel: S.t("common.done")) {
      if busy {
        ReadingMark(word: credentialWait.words ?? S.t("common.reading"))
      } else {
        if let side { SourceChip(side: side) }
        FlowLayout(spacing: T.gap) {
          ForEach(pills, id: \.name) { p in
            let on = added[p.name] != nil
            Button { toggle(p) } label: {
              HStack(spacing: T.space.snug) {
                SymbolIcon(on ? T.icon.check : T.icon.plus).font(T.glyph.chip)
                Text(p.source == "builtin" ? p.name : plainAnswer(p.name)).font(T.smallBold)
              }
              .foregroundStyle(on ? T.p.mainText : T.p.text)
              .padding(.horizontal, T.space.choice).frame(minHeight: T.size.touch)
              .background(Capsule().fill(on ? T.p.main : T.p.surface))
              .overlay(Capsule().stroke(on ? Color.clear : T.p.line))
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(on ? .isSelected : [])
          }
        }
        if pills.isEmpty { Text(S.t("else.empty")).font(T.body).foregroundStyle(T.p.secondText) }
        Button(S.t("else.more")) { load() }.buttonStyle(.sandbagSecond)
      }
      if let room = app.room(roomId) {
        ReadModelCard(model: app.gateState, cloudCanRead: app.canReadInCloud(app.suggestionScanText(room: room))) {
          nav.sheet = .newItem(roomId)
        }
      }
      Button(S.t("common.done")) { finish() }.buttonStyle(.sandbag)
    }
    .onAppear { if asked == 0 { load() } }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; app.recordSend(req); load(grant: true) }, onNotNow: { request = nil; load(deviceOnly: true) }).environment(app)
    }
  }

  private func load(grant: Bool = false, deviceOnly: Bool = false) {
    asked += 1
    busy = true
    let status = CredentialWaitStatus()
    credentialWait = status
    Task {
      let s = await status.run { await app.suggest(roomId: roomId, grantSend: grant) }
      if let req = s.needsSend, !deviceOnly { busy = false; request = req; return }
      pills = s.pills.filter { added[$0.name] == nil } + pills.filter { added[$0.name] != nil }
      pills = Array(Dictionary(grouping: pills, by: \.name).compactMap { $0.value.first }.sorted { $0.name < $1.name })
      side = s.side
      busy = false
      app.log("room_prompt_end", ["source": .word(s.side == .cloud ? "cloud" : (s.side == .device ? "device" : "builtin")), "shown": .number(s.pills.count), "added": .number(added.count)])
    }
  }

  private func toggle(_ p: AIChecks.Pill) {
    if let id = added[p.name] {
      app.drop([id])
      added[p.name] = nil
    } else if let item = app.addPill(p, roomId: roomId, side: side) {
      added[p.name] = item.id
    }
  }

  private func finish() { nav.close() }
}
