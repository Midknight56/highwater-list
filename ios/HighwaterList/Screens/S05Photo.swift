import PhotosUI
import SwiftUI

/// A camera wrapper. The system camera needs no custom controls here.
struct CameraPicker: UIViewControllerRepresentable {
  var picked: (Data) -> Void

  func makeUIViewController(context: Context) -> UIImagePickerController {
    let c = UIImagePickerController()
    c.sourceType = .camera
    c.delegate = context.coordinator
    return c
  }

  func updateUIViewController(_ vc: UIImagePickerController, context: Context) {}
  func makeCoordinator() -> Coordinator { Coordinator(picked) }

  final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
    let picked: (Data) -> Void
    init(_ picked: @escaping (Data) -> Void) { self.picked = picked }

    func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
      if let image = info[.originalImage] as? UIImage, let data = image.jpegData(compressionQuality: 0.95) { picked(data) }
      picker.dismiss(animated: true)
    }

    func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { picker.dismiss(animated: true) }
  }
}

/// S5 Photo capture and review: one photo in, rows out, each one accepted by the person. On iPhone the device model
/// takes no image, so the card leads with "Type them", and "Review photo" reads one reviewed crop in the cloud.
struct PhotoScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let roomId: String

  enum Step { case start, saved, crop, reading, review, failed }
  @State private var step = Step.start
  @State private var photoId: String?
  @State private var pickerItem: PhotosPickerItem?
  @State private var showCamera = false
  @State private var crop = AppModel.Crop.whole
  @State private var cropFile: AppModel.CropFile?
  @State private var request: AppModel.SendRequest?
  @State private var proposalIds: [String] = []
  @State private var message: String?
  @State private var task: Task<Void, Never>?

  var body: some View {
    ScreenFrame(title: S.t("room.photo"), close: { task?.cancel(); nav.close() }) {
      if let photoId, let img = app.displayImage(photoId) {
        Image(uiImage: img).resizable().scaledToFill().frame(maxWidth: .infinity).frame(height: T.size.photoPreview).clipShape(RoundedRectangle(cornerRadius: T.radius.card))
          .accessibilityLabel("The photo you added")  // words-ok: no key
      }
      if let message { ErrorLine(text: message) }
      switch step {
      case .start: startView
      case .saved: savedView
      case .crop: cropView
      case .reading:
        ReadingMark()
        Button(S.t("common.stop")) { task?.cancel(); step = .saved }.buttonStyle(.sandbagSecond)
      case .review:
        Text("Check each row").font(T.bodyBold).foregroundStyle(T.p.text)  // words-ok: no key
        ProposalReview(ids: proposalIds) { nav.close() }
        Button(S.t("photo.add_row")) { if let r = app.addProposals([(S.t("item.title"), 1, "other", nil)], roomId: roomId, source: "typed", madeBy: "photo", photoIds: photoId.map { [$0] } ?? []).first { proposalIds.append(r.id) } }
          .buttonStyle(.sandbagSecond)
        Text(S.t("photo.more")).font(T.small).foregroundStyle(T.p.secondText)
      case .failed:
        failedView
      }
    }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; sendCrop(req) }, onNotNow: { request = nil; step = .saved })
        .environment(app)
    }
    .onAppear {
      #if DEBUG
      if Launch.demo, photoId == nil { add(AppModel.sampleRoomPhoto(seed: 1)) }
      #endif
    }
    .fullScreenCover(isPresented: $showCamera) { CameraPicker { add($0) }.ignoresSafeArea() }
    .onChange(of: pickerItem) { _, item in
      guard let item else { return }
      Task { if let data = try? await item.loadTransferable(type: Data.self) { add(data) } else { message = S.t("err.save") } }
    }
  }

  private var startView: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      Button { showCamera = true } label: { Label(S.t("photo.take"), systemImage: T.icon.camera) }
        .buttonStyle(.sandbag).disabled(!UIImagePickerController.isSourceTypeAvailable(.camera))
      PhotosPicker(selection: $pickerItem, matching: .images) { Label(S.t("photo.pick"), systemImage: T.icon.pickPhoto) }
        .buttonStyle(.sandbagSecond)
      if !UIImagePickerController.isSourceTypeAvailable(.camera) {
        Text("This device has no camera. Pick a photo instead.").font(T.small).foregroundStyle(T.p.secondText)  // words-ok: no key
      }
      #if DEBUG
      Button("Use a sample photo") { add(AppModel.sampleRoomPhoto(seed: app.photos.count)) }.buttonStyle(.sandbagSecond)  // words-ok: no key
      #endif
    }
  }

  private var savedView: some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.gap) {
        Text(S.t("photo.saved")).font(T.bodyBold).foregroundStyle(T.p.text)
        Button(S.t("photo.type_them")) { app.pendingPhotoLink = photoId; nav.sheet = .line(roomId) }.buttonStyle(.sandbag)
        if app.cloudPhotoOffered {
          Button(S.t("photo.review")) { step = .crop; app.log("crop_review_start", [:]) }.buttonStyle(.sandbagSecond)
        } else if app.online, !app.consent.cloudHelpOn {
          Text(S.t("booklet.cloud_off")).font(T.small).foregroundStyle(T.p.secondText)
        }
        Button(S.t("common.done")) { nav.close() }.buttonStyle(.sandbagSecond)
      }
    }
  }

  private var cropView: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      Text(S.t("photo.crop_title")).font(T.bodyBold).foregroundStyle(T.p.text)
      ChoiceRow(label: "Part of the photo", options: AppModel.Crop.allCases.map { ($0, $0.rawValue) }, selection: Binding(get: { crop }, set: { crop = $0 ?? .whole }))  // words-ok: no key
      Button("Review crop") {  // words-ok: no key
        guard let photoId, let file = app.makeCrop(photoId: photoId, crop: crop) else { message = "Could not make the crop."; return }  // words-ok: no key
        cropFile = file
        request = app.cropRequest(file)
      }
      .buttonStyle(.sandbag)
      Button(S.t("common.back")) { step = .saved }.buttonStyle(.sandbagSecond)
    }
  }

  private var failedView: some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.gap) {
        Text(message ?? S.t("photo.error")).font(T.bodyBold).foregroundStyle(T.p.text)
        Text(S.t("photo.saved")).font(T.small).foregroundStyle(T.p.secondText)
        Button(S.t("photo.type_them")) { app.pendingPhotoLink = photoId; nav.sheet = .line(roomId) }.buttonStyle(.sandbag)
        Button(S.t("common.done")) { nav.close() }.buttonStyle(.sandbagSecond)
      }
    }
  }

  private func add(_ data: Data) {
    switch app.addPhoto(data: data, roomId: roomId) {
    case let .success(p):
      photoId = p.id
      message = nil
      step = .saved
    case .failure:
      message = S.t("err.save")
    }
  }

  private func sendCrop(_ req: AppModel.SendRequest) {
    app.recordSend(req)
    app.log("crop_review_end", ["result": .word("send")])
    step = .reading
    guard let photoId else { return }
    task = Task {
      let r = await app.readCrop(photoId: photoId, roomId: roomId)
      switch r {
      case let .added(rows, _, note, _):
        proposalIds = rows.map(\.id)
        message = note
        step = rows.isEmpty ? .failed : .review
      case let .failed(text):
        message = text
        step = .failed
      case .needsSend: step = .saved
      }
    }
  }
}
