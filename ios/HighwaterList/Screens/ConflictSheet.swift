import HybridKit
import SwiftUI

/// HW-IOS-GAPS 2.6, as web `Conflicts.tsx` and Android `ConflictSheet.kt`: "This item changed on another device."
/// Both versions are kept until the person picks one, so the sheet has no close and cannot be swiped away.
struct ConflictSheet: View {
  @Environment(AppModel.self) private var app
  var change: SyncChange
  @State private var busy = false

  var body: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      Text(S.t("conflict.line")).font(T.title).foregroundStyle(T.p.text).accessibilityAddTraits(.isHeader)
      let name = app.conflictName(change)
      if !name.isEmpty { Text(name).font(T.bodyBold).foregroundStyle(T.p.text).accessibilityIdentifier("conflict.name") }
      HStack(spacing: T.space.snug) {
        Button(S.t("conflict.mine")) { pick { guard await app.keepMine(change) else { return false }; await app.syncAccount(); return true } }
          .buttonStyle(.sandbag).accessibilityIdentifier("conflict.mine")
        Button(S.t("conflict.theirs")) { pick { await app.takeCloud(change) } }
          .buttonStyle(.sandbagSecond).accessibilityIdentifier("conflict.theirs")
      }
      .disabled(busy)
    }
    .padding(T.edge)
    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    .background(T.p.background.ignoresSafeArea())
    .presentationDetents([.medium])
    .interactiveDismissDisabled()
    .accessibilityIdentifier("conflict.sheet")
  }

  private func pick(_ run: @escaping () async -> Bool) {
    busy = true
    Task { _ = await run(); busy = false }
  }
}
