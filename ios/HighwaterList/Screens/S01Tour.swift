import SwiftUI

/// S1 Tour (first run only): three cards. Who it is for, what to do, what leaves.
struct TourScreen: View {
  @Environment(AppModel.self) private var app
  var done: () -> Void
  @State private var card = Launch.value("-tourCard").flatMap(Int.init) ?? 0

  private var deviceModel: Bool {
    switch app.gateState {
    case .ready, .missing(.modelDownloading): true
    default: false
    }
  }

  var body: some View {
    VStack(spacing: 0) {
      HStack {
        Spacer()
        Button("Skip") { app.log("tour_end", ["skipped": .word("1")]); done() }.buttonStyle(QuietButtonStyle())
      }
      .padding(.horizontal, T.edge)
      TabView(selection: $card) {
        cardView(0, picture: AnyView(PhoneOverRoom()), head: "Storm hit your home?", line: "List what you lost, room by room.").tag(0)
        cardView(1, picture: AnyView(PhotoWithRows(chip: deviceModel)), head: "No signal? Keep listing.",
                 line: deviceModel ? "This iPhone can read your notes itself." : "Type items by hand. Save photos as proof.").tag(1)
        cardView(2, picture: AnyView(RowsAndPhotos()), head: "You choose what leaves.",
                 line: "Photos stay here unless you send one. Your list is saved to your account.").tag(2)
      }
      .tabViewStyle(.page(indexDisplayMode: .never))
      HStack(spacing: 10) {
        ForEach(0..<3, id: \.self) { i in
          Capsule().fill(i == card ? T.p.main : T.p.line).frame(width: i == card ? 24 : 10, height: 10)
        }
      }
      .padding(.vertical, T.gap)
      .accessibilityElement(children: .ignore)
      .accessibilityLabel("Card \(card + 1) of 3")
      Button(card == 2 ? "Start" : "Next") {
        if card == 2 { done() } else { withAnimation { card += 1 } }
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
        picture.frame(maxWidth: .infinity, minHeight: 140)
        Text(head).font(T.title).foregroundStyle(T.p.text).multilineTextAlignment(.center)
        Text(line).font(T.body).foregroundStyle(T.p.secondText).multilineTextAlignment(.center)
      }
      .padding(.horizontal, T.edge)
      .padding(.top, T.gap * 2)
    }
  }
}
