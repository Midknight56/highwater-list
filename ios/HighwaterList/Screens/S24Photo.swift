import CryptoKit
import PhotosUI
import SwiftUI

/// S24 Photo: one photo as evidence. The original at full size with pinch zoom, when it was added, and what it links.
struct PhotoViewScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let photoId: String
  @State private var scale: CGFloat = 1
  @State private var confirmDelete = false
  @State private var pick: PhotosPickerItem?
  @State private var message: String?

  var body: some View {
    ScreenFrame(title: S.t("viewer.title"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      if let p = app.photo(photoId) {
        if app.hasFile(photoId), let img = UIImage(contentsOfFile: app.photoURL(p.originalFile).path) ?? app.displayImage(photoId) {
          Image(uiImage: img).resizable().scaledToFit().scaleEffect(scale)
            .gesture(MagnificationGesture().onChanged { scale = max(1, min(5, $0)) })
            .frame(maxWidth: .infinity).clipShape(RoundedRectangle(cornerRadius: T.radius.card))
            .accessibilityLabel("The original photo. Pinch to zoom.")  // words-ok: no key
        } else {
          CardBox {
            VStack(alignment: .leading, spacing: T.gap) {
              Text(S.t("viewer.elsewhere")).font(T.bodyBold).foregroundStyle(T.p.text)
              PhotosPicker(selection: $pick, matching: .images) { Text(S.t("viewer.add_here")) }.buttonStyle(.sandbag)
            }
          }
        }
        if let message { ErrorLine(text: message) }
        Text(S.t("viewer.added", ["date": Dates.localStamp(p.takenAt)])).font(T.moneyNote).foregroundStyle(T.p.secondText)
        let links = app.links(of: photoId)
        VStack(alignment: .leading, spacing: T.space.tight) {
          SectionTitle(S.t("viewer.linked"))
          Text("\(S.t("item.room")): \(links.room?.name ?? "-")").font(T.body).foregroundStyle(T.p.text)
          ForEach(links.items) { i in
            HStack {
              Text(i.name).font(T.body).foregroundStyle(T.p.text)
              Spacer()
              Button(S.t("viewer.unlink")) { app.unlink(photo: photoId, from: i) }.buttonStyle(QuietButtonStyle())
            }
          }
          if links.items.isEmpty { Text("No items yet.").font(T.small).foregroundStyle(T.p.secondText) }  // words-ok: no key
        }
        ShareLink(item: app.photoURL(p.originalFile)) { Label(S.t("viewer.export"), systemImage: T.icon.share) }.buttonStyle(.sandbagSecond)
        Text(S.t("export.leaves")).font(T.small).foregroundStyle(T.p.secondText)
        Button(S.t("viewer.delete")) { confirmDelete = true }.buttonStyle(.sandbagDanger)
      } else {
        Text(S.t("viewer.elsewhere")).font(T.body).foregroundStyle(T.p.text)
      }
    }
    .onChange(of: pick) { _, item in
      guard let item, let p = app.photo(photoId) else { return }
      Task {
        guard let data = try? await item.loadTransferable(type: Data.self) else { return }
        let hash = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
        if hash == p.originalSha256 {
          try? FileManager.default.createDirectory(at: app.photoURL(p.originalFile).deletingLastPathComponent(), withIntermediateDirectories: true)
          try? data.write(to: app.photoURL(p.originalFile))
          message = nil
        } else { message = S.t("viewer.wrong_file") }
      }
    }
    .alert(S.t("viewer.delete"), isPresented: $confirmDelete) {
      Button(S.t("common.delete"), role: .destructive) { app.deletePhoto(photoId); nav.close() }
      Button(S.t("common.cancel"), role: .cancel) {}
    } message: {
      let links = app.links(of: photoId)
      Text(S.t("viewer.delete_ask", ["n": links.items.count]) + (links.items.isEmpty ? "" : "\n" + links.items.map(\.name).joined(separator: ", ")))
    }
  }
}
