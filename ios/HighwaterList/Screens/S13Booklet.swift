import SwiftUI
import UniformTypeIdentifiers

/// S13 Booklet: get the long policy booklet to the cloud reader without sending anything personal.
struct BookletScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var importing = false
  @State private var draft: AppModel.BookletDraft?
  @State private var error: AppModel.BookletError?
  @State private var request: AppModel.SendRequest?
  @State private var reviewing: AppModel.BookletPage?
  @State private var busy = false
  @State private var sent = false

  var body: some View {
    ScreenFrame(title: S.t("booklet.title"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      if busy { ReadingMark(word: S.t("common.reading")) }
      if let error { ErrorLine(text: error.words) }
      if sent {
        CardBox { Text(app.online ? "Saved. It will be read when the cloud has room, or when signal returns." : S.t("booklet.saved_signal")).font(T.body).foregroundStyle(T.p.text) }  // words-ok: no key
        Button(S.t("common.done")) { nav.close() }.buttonStyle(.sandbag)
      } else if let d = draft {
        pages(d)
      } else {
        Text("Pick the wording booklet only. Up to 14 MB and 1,000 pages.").font(T.small).foregroundStyle(T.p.secondText)  // words-ok: no key
        Button(S.t("booklet.pick")) { importing = true }.buttonStyle(.sandbag)
        #if DEBUG
        Button("Use the sample booklet") { openSample() }.buttonStyle(.sandbagSecond)  // words-ok: no key
        #endif
      }
    }
    .onAppear {
      #if DEBUG
      if Launch.demo, draft == nil { openSample() }
      #endif
    }
    .fileImporter(isPresented: $importing, allowedContentTypes: [.pdf]) { r in
      guard case let .success(url) = r else { return }
      let scoped = url.startAccessingSecurityScopedResource()
      defer { if scoped { url.stopAccessingSecurityScopedResource() } }
      let copy = FileManager.default.temporaryDirectory.appending(path: "booklet-\(UUID().uuidString).pdf")
      try? FileManager.default.copyItem(at: url, to: copy)
      load(copy)
    }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; send(req) }, onNotNow: { request = nil }).environment(app)
    }
    .sheet(item: $reviewing) { p in
      PageReview(page: p) { leave in
        if leave, var d = draft, let i = d.pages.firstIndex(where: { $0.number == p.number }) { d.pages[i].state = .leftOut; draft = d }
        reviewing = nil
      }
    }
  }

  private func openSample() {
    if let u = app.shared.appending(path: "fixtures/walkthrough/policy-wording.pdf") as URL? { load(u) }
  }

  private func load(_ url: URL) {
    error = nil
    switch app.analyzeBooklet(url: url) {
    case let .success(d): draft = d
    case let .failure(e): error = e; draft = nil
    }
  }

  private func pages(_ d: AppModel.BookletDraft) -> some View {
    VStack(alignment: .leading, spacing: T.gap) {
      SectionTitle(S.t("booklet.pages"))
      HStack(spacing: T.gap) {
        ChipView(text: "\(S.t("booklet.selected")): \(d.selected.count)", kind: .device)
        ChipView(text: "\(S.t("booklet.left_out")): \(d.leftOut)", kind: .plain)
        ChipView(text: "\(S.t("booklet.no_text")): \(d.noText)", kind: .waiting)
      }
      ForEach(d.pages) { p in
        HStack(spacing: T.gap) {
          Button {
            var x = d
            app.toggle(p.number, in: &x)
            draft = x
          } label: {
            Image(systemName: p.state == .selected ? T.icon.checkboxOn : (p.state == .noText ? T.icon.noText : T.icon.checkboxOff)).font(T.glyph.checkbox).foregroundStyle(p.state == .noText ? T.p.secondText : T.p.main)
              .frame(width: T.size.touch, height: T.size.touch)
          }
          .disabled(p.state == .noText || p.state == .personal)
          .accessibilityLabel("\(S.t("card.page", ["n": p.number])), \(label(p))")
          VStack(alignment: .leading, spacing: T.space.hair) {
            Text(S.t("card.page", ["n": p.number])).font(T.bodyBold).foregroundStyle(T.p.text)
            Text(label(p)).font(T.small).foregroundStyle(p.state == .personal ? T.p.error : T.p.secondText)
          }
          Spacer()
          if p.state == .personal { Button(S.t("booklet.review_page")) { reviewing = p }.buttonStyle(QuietButtonStyle()) }
        }
        .padding(.horizontal, T.pad)
        .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface))
      }
      if d.selected.isEmpty { ErrorLine(text: S.t("booklet.one_page")) }
      Button(S.t("booklet.build")) {
        request = app.bookletRequest(d)
      }
      .buttonStyle(.sandbag).disabled(d.selected.isEmpty)
      Button(S.t("booklet.pick")) { draft = nil }.buttonStyle(.sandbagSecond)
    }
  }

  private func label(_ p: AppModel.BookletPage) -> String {
    switch p.state {
    case .selected: S.t("booklet.selected")
    case .leftOut: S.t("booklet.left_out")
    case .noText: S.t("booklet.no_text")
    case .personal: "\(S.t("booklet.personal")). \(S.t("booklet.left_out"))."
    }
  }

  private func send(_ req: AppModel.SendRequest) {
    guard let d = draft else { return }
    busy = true
    Task {
      await app.sendBooklet(d, request: req)
      busy = false
      sent = true
    }
  }
}

/// A flagged page is opened on the device. The person may leave it out; it cannot be ticked back in place.
struct PageReview: View {
  let page: AppModel.BookletPage
  var done: (Bool) -> Void

  var body: some View {
    ScreenFrame(title: "\(S.t("booklet.review_page")) \(page.number)", close: { done(false) }, closeLabel: S.t("common.close")) {
      Label(S.t("booklet.personal"), systemImage: T.icon.warning).font(T.small).foregroundStyle(T.p.error)
      Text(page.text).font(T.small).foregroundStyle(T.p.text).textSelection(.enabled)
      Button(S.t("booklet.left_out")) { done(true) }.buttonStyle(.sandbag)
    }
  }
}
