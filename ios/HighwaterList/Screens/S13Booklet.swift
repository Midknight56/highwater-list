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
    ScreenFrame(title: "Policy booklet", close: { nav.close() }, closeLabel: "Back") {
      if busy { ReadingMark(word: "Reading") }
      if let error { ErrorLine(text: error.words) }
      if sent {
        CardBox { Text(app.online ? "Saved. It will be read when the cloud has room, or when signal returns." : "Saved. It will be read when signal returns.").font(T.body).foregroundStyle(T.p.text) }
        Button("Done") { nav.close() }.buttonStyle(.sandbag)
      } else if let d = draft {
        pages(d)
      } else {
        Text("Pick the wording booklet only. Up to 14 MB and 1,000 pages.").font(T.small).foregroundStyle(T.p.secondText)
        Button("Pick the PDF") { importing = true }.buttonStyle(.sandbag)
        #if DEBUG
        Button("Use the sample booklet") { openSample() }.buttonStyle(.sandbagSecond)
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
      SectionTitle("Pages to send")
      HStack(spacing: T.gap) {
        ChipView(text: "\(d.selected.count) selected", kind: .device)
        ChipView(text: "\(d.leftOut) left out", kind: .plain)
        ChipView(text: "\(d.noText) no text", kind: .waiting)
      }
      ForEach(d.pages) { p in
        HStack(spacing: T.gap) {
          Button {
            var x = d
            app.toggle(p.number, in: &x)
            draft = x
          } label: {
            Image(systemName: p.state == .selected ? "checkmark.square.fill" : (p.state == .noText ? "nosign" : "square")).font(.system(size: 22)).foregroundStyle(p.state == .noText ? T.p.secondText : T.p.main)
              .frame(width: 44, height: 44)
          }
          .disabled(p.state == .noText || p.state == .personal)
          .accessibilityLabel("Page \(p.number), \(label(p))")
          VStack(alignment: .leading, spacing: 2) {
            Text("Page \(p.number)").font(T.bodyBold).foregroundStyle(T.p.text)
            Text(label(p)).font(T.small).foregroundStyle(p.state == .personal ? T.p.error : T.p.secondText)
          }
          Spacer()
          if p.state == .personal { Button("Review page") { reviewing = p }.buttonStyle(QuietButtonStyle()) }
        }
        .padding(.horizontal, T.pad)
        .background(RoundedRectangle(cornerRadius: T.corner).fill(T.p.surface))
      }
      if d.selected.isEmpty { ErrorLine(text: "At least one page must stay selected.") }
      Button("Review what goes up") {
        request = app.bookletRequest(d)
      }
      .buttonStyle(.sandbag).disabled(d.selected.isEmpty)
      Button("Pick a different file") { draft = nil }.buttonStyle(.sandbagSecond)
    }
  }

  private func label(_ p: AppModel.BookletPage) -> String {
    switch p.state {
    case .selected: "Selected"
    case .leftOut: "Left out"
    case .noText: "No readable text"
    case .personal: "Looks personal. Left out."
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
    ScreenFrame(title: "Page \(page.number)", close: { done(false) }, closeLabel: "Close") {
      Label("Looks personal. This page stays out unless you remove the details.", systemImage: "exclamationmark.triangle.fill").font(T.small).foregroundStyle(T.p.error)
      Text(page.text).font(T.small).foregroundStyle(T.p.text).textSelection(.enabled)
      Button("Leave this page out") { done(true) }.buttonStyle(.sandbag)
    }
  }
}
