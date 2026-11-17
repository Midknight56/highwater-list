import CryptoKit
import Foundation
import HighwaterLogic
import UIKit

extension AppModel {
  enum PhotoError: Error, Equatable { case notAnImage, tooBig, disk }

  static func sniff(_ data: Data) -> (mime: String, ext: String)? {
    let b = [UInt8](data.prefix(12))
    if b.count >= 3, b[0] == 0xFF, b[1] == 0xD8, b[2] == 0xFF { return ("image/jpeg", "jpg") }
    if b.count >= 8, b[0] == 0x89, b[1] == 0x50, b[2] == 0x4E, b[3] == 0x47 { return ("image/png", "png") }
    if b.count >= 12, b[4] == 0x66, b[5] == 0x74, b[6] == 0x79, b[7] == 0x70 {
      let brand = String(bytes: b[8..<12], encoding: .ascii) ?? ""
      if ["heic", "heix", "mif1"].contains(brand) { return ("image/heic", "heic") }
      if brand == "heif" { return ("image/heif", "heif") }
    }
    return nil
  }

  private func jpeg(_ image: UIImage, longest: CGFloat, quality: CGFloat) -> (Data, CGSize)? {
    let size = image.size
    let scale = min(1, longest / max(size.width, size.height))
    let target = CGSize(width: (size.width * scale).rounded(), height: (size.height * scale).rounded())
    let format = UIGraphicsImageRendererFormat.default()
    format.scale = 1
    format.opaque = true
    let out = UIGraphicsImageRenderer(size: target, format: format).image { _ in image.draw(in: CGRect(origin: .zero, size: target)) }
    return out.jpegData(compressionQuality: quality).map { ($0, target) }
  }

  func photoURL(_ relative: String) -> URL { folder.appending(path: relative) }

  /// Saves the original bytes first as evidence, untouched, with their hash. Then the display copy (longest side
  /// 2048, quality 85) and the thumbnail (320, quality 70) as separate files (16.A8). A failure shows "Photo was
  /// not saved" and nothing is linked.
  func addPhoto(data: Data, roomId: String) -> Result<PhotoRec, PhotoError> {
    guard let kind = Self.sniff(data), let image = UIImage(data: data) else { return .failure(.notAnImage) }
    let id = Dates.newId()
    let hash = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    guard let display = jpeg(image, longest: 2048, quality: 0.85), let thumb = jpeg(image, longest: 320, quality: 0.7) else { return .failure(.notAnImage) }
    let rec = PhotoRec(id: id, roomId: roomId, originalFile: "originals/\(id).\(kind.ext)", originalMime: kind.mime, originalBytes: data.count,
                       originalSha256: hash, file: "photos/\(id).jpg", thumbFile: "thumbs/\(id).jpg", width: Int(image.size.width), height: Int(image.size.height),
                       takenAt: Dates.stamp())
    do {
      for (rel, bytes) in [(rec.originalFile, data), (rec.file, display.0), (rec.thumbFile, thumb.0)] {
        let url = photoURL(rel)
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        try bytes.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
      }
    } catch {
      return .failure(.disk)
    }
    guard commit([("photo", rec.id, rec)]) else { return .failure(.disk) }
    log("photo_action_start", [:])
    return .success(rec)
  }

  func photo(_ id: String) -> PhotoRec? { photos.first { $0.id == id } }

  func thumbnail(_ id: String) -> UIImage? { photo(id).flatMap { UIImage(contentsOfFile: photoURL($0.thumbFile).path) } }

  func displayImage(_ id: String) -> UIImage? { photo(id).flatMap { UIImage(contentsOfFile: photoURL($0.file).path) } }

  func hasFile(_ id: String) -> Bool { photo(id).map { FileManager.default.fileExists(atPath: photoURL($0.originalFile).path) } ?? false }

  /// Where a photo is used: its room and every item that links it (S24).
  func links(of photoId: String) -> (room: Room?, items: [Item]) {
    (photo(photoId).flatMap { room($0.roomId) }, items.filter { $0.photoIds.contains(photoId) })
  }

  func unlink(photo photoId: String, from item: Item) {
    var i = item
    i.photoIds.removeAll { $0 == photoId }
    i.revision += 1
    i.updatedAt = Dates.stamp()
    commit([("item", i.id, i)])
  }

  /// Delete shows every link it breaks first; the file goes only after the link changes are saved.
  func deletePhoto(_ photoId: String) {
    guard let p = photo(photoId) else { return }
    let now = Dates.stamp()
    let put: [(kind: String, id: String, value: any Encodable)] = items.filter { $0.photoIds.contains(photoId) }.map { item in
      var i = item
      i.photoIds.removeAll { $0 == photoId }
      i.revision += 1
      i.updatedAt = now
      return ("item", i.id, i)
    }
    guard commit(put, remove: [("photo", photoId)]) else { return }
    for rel in [p.originalFile, p.file, p.thumbFile] { try? FileManager.default.removeItem(at: photoURL(rel)) }
  }

  /// A photo made in code, for screens and tests with no camera: a simple room scene.
  static func sampleRoomPhoto(seed: Int = 0) -> Data {
    let size = CGSize(width: 1200, height: 900)
    let wall: [UIColor] = [UIColor(red: 0.93, green: 0.82, blue: 0.62, alpha: 1), UIColor(red: 0.74, green: 0.86, blue: 0.9, alpha: 1)]
    let img = UIGraphicsImageRenderer(size: size).image { ctx in
      let c = ctx.cgContext
      wall[seed % 2].setFill()
      c.fill(CGRect(origin: .zero, size: size))
      UIColor(red: 0.45, green: 0.3, blue: 0.2, alpha: 1).setFill()
      c.fill(CGRect(x: 0, y: 640, width: 1200, height: 260))
      UIColor(red: 0.2, green: 0.35, blue: 0.5, alpha: 1).setFill()
      UIBezierPath(roundedRect: CGRect(x: 160, y: 430, width: 560, height: 240), cornerRadius: 40).fill()
      UIColor(red: 0.15, green: 0.28, blue: 0.4, alpha: 1).setFill()
      UIBezierPath(roundedRect: CGRect(x: 160, y: 360, width: 560, height: 120), cornerRadius: 40).fill()
      UIColor(red: 0.1, green: 0.1, blue: 0.12, alpha: 1).setFill()
      c.fill(CGRect(x: 800, y: 380, width: 300, height: 190))
      UIColor(red: 0.55, green: 0.8, blue: 0.9, alpha: 1).setFill()
      c.fill(CGRect(x: 812, y: 392, width: 276, height: 166))
      UIColor(red: 0.95, green: 0.7, blue: 0.2, alpha: 1).setFill()
      c.fillEllipse(in: CGRect(x: 880, y: 150, width: 150, height: 110))
      c.fill(CGRect(x: 950, y: 250, width: 10, height: 160))
    }
    return img.jpegData(compressionQuality: 0.9)!
  }
}
