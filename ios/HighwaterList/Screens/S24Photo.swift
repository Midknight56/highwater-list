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
    ScreenFrame(title: "Photo", close: { nav.close() }, closeLabel: "Back") {
      if let p = app.photo(photoId) {
        if app.hasFile(photoId), let img = UIImage(contentsOfFile: app.photoURL(p.originalFile).path) ?? app.displayImage(photoId) {
          Image(uiImage: img).resizable().scaledToFit().scaleEffect(scale)
            .gesture(MagnificationGesture().onChanged { scale = max(1, min(5, $0)) })
            .frame(maxWidth: .infinity).clipShape(RoundedRectangle(cornerRadius: T.corner))
            .accessibilityLabel("The original photo. Pinch to zoom.")
        } else {
          CardBox {
            VStack(alignment: .leading, spacing: T.gap) {
              Text("Photo is on another device").font(T.bodyBold).foregroundStyle(T.p.text)
              PhotosPicker(selection: $pick, matching: .images) { Text("Add it here") }.buttonStyle(.sandbag)
            }
          }
        }
        if let message { ErrorLine(text: message) }
        Text("Added \(Dates.localStamp(p.takenAt))").font(T.money(13)).foregroundStyle(T.p.secondText)
        let links = app.links(of: photoId)
        VStack(alignment: .leading, spacing: 4) {
          SectionTitle("Linked to")
          Text("Room: \(links.room?.name ?? "none")").font(T.body).foregroundStyle(T.p.text)
          ForEach(links.items) { i in
            HStack {
              Text(i.name).font(T.body).foregroundStyle(T.p.text)
              Spacer()
              Button("Remove link") { app.unlink(photo: photoId, from: i) }.buttonStyle(QuietButtonStyle())
            }
          }
          if links.items.isEmpty { Text("No items yet.").font(T.small).foregroundStyle(T.p.secondText) }
        }
        ShareLink(item: app.photoURL(p.originalFile)) { Label("Export original", systemImage: "square.and.arrow.up") }.buttonStyle(.sandbagSecond)
        Text("This file leaves the device when you share it.").font(T.small).foregroundStyle(T.p.secondText)
        Button("Delete photo") { confirmDelete = true }.buttonStyle(.sandbagDanger)
      } else {
        Text("This photo is no longer here.").font(T.body).foregroundStyle(T.p.text)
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
        } else { message = "That is a different photo." }
      }
    }
    .alert("Delete this photo?", isPresented: $confirmDelete) {
      Button("Delete", role: .destructive) { app.deletePhoto(photoId); nav.close() }
      Button("Cancel", role: .cancel) {}
    } message: {
      let links = app.links(of: photoId)
      Text(links.items.isEmpty ? "No item links break." : "These links break: " + links.items.map(\.name).joined(separator: ", "))
    }
  }
}
