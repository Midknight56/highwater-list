import SwiftUI

/// The app mark and the simple vector scenes (tour cards, empty states, icon). Drawn in code in the palette: no
/// stock art, no brand marks.

/// A house outline crossed by the high water line at two thirds of its height, with three short list bars above the
/// line. Amber and foam on storm navy.
struct AppMark: View {
  var size: CGFloat = 28
  var background: Color? = nil
  var line: Color = T.p.main
  var ink: Color = T.p.text
  /// A full square, for the icon: the system makes the corners.
  var square = false

  var body: some View {
    Canvas { ctx, s in
      let w = s.width
      let h = s.height
      if let background { ctx.fill(Path(roundedRect: CGRect(origin: .zero, size: s), cornerRadius: square ? 0 : w * 0.22), with: .color(background)) }
      let pad = w * 0.18
      let roofY = h * 0.18
      let baseY = h * 0.86
      var house = Path()
      house.move(to: CGPoint(x: pad, y: h * 0.48))
      house.addLine(to: CGPoint(x: w / 2, y: roofY))
      house.addLine(to: CGPoint(x: w - pad, y: h * 0.48))
      house.move(to: CGPoint(x: pad + w * 0.06, y: h * 0.44))
      house.addLine(to: CGPoint(x: pad + w * 0.06, y: baseY))
      house.addLine(to: CGPoint(x: w - pad - w * 0.06, y: baseY))
      house.addLine(to: CGPoint(x: w - pad - w * 0.06, y: h * 0.44))
      ctx.stroke(house, with: .color(ink), style: StrokeStyle(lineWidth: max(1.5, w * 0.06), lineCap: .round, lineJoin: .round))
      // list bars above the line
      for i in 0..<3 {
        let y = h * (0.46 + CGFloat(i) * 0.08)
        let len = w * (i == 0 ? 0.3 : (i == 1 ? 0.24 : 0.18))
        var bar = Path()
        bar.move(to: CGPoint(x: w * 0.34, y: y))
        bar.addLine(to: CGPoint(x: w * 0.34 + len, y: y))
        ctx.stroke(bar, with: .color(ink), style: StrokeStyle(lineWidth: max(1.2, w * 0.04), lineCap: .round))
      }
      // the high water line at two thirds of the height
      var wave = Path()
      let y0 = h * 0.74
      var x = pad * 0.6
      var first = true
      while x <= w - pad * 0.6 {
        let pt = CGPoint(x: x, y: y0 + sin(((x - pad * 0.6) / (w * 0.22)) * .pi * 2) * h * 0.035)
        if first { wave.move(to: pt); first = false } else { wave.addLine(to: pt) }
        x += 1
      }
      ctx.stroke(wave, with: .color(line), style: StrokeStyle(lineWidth: max(2, w * 0.07), lineCap: .round))
    }
    .frame(width: size, height: size)
    .accessibilityHidden(true)
  }
}

/// A tiny drawn room: floor, a sofa and a lamp. Used by empty states.
struct RoomScene: View {
  var water = false

  var body: some View {
    Canvas { ctx, s in
      let w = s.width
      let h = s.height
      ctx.fill(Path(CGRect(x: 0, y: h * 0.72, width: w, height: h * 0.28)), with: .color(T.p.raised))
      ctx.fill(Path(roundedRect: CGRect(x: w * 0.12, y: h * 0.42, width: w * 0.5, height: h * 0.3), cornerRadius: 10), with: .color(T.p.line))
      ctx.fill(Path(roundedRect: CGRect(x: w * 0.12, y: h * 0.3, width: w * 0.5, height: h * 0.18), cornerRadius: 10), with: .color(T.p.deviceChip.opacity(0.85)))
      ctx.fill(Path(ellipseIn: CGRect(x: w * 0.72, y: h * 0.18, width: w * 0.16, height: h * 0.14)), with: .color(T.p.main))
      ctx.fill(Path(CGRect(x: w * 0.795, y: h * 0.32, width: 3, height: h * 0.4)), with: .color(T.p.text))
      if water {
        var wave = Path()
        let y0 = h * 0.56
        var x: CGFloat = 0
        wave.move(to: CGPoint(x: 0, y: y0))
        while x <= w { wave.addLine(to: CGPoint(x: x, y: y0 + sin(x / 24 * .pi) * 3)); x += 2 }
        ctx.stroke(wave, with: .color(T.p.main), style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
      }
    }
    .frame(width: 160, height: 110)
    .accessibilityHidden(true)
  }
}

/// Tour card 1: a phone held over a wet room.
struct PhoneOverRoom: View {
  var body: some View {
    ZStack {
      RoomScene(water: true).scaleEffect(1.2).opacity(0.9)
      RoundedRectangle(cornerRadius: 14).fill(T.p.background).frame(width: 70, height: 118)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(T.p.text, lineWidth: 3))
        .overlay(VStack(spacing: 6) {
          RoundedRectangle(cornerRadius: 3).fill(T.p.main).frame(width: 40, height: 6)
          RoundedRectangle(cornerRadius: 3).fill(T.p.line).frame(width: 40, height: 6)
          RoundedRectangle(cornerRadius: 3).fill(T.p.line).frame(width: 30, height: 6)
        })
        .offset(x: 50, y: 10)
    }
    .frame(height: 140)
    .accessibilityHidden(true)
  }
}

/// Tour card 2: a photo with rows under it and a chip.
struct PhotoWithRows: View {
  var chip: Bool

  var body: some View {
    VStack(spacing: 8) {
      RoomScene().frame(width: 150, height: 74).clipShape(RoundedRectangle(cornerRadius: 10)).scaleEffect(0.9)
      ForEach(["Sofa", "Floor lamp"], id: \.self) { n in  // words-ok: picture text
        HStack {
          Text(n).font(T.smallBold).foregroundStyle(T.p.text)
          Spacer()
          if chip { ChipView(text: S.t("chip.device"), kind: .device) }
        }
        .padding(.horizontal, 10).frame(width: 220, height: 32)
        .background(RoundedRectangle(cornerRadius: 8).fill(T.p.surface))
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(T.p.line))
      }
    }
    .accessibilityHidden(true)
  }
}

/// Tour card 3: a small box of rows next to a big box of photos.
struct RowsAndPhotos: View {
  var body: some View {
    HStack(alignment: .bottom, spacing: 16) {
      VStack(spacing: 4) {
        Text("Sent").font(T.smallBold).foregroundStyle(T.p.cloudChip)
        RoundedRectangle(cornerRadius: 8).fill(T.p.cloudChip).frame(width: 52, height: 40)
          .overlay(VStack(spacing: 4) { ForEach(0..<3, id: \.self) { _ in RoundedRectangle(cornerRadius: 2).fill(T.p.background).frame(width: 34, height: 4) } })
      }
      VStack(spacing: 4) {
        Text("Stays here").font(T.smallBold).foregroundStyle(T.p.deviceChip)  // words-ok: picture text
        RoundedRectangle(cornerRadius: 8).fill(T.p.deviceChip).frame(width: 130, height: 96)
          .overlay(RoomScene().scaleEffect(0.55).clipped())
      }
    }
    .frame(height: 140)
    .accessibilityHidden(true)
  }
}

/// The walkthrough room photo drawn in code, for screens and tests with no camera. Its colours are part of the theme.
enum WalkthroughPhoto {
  static let size = CGSize(width: 1200, height: 900)
  static let walls: [UIColor] = [UIColor(red: 0.93, green: 0.82, blue: 0.62, alpha: 1), UIColor(red: 0.74, green: 0.86, blue: 0.9, alpha: 1)]
  static let floor = UIColor(red: 0.45, green: 0.3, blue: 0.2, alpha: 1)
  static let sofaSeat = UIColor(red: 0.2, green: 0.35, blue: 0.5, alpha: 1)
  static let sofaBack = UIColor(red: 0.15, green: 0.28, blue: 0.4, alpha: 1)
  static let window = UIColor(red: 0.1, green: 0.1, blue: 0.12, alpha: 1)
  static let sky = UIColor(red: 0.55, green: 0.8, blue: 0.9, alpha: 1)
  static let lamp = UIColor(red: 0.95, green: 0.7, blue: 0.2, alpha: 1)

  static func room(seed: Int = 0) -> Data {
    let img = UIGraphicsImageRenderer(size: size).image { ctx in
      let c = ctx.cgContext
      walls[seed % 2].setFill()
      c.fill(CGRect(origin: .zero, size: size))
      floor.setFill()
      c.fill(CGRect(x: 0, y: 640, width: 1200, height: 260))
      sofaSeat.setFill()
      UIBezierPath(roundedRect: CGRect(x: 160, y: 430, width: 560, height: 240), cornerRadius: 40).fill()
      sofaBack.setFill()
      UIBezierPath(roundedRect: CGRect(x: 160, y: 360, width: 560, height: 120), cornerRadius: 40).fill()
      window.setFill()
      c.fill(CGRect(x: 800, y: 380, width: 300, height: 190))
      sky.setFill()
      c.fill(CGRect(x: 812, y: 392, width: 276, height: 166))
      lamp.setFill()
      c.fillEllipse(in: CGRect(x: 880, y: 150, width: 150, height: 110))
      c.fill(CGRect(x: 950, y: 250, width: 10, height: 160))
    }
    return img.jpegData(compressionQuality: 0.9)!
  }
}
