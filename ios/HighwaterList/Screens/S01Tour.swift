import SwiftUI

/// S1 Tour (first run only): three cards. Who it is for, what to do, what leaves.
struct TourScreen: View {
  @Environment(AppModel.self) private var app
  /// Skip passes true: tour_end is logged once, in finishTour, with skipped 1.
  var done: (_ skipped: Bool) -> Void
  @State private var card = Launch.value("-tourCard").flatMap(Int.init) ?? 0

  private var deviceModel: Bool {
    switch app.gateState {
    case .ready, .missing(.modelDownloading): true
    default: false
    }
  }

  var body: some View {
    VStack(spacing: T.space.none) {
      HStack {
        Spacer()
        Button(S.t("common.skip")) { done(true) }.buttonStyle(QuietButtonStyle())
      }
      .padding(.horizontal, T.edge)
      TabView(selection: $card) {
        cardView(0, picture: AnyView(PhoneOverRoom()), head: S.t("tour.1.title"), line: S.t("tour.1.line")).tag(0)
        cardView(1, picture: AnyView(PhotoWithRows(chip: deviceModel)), head: S.t("tour.2.title"),
                 line: deviceModel ? S.t("tour.2.line_model") : S.t("tour.2.line_none")).tag(1)
        cardView(2, picture: AnyView(RowsAndPhotos()), head: S.t("tour.3.title"),
                 line: S.t("tour.3.line")).tag(2)
      }
      .tabViewStyle(.page(indexDisplayMode: .never))
      HStack(spacing: T.space.menu) {
        ForEach(0..<3, id: \.self) { i in
          Capsule().fill(i == card ? T.p.main : T.p.line).frame(width: i == card ? T.size.tourDotCurrent : T.size.tourDot, height: T.size.tourDot)
        }
      }
      .padding(.vertical, T.gap)
      .accessibilityElement(children: .ignore)
      .accessibilityLabel(S.t("tour.card", ["n": card + 1, "total": 3]))
      Button(card == 2 ? S.t("common.start") : S.t("common.next")) {
        if card == 2 { done(false) } else { withAnimation { card += 1 } }
      }
      .buttonStyle(.sandbag)
      .padding(.horizontal, T.edge)
      .padding(.bottom, T.edge)
    }
    .background(T.p.background.ignoresSafeArea())
    .onAppear { app.log("tour_start", ["skipped": .word("0")]) }
  }

  private func cardView(_ i: Int, picture: AnyView, head: String, line: String) -> some View {
    ScrollView {
      VStack(spacing: T.gap * 2) {
        Spacer(minLength: T.gap * 3)
        picture.frame(maxWidth: .infinity, minHeight: T.size.tourPicture)
        Text(head).font(T.title).foregroundStyle(T.p.text).multilineTextAlignment(.center)
        Text(line).font(T.body).foregroundStyle(T.p.secondText).multilineTextAlignment(.center)
      }
      .padding(.horizontal, T.edge)
      .padding(.top, T.gap * 2)
    }
  }
}
