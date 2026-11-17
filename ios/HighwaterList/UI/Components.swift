import SwiftUI

// MARK: Signature: the high water line

/// One wavy line, a sine curve 3 high and 48 long per wave (spec 11c). It is in three places and nowhere else:
/// under the app mark, as the top edge of the hero card, and as the "Reading" mark.
nonisolated struct WaveShape: Shape {
  var phase: CGFloat = 0
  var amplitude: CGFloat = 3
  var wavelength: CGFloat = 48
  /// When true the path is closed down to the bottom of the rect, to fill the area under the wave.
  var filled = false

  var animatableData: CGFloat {
    get { phase }
    set { phase = newValue }
  }

  func path(in rect: CGRect) -> Path {
    var p = Path()
    let midY = filled ? rect.minY + amplitude : rect.midY
    var x: CGFloat = 0
    p.move(to: CGPoint(x: rect.minX, y: midY + amplitude * sin(phase * 2 * .pi)))
    while x <= rect.width {
      let y = midY + amplitude * sin((x / wavelength + phase) * 2 * .pi)
      p.addLine(to: CGPoint(x: rect.minX + x, y: y))
      x += 2
    }
    if filled {
      p.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
      p.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
      p.closeSubpath()
    }
    return p
  }
}

/// The wave line. It drifts sideways while `moving` (one wave every 1.2 seconds) and is still when the system asks
/// for reduced motion.
struct Waterline: View {
  var color: Color = T.p.main
  var width: CGFloat = 48
  var moving = false
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  var body: some View {
    if moving && !reduceMotion {
      TimelineView(.animation) { ctx in
        let t = ctx.date.timeIntervalSinceReferenceDate
        WaveShape(phase: CGFloat((t / 1.2).truncatingRemainder(dividingBy: 1)))
          .stroke(color, style: StrokeStyle(lineWidth: 2, lineCap: .round))
          .frame(width: width, height: 8)
      }
    } else {
      WaveShape().stroke(color, style: StrokeStyle(lineWidth: 2, lineCap: .round)).frame(width: width, height: 8)
    }
  }
}

/// "Reading" and "Writing": the line drifts while a model works.
struct ReadingMark: View {
  var word = "Reading"

  var body: some View {
    HStack(spacing: T.pad) {
      Waterline(color: T.p.deviceChip, width: 48, moving: true)
      Text(word).font(T.bodyBold).foregroundStyle(T.p.text)
    }
    .accessibilityElement(children: .combine)
    .accessibilityLabel(word)
  }
}

// MARK: Buttons

enum SandbagKind { case main, second, danger }

/// "Sandbag" button: 52 high, corner radius 14, a 2 pt darker bottom edge so it looks set down.
struct SandbagButtonStyle: ButtonStyle {
  var kind: SandbagKind = .main
  @Environment(\.isEnabled) private var enabled

  func makeBody(configuration: Configuration) -> some View {
    let fill: Color = kind == .main ? T.p.main : .clear
    let ink: Color = kind == .main ? T.p.mainText : (kind == .danger ? T.p.error : T.p.text)
    let edge: Color = kind == .main ? T.p.main.opacity(0.55) : (kind == .danger ? T.p.error.opacity(0.7) : T.p.line)
    configuration.label
      .font(T.button)
      .foregroundStyle(ink)
      .multilineTextAlignment(.center)
      .padding(.horizontal, T.pad * 2)
      .padding(.vertical, T.pad)
      .frame(minHeight: T.buttonHeight)
      .frame(maxWidth: .infinity)
      .background(
        ZStack {
          if kind == .main { RoundedRectangle(cornerRadius: T.corner).fill(Color.black.opacity(0.35)).offset(y: 2) }
          else { RoundedRectangle(cornerRadius: T.corner).stroke(edge, lineWidth: 2).offset(y: 2) }
          RoundedRectangle(cornerRadius: T.corner).fill(configuration.isPressed ? fill.opacity(0.85) : fill)
        }
      )
      .overlay(
        RoundedRectangle(cornerRadius: T.corner)
          .stroke(kind == .main ? Color.clear : edge, lineWidth: 2)
      )
      .opacity(enabled ? 1 : 0.45)
      .padding(.bottom, 2)
  }
}

extension ButtonStyle where Self == SandbagButtonStyle {
  static var sandbag: SandbagButtonStyle { SandbagButtonStyle() }
  static var sandbagSecond: SandbagButtonStyle { SandbagButtonStyle(kind: .second) }
  static var sandbagDanger: SandbagButtonStyle { SandbagButtonStyle(kind: .danger) }
}

/// A text button with no fill, for "Skip", "Cancel" and the like. At least 44 points tall.
struct QuietButtonStyle: ButtonStyle {
  func makeBody(configuration: Configuration) -> some View {
    configuration.label
      .font(T.bodyBold)
      .foregroundStyle(T.p.main)
      .frame(minWidth: 44, minHeight: 44)
      .opacity(configuration.isPressed ? 0.7 : 1)
  }
}

// MARK: Chips

enum ChipKind { case device, cloud, waiting, error, plain }

/// A pill, 28 high. Colour is never the only sign: every chip carries words.
struct ChipView: View {
  var text: String
  var kind: ChipKind = .plain
  var icon: String?

  var body: some View {
    let (bg, fg): (Color, Color) = switch kind {
    case .device: (T.p.deviceChip, T.p.deviceChipText)
    case .cloud: (T.p.cloudChip, T.p.cloudChipText)
    case .waiting: (T.p.waiting, T.p.waitingText)
    case .error: (T.p.error, T.p.background)
    case .plain: (T.p.raised, T.p.text)
    }
    HStack(spacing: 4) {
      if let icon { Image(systemName: icon).font(.system(size: 12, weight: .bold)) }
      Text(text).font(T.smallBold).lineLimit(1)
    }
    .foregroundStyle(fg)
    .padding(.horizontal, 12)
    .frame(minHeight: T.chipHeight)
    .background(Capsule().fill(bg))
    .accessibilityElement(children: .combine)
  }
}

/// "On this device" (sea glass) or "In the cloud" (sky). Typed and built in values show none.
struct SourceChip: View {
  enum Side { case device, cloud, unknown }
  var side: Side

  var body: some View {
    switch side {
    case .device: ChipView(text: "On this device", kind: .device, icon: "iphone")
    case .cloud: ChipView(text: "In the cloud", kind: .cloud, icon: "cloud")
    case .unknown: ChipView(text: "Source not reported", kind: .plain)
    }
  }
}

// MARK: Surfaces

struct CardBox<Content: View>: View {
  var raised = false
  @ViewBuilder var content: () -> Content

  var body: some View {
    content()
      .padding(T.gap)
      .frame(maxWidth: .infinity, alignment: .leading)
      .background(RoundedRectangle(cornerRadius: T.corner).fill(raised ? T.p.raised : T.p.surface))
      .overlay(RoundedRectangle(cornerRadius: T.corner).stroke(T.p.line, lineWidth: 1))
  }
}

/// A sand card for "Waiting for the cloud" and other waits.
struct WaitCard: View {
  var title: String
  var line: String?

  var body: some View {
    VStack(alignment: .leading, spacing: 4) {
      Text(title).font(T.bodyBold)
      if let line { Text(line).font(T.small) }
    }
    .foregroundStyle(T.p.waitingText)
    .padding(T.gap)
    .frame(maxWidth: .infinity, alignment: .leading)
    .background(RoundedRectangle(cornerRadius: T.corner).fill(T.p.waiting))
    .accessibilityElement(children: .combine)
  }
}

/// A plain error line at the place it happened, with an icon so colour is not the only sign.
struct ErrorLine: View {
  var text: String

  var body: some View {
    Label { Text(text).font(T.small) } icon: { Image(systemName: "exclamationmark.triangle.fill") }
      .foregroundStyle(T.p.error)
      .frame(maxWidth: .infinity, alignment: .leading)
      .accessibilityAddTraits(.isStaticText)
  }
}

struct SectionTitle: View {
  var text: String
  init(_ text: String) { self.text = text }

  var body: some View {
    Text(text).font(T.smallBold).foregroundStyle(T.p.secondText).textCase(.uppercase)
      .frame(maxWidth: .infinity, alignment: .leading).accessibilityAddTraits(.isHeader)
  }
}

/// Empty: one picture, one line, one button. Never a blank list.
struct EmptyStateView<Picture: View>: View {
  @ViewBuilder var picture: () -> Picture
  var line: String
  var button: String?
  var action: (() -> Void)?

  var body: some View {
    VStack(spacing: T.gap) {
      picture().frame(height: 120)
      Text(line).font(T.bodyBold).foregroundStyle(T.p.text).multilineTextAlignment(.center)
      if let button, let action { Button(button, action: action).buttonStyle(.sandbag) }
    }
    .frame(maxWidth: .infinity)
    .padding(.vertical, T.gap)
  }
}

// MARK: Fields

struct FieldBox<Content: View>: View {
  var label: String
  var error: String?
  @ViewBuilder var content: () -> Content

  var body: some View {
    VStack(alignment: .leading, spacing: 6) {
      Text(label).font(T.smallBold).foregroundStyle(T.p.secondText)
      content()
        .font(T.body)
        .foregroundStyle(T.p.text)
        .padding(.horizontal, T.gap)
        .frame(minHeight: 48, alignment: .leading)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 10).fill(T.p.surface))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(error == nil ? T.p.line : T.p.error, lineWidth: error == nil ? 1 : 2))
      if let error { ErrorLine(text: error) }
    }
  }
}

/// A text field with a hint that is never grey: the hint is the second text colour.
struct HintField: View {
  var label: String
  var hint: String
  @Binding var text: String
  var error: String?
  var keyboard: UIKeyboardType = .default
  var capitalization: TextInputAutocapitalization = .sentences

  var body: some View {
    FieldBox(label: label, error: error) {
      TextField("", text: $text, prompt: Text(hint).foregroundStyle(T.p.secondText))
        .keyboardType(keyboard)
        .textInputAutocapitalization(capitalization)
    }
  }
}

/// A horizontal row of choices. Chosen is filled with the main colour and marked with a check.
struct ChoiceRow<Value: Hashable>: View {
  var label: String
  var options: [(Value, String)]
  @Binding var selection: Value?

  var body: some View {
    VStack(alignment: .leading, spacing: 6) {
      Text(label).font(T.smallBold).foregroundStyle(T.p.secondText)
      FlowLayout(spacing: T.gap) {
        ForEach(options.indices, id: \.self) { i in
          let (value, title) = options[i]
          let chosen = selection == value
          Button { selection = value } label: {
            HStack(spacing: 4) {
              if chosen { Image(systemName: "checkmark").font(.system(size: 12, weight: .bold)) }
              Text(title).font(T.smallBold)
            }
            .foregroundStyle(chosen ? T.p.mainText : T.p.text)
            .padding(.horizontal, 14)
            .frame(minHeight: 44)
            .background(Capsule().fill(chosen ? T.p.main : T.p.surface))
            .overlay(Capsule().stroke(chosen ? Color.clear : T.p.line, lineWidth: 1))
          }
          .buttonStyle(.plain)
          .accessibilityAddTraits(chosen ? .isSelected : [])
        }
      }
    }
  }
}

/// Lays children left to right and wraps them, so a row of choices never scrolls sideways or clips.
struct FlowLayout: Layout {
  var spacing: CGFloat = 12

  func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
    arrange(proposal.width ?? 320, subviews).size
  }

  func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
    let r = arrange(bounds.width, subviews)
    for (i, frame) in r.frames.enumerated() {
      subviews[i].place(at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY + frame.minY), proposal: ProposedViewSize(frame.size))
    }
  }

  private func arrange(_ width: CGFloat, _ subviews: Subviews) -> (size: CGSize, frames: [CGRect]) {
    var frames: [CGRect] = []
    var x: CGFloat = 0
    var y: CGFloat = 0
    var rowH: CGFloat = 0
    var maxW: CGFloat = 0
    for s in subviews {
      let size = s.sizeThatFits(ProposedViewSize(width: width, height: nil))
      if x > 0, x + size.width > width {
        x = 0
        y += rowH + spacing
        rowH = 0
      }
      frames.append(CGRect(origin: CGPoint(x: x, y: y), size: size))
      x += size.width + spacing
      rowH = max(rowH, size.height)
      maxW = max(maxW, min(width, x - spacing))
    }
    return (CGSize(width: maxW, height: y + rowH), frames)
  }
}

// MARK: Screen frame

/// Every screen: the palette background, a title row with a back or close control, and scrolling content.
struct ScreenFrame<Content: View>: View {
  var title: String
  var close: (() -> Void)?
  var closeLabel = "Close"
  @ViewBuilder var content: () -> Content

  var body: some View {
    VStack(spacing: 0) {
      HStack(spacing: T.gap) {
        Text(title).font(T.title).foregroundStyle(T.p.text).accessibilityAddTraits(.isHeader)
        Spacer(minLength: 0)
        if let close { Button(closeLabel, action: close).buttonStyle(QuietButtonStyle()) }
      }
      .padding(.horizontal, T.edge)
      .padding(.top, T.pad)
      .frame(minHeight: 52)
      ScrollView {
        VStack(alignment: .leading, spacing: T.gap, content: content)
          .padding(.horizontal, T.edge)
          .padding(.bottom, T.edge)
      }
      .scrollDismissesKeyboard(.interactively)
    }
    .background(T.p.background.ignoresSafeArea())
  }
}
