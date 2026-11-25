import HighwaterLogic
import SwiftUI

/// S11 Policy: the limits and dates that govern this claim, each with the policy's own words.
struct PolicyScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var showLeft = false

  var body: some View {
    @Bindable var nav = nav
    NavigationStack(path: $nav.policyPath) {
      ScrollView {
        VStack(alignment: .leading, spacing: T.gap) {
          pageCard
          bookletCard
          limits
          dates
          other
          HStack(spacing: T.gap) {
            Button(S.t("policy.add_limit")) { nav.sheet = .typedRule("sub_limit") }.buttonStyle(.sandbagSecond)
            Button(S.t("policy.add_date")) { nav.sheet = .typedRule("deadline") }.buttonStyle(.sandbagSecond)
          }
          if app.cards.isEmpty && app.page == nil { Text(S.t("policy.empty")).font(T.body).foregroundStyle(T.p.secondText) }
        }
        .padding(.horizontal, T.edge)
        .padding(.bottom, T.edge)
      }
      .background(T.p.background)
      .toolbar(.hidden, for: .navigationBar)
      .navigationDestination(for: String.self) { id in RuleCardScreen(cardId: id) }
    }
    .task {
      await app.applyFinishedJobs()
      #if DEBUG
      if Launch.demoLeftSheet, app.lastBooklet?.left.isEmpty == false { showLeft = true }
      #endif
    }
    .sheet(isPresented: $showLeft) {
      LeftOutSheet(title: S.t("booklet.left_title"), entries: app.lastBooklet?.leftEntries ?? [], id: "booklet.left_sheet") { showLeft = false }
    }
  }

  private var pageCard: some View {
    Button { nav.sheet = .page } label: {
      CardBox {
        VStack(alignment: .leading, spacing: T.space.snug) {
          // Side by side when they fit; at large text the chip goes under the title, whole.
          ViewThatFits(in: .horizontal) {
            HStack {
              Text(S.t("policy.page")).font(T.bodyBold).foregroundStyle(T.p.text)
              Spacer()
              ChipView(text: S.t("policy.stays"), kind: .device, icon: T.icon.lock)
            }
            VStack(alignment: .leading, spacing: T.space.snug) {
              Text(S.t("policy.page")).font(T.bodyBold).foregroundStyle(T.p.text)
              ChipView(text: S.t("policy.stays"), kind: .device, icon: T.icon.lock)
            }
          }
          if let p = app.page {
            Text([p.insuredName, p.policyNumber.isEmpty ? "" : "\(S.t("page.policy_number")) \(p.policyNumber)"].filter { !$0.isEmpty }.joined(separator: ", ")).font(T.small).foregroundStyle(T.p.text)
            if let c = app.contentsLimit {
              Text(app.limitWords(label: S.t("policy.contents_limit"), status: c.status, listed: c.listed, limit: c.limit)).font(T.small).foregroundStyle(tone(c.status))
            }
          } else {
            Text(S.t("policy.add_page")).font(T.small).foregroundStyle(T.p.secondText)
          }
        }
      }
    }
    .buttonStyle(.plain)
  }

  private func tone(_ s: LimitStatus) -> Color { s.kind == .over ? T.p.error : (s.kind == .at ? T.p.waiting : T.p.deviceChip) }

  private var bookletCard: some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.pad) {
        Text(S.t("policy.booklet")).font(T.bodyBold).foregroundStyle(T.p.text)
        if let job = app.jobs.last(where: { $0.kind == "booklet" && $0.status != .removed }), job.status != .done {
          if let note = app.jobNote(job) {
            // R10: the app closed mid send; it may have reached the cloud. Only Try now sends it again.
            Text(note).font(T.small).foregroundStyle(T.p.error).accessibilityIdentifier("booklet.uncertain")
            Button(S.t("ledger.try_now")) { Task { await app.tryNow(job.id) } }.buttonStyle(.sandbag)
              .accessibilityIdentifier("booklet.try_now")
          } else if job.status == .failed {
            Text(S.t("booklet.failed")).font(T.small).foregroundStyle(T.p.error)
          } else if job.status == .blocked {
            // Kit V48: still refused after the one sign in refresh. Try now takes it back to waiting.
            Text(app.jobState(job)).font(T.small).foregroundStyle(T.p.error)
            Button(S.t("ledger.try_now")) { Task { await app.tryNow(job.id) } }.buttonStyle(.sandbag)
              .accessibilityIdentifier("booklet.try_now")
          } else {
            WaitCard(title: job.status == .waitingQuota ? S.t("wait.cloud_saved", ["time": Dates.clock(job.nextTryAt)]) : app.jobState(job))
          }
        } else if let o = app.lastBooklet {
          // A count of rules left out opens the list of each one and why.
          if o.left.isEmpty { Text(o.words).font(T.small).foregroundStyle(T.p.text) }
          else { LeftOutLine(text: o.words, id: "booklet.left_out") { showLeft = true } }
        }
        Button(S.t("policy.add_booklet")) { nav.sheet = .booklet }.buttonStyle(.sandbag)
        Text(S.t("policy.review_booklet")).font(T.small).foregroundStyle(T.p.secondText)
      }
    }
  }

  private var limits: some View {
    VStack(alignment: .leading, spacing: T.space.cozy) {
      SectionTitle(S.t("policy.limits"))
      if let c = app.contentsLimit {
        CardBox { Text(app.limitWords(label: S.t("policy.contents_limit"), status: c.status, listed: c.listed, limit: c.limit)).font(T.small).foregroundStyle(tone(c.status)) }
      }
      ForEach(app.limits) { l in
        Button { nav.policyPath = [l.card.id] } label: {
          CardBox { Text(app.limitWords(l)).font(T.small).foregroundStyle(l.result?.status.kind == .over ? T.p.error : T.p.text).multilineTextAlignment(.leading) }
        }
        .buttonStyle(.plain)
      }
      let waiting = app.cards.filter { $0.kind == "sub_limit" && !$0.inUse }
      ForEach(waiting) { c in cardRow(c) }
      if app.limits.isEmpty && waiting.isEmpty && app.contentsLimit == nil { Text(S.t("policy.empty")).font(T.small).foregroundStyle(T.p.secondText) }
    }
  }

  private var dates: some View {
    VStack(alignment: .leading, spacing: T.space.cozy) {
      SectionTitle(S.t("policy.dates"))
      ForEach(app.dues) { d in
        Button { nav.policyPath = [d.card.id] } label: {
          CardBox {
            VStack(alignment: .leading, spacing: T.space.hair) {
              Text(d.card.title).font(T.bodyBold).foregroundStyle(T.p.text)
              Text(d.due.due.map { "\(Dates.medium($0)), \(d.due.words.lowercased())" } ?? d.due.words).font(T.small)
                .foregroundStyle(d.due.left.map { DueDates.tone($0) == .flare ? T.p.error : (DueDates.tone($0) == .amber ? T.p.waiting : T.p.text) } ?? T.p.text)
            }
          }
        }
        .buttonStyle(.plain)
      }
      ForEach(app.cards.filter { $0.kind == "deadline" && !$0.inUse }) { c in cardRow(c) }
      if !app.cards.contains(where: { $0.kind == "deadline" }) { Text(S.t("policy.no_dates")).font(T.small).foregroundStyle(T.p.secondText) }
    }
  }

  private var other: some View {
    let rest = app.cards.filter { !["sub_limit", "deadline"].contains($0.kind) }
    return Group {
      if !rest.isEmpty {
        VStack(alignment: .leading, spacing: T.space.cozy) {
          SectionTitle(S.t("policy.other"))
          ForEach(rest) { c in cardRow(c) }
        }
      }
    }
  }

  private func cardRow(_ c: RuleCard) -> some View {
    Button { nav.policyPath = [c.id] } label: {
      CardBox {
        HStack {
          VStack(alignment: .leading, spacing: T.space.hair) {
            Text(c.title).font(T.bodyBold).foregroundStyle(T.p.text)
            Text(c.origin == "typed" ? S.t("policy.typed") : S.t("card.use")).font(T.small).foregroundStyle(T.p.secondText)
          }
          Spacer()
          SymbolIcon(T.icon.chevronRight).foregroundStyle(T.p.link)
        }
      }
    }
    .buttonStyle(.plain)
  }
}

/// S14 Rule card: one rule, its exact words, and whether it applies. Until "Use this rule" is tapped the rule does not
/// change any number.
struct RuleCardScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let cardId: String
  @State private var read = false
  @State private var ticked = false
  @State private var amountText = ""
  @State private var daysText = ""
  @State private var dateText = ""
  @State private var picking = false
  @State private var keyboardUp = false

  @Environment(\.dynamicTypeSize) private var typeSize
  private var useScrolls: Bool { typeSize.isAccessibilitySize || keyboardUp }
  private var card: RuleCard? { app.card(cardId) }

  var body: some View {
    VStack(spacing: T.space.none) {
      HStack {
        Button { nav.policyPath = [] } label: { IconButtonFace(icon: T.icon.chevronLeft) }.foregroundStyle(T.p.link).accessibilityLabel(S.t("common.back"))
        Text("Rule").font(T.title).foregroundStyle(T.p.text)
        Spacer()
      }
      .padding(.horizontal, T.pad)
      if let c = card {
        PointingScroll {
          VStack(alignment: .leading, spacing: T.gap) {
            content(c)
            // Let the card use the whole scroll area at large text sizes and while editing.
            if useScrolls { useBar(c) }
          }
          .padding(.horizontal, T.edge).padding(.bottom, T.edge)
        } bar: {
          if !useScrolls { useBar(c) }
        }
      } else {
        Text(S.t("card.gone")).foregroundStyle(T.p.text)
      }
    }
    .background(T.p.background)
    .toolbar(.hidden, for: .navigationBar)
    .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillShowNotification)) { _ in keyboardUp = true }
    .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardDidHideNotification)) { _ in keyboardUp = false }
    .onAppear {
      guard let c = card else { return }
      amountText = c.amountMinor.map { Money.plainAmount($0, places: app.places) } ?? ""
      daysText = c.days.map(String.init) ?? ""
      dateText = c.exactDueDate ?? ""
      ticked = c.inUse
      read = c.inUse || c.quote == nil
    }
  }

  private func content(_ c: RuleCard) -> some View {
    VStack(alignment: .leading, spacing: T.gap) {
      Text(c.title).font(T.title).foregroundStyle(T.p.text)
      HStack(spacing: T.gap) {
        ChipView(text: c.kind.replacingOccurrences(of: "_", with: " "), kind: .plain)
        if c.origin == "cloud" { ChipView(text: S.t("chip.cloud"), kind: .cloud, icon: T.icon.cloud) } else { ChipView(text: S.t("policy.typed"), kind: .plain) }
      }
      HintField(label: S.t("card.title_field"), hint: c.title, text: Binding(get: { c.title }, set: { t in
        let v = String(t.prefix(80))
        if !v.trimmingCharacters(in: .whitespaces).isEmpty { var x = c; x.title = v; app.saveCard(x) }
      }))
      if let q = c.quote {
        VStack(alignment: .leading, spacing: T.space.snug) {
          Text("\u{201C}\(q)\u{201D}").font(T.body).foregroundStyle(T.p.text).textSelection(.enabled)
            .padding(T.gap).frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.raised))
            .overlay(alignment: .leading) { Rectangle().fill(T.p.main).frame(width: T.size.accentBar).clipShape(RoundedRectangle(cornerRadius: T.radius.accent)) }
          Text(pageWords(c)).font(T.moneyNote).foregroundStyle(T.p.secondText)
          Text(S.t("card.found")).font(T.small).foregroundStyle(T.p.secondText)
          Button { read.toggle() } label: { checkRow(S.t("card.read_quote"), read) }.buttonStyle(.plain).pointTarget("card.read")
        }
      }
      if c.kind == "sub_limit" { limitFields(c) } else if c.kind == "deadline" { dateFields(c) }
      if c.edited { Text(S.t("card.edited")).font(T.smallBold).foregroundStyle(T.p.waitWords) }
      Button { ticked.toggle() } label: { checkRow(S.t("card.tick"), ticked) }.buttonStyle(.plain).pointTarget("card.tick")
      Button(S.t("card.not_mine")) { app.notMine(c); nav.policyPath = [] }.buttonStyle(.sandbagSecond)
      if c.origin == "typed" { Button(S.t("common.delete")) { app.deleteCard(c); nav.policyPath = [] }.buttonStyle(.sandbagDanger) }
    }
  }

  private func pageWords(_ c: RuleCard) -> String {
    guard let p = c.page else { return "" }
    if let e = c.endPage, e != p { return S.t("card.pages", ["a": p, "b": e]) }
    return S.t("card.page", ["n": p])
  }

  private func checkRow(_ text: String, _ on: Bool) -> some View {
    HStack(alignment: .top, spacing: T.gap) {
      SymbolIcon(on ? T.icon.checkboxOn : T.icon.checkboxOff).font(T.glyph.checkbox).foregroundStyle(T.p.link)
      Text(text).font(T.body).foregroundStyle(T.p.text).multilineTextAlignment(.leading)
    }
    .frame(minHeight: T.size.touch, alignment: .leading)
    .accessibilityAddTraits(on ? .isSelected : [])
  }

  private func edited(_ c: RuleCard) -> Bool {
    if c.kind == "sub_limit" { return Money.parseOrNil(amountText, places: app.places) != c.amountMinor && c.origin == "cloud" }
    return false
  }

  /// The card with the screen's typed values applied, not saved yet.
  private func current(_ c: RuleCard) -> RuleCard {
    var x = c
    if c.kind == "sub_limit" { x.amountMinor = Money.parseOrNil(amountText, places: app.places, max: 199_799_998_002_000) }
    if c.kind == "deadline" {
      if x.dateMode == "calendar_days" { x.days = Int(daysText) }
      if x.dateMode == "exact_date" { x.exactDueDate = dateText.isEmpty ? nil : dateText }
    }
    return x
  }

  /// "Use this rule" and, when it is greyed, what is missing.
  private func useBar(_ c: RuleCard) -> some View {
    let canUse = read && app.canUse(current(c), ticked: ticked)
    return MainButton(title: S.t("card.use"), id: "card.use", why: canUse ? nil : whyNot(c), fix: .point(whyTarget(c))) {
      var x = current(c); x.edited = x.edited || edited(c); app.useRule(x); nav.policyPath = []
    }
    .padding(.horizontal, T.edge).padding(.vertical, T.pad)
    .frame(maxWidth: .infinity)
    .background(T.p.background)
  }

  /// The field or row `whyNot` names, so a tap on the greyed button goes there.
  private func whyTarget(_ c: RuleCard) -> String {
    if !read { return "card.read" }
    if !ticked { return "card.tick" }
    return c.kind == "sub_limit" ? "card.amount" : "card.date"
  }

  private func whyNot(_ c: RuleCard) -> String {
    app.ruleWhyKey(c, read: read, ticked: ticked).map { S.t($0) } ?? ""
  }

  // MARK: Limit

  private func limitFields(_ c: RuleCard) -> some View {
    VStack(alignment: .leading, spacing: T.gap) {
      if let t = c.amountText { Text(S.t("card.wrote", ["text": t])).font(T.small).foregroundStyle(T.p.secondText) }
      HintField(label: S.t("card.amount"), hint: "1500.00", text: Binding(get: { amountText }, set: { amountText = $0; app.editCardAmount(c, text: $0) }), keyboard: .decimalPad).pointTarget("card.amount")
      ChoiceRow(label: S.t("card.applies"), options: [("whole_claim", S.t("card.whole")), ("selected_items", S.t("card.select"))],
                selection: Binding(get: { c.scope == "quote_only" ? nil : c.scope }, set: { var x = c; x.scope = $0 ?? "quote_only"; app.saveCard(x); picking = $0 == "selected_items" }))
      if c.scope == "selected_items" { itemPicker(c) }
    }
  }

  private func itemPicker(_ c: RuleCard) -> some View {
    VStack(alignment: .leading, spacing: T.space.snug) {
      Text(S.t("card.pick_items")).font(T.small).foregroundStyle(T.p.secondText)
      ScrollView(.horizontal, showsIndicators: false) {
        HStack(spacing: T.gap) {
          ForEach(Array(Set(app.confirmedItems.map(\.category))).sorted(), id: \.self) { cat in
            Button(app.labels.category[cat] ?? cat) {
              var x = c
              let ids = app.confirmedItems.filter { $0.category == cat }.map(\.id)
              x.itemIds = Array(Set(x.itemIds + ids))
              app.saveCard(x)
            }
            .font(T.smallBold).foregroundStyle(T.p.text).padding(.horizontal, T.space.chip).frame(minHeight: T.size.touch)
            .background(Capsule().fill(T.p.raised))
          }
        }
      }
      let missing = c.itemIds.filter { app.item($0) == nil }.count
      if missing > 0 { Text(S.t("policy.missing", ["n": missing])).font(T.small).foregroundStyle(T.p.waitWords) }
      ForEach(app.confirmedItems) { i in
        let on = c.itemIds.contains(i.id)
        Button {
          var x = c
          if on { x.itemIds.removeAll { $0 == i.id } } else { x.itemIds.append(i.id) }
          app.saveCard(x)
        } label: {
          HStack {
            SymbolIcon(on ? T.icon.ready : T.icon.radioOff).foregroundStyle(T.p.link)
            Text(i.name).font(T.body).foregroundStyle(T.p.text)
            Spacer()
            Text(app.priceWords(i)).font(T.moneyNote).foregroundStyle(T.p.secondText)
          }
          .frame(minHeight: T.size.touch)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
      }
    }
  }

  // MARK: Date

  private func dateFields(_ c: RuleCard) -> some View {
    VStack(alignment: .leading, spacing: T.gap) {
      if let t = c.timingText { Text(S.t("card.wrote", ["text": t])).font(T.small).foregroundStyle(T.p.secondText) }
      ChoiceRow(label: S.t("card.due_what"), options: [("proof_of_loss", S.t("card.task_proof_of_loss")), ("inventory", S.t("card.task_inventory")), ("repair", S.t("card.task_repair")), ("other", S.t("card.task_other"))],
                selection: Binding(get: { c.deadlineTask ?? "other" }, set: { var x = c; x.deadlineTask = $0; app.saveCard(x) })).pointTarget("card.date")
      ChoiceRow(label: S.t("card.how"), options: [("calendar_days", S.t("card.calendar")), ("exact_date", S.t("card.exact")), ("quote_only", S.t("card.words"))],
                selection: Binding(get: { c.dateMode }, set: { var x = c; x.dateMode = $0; if $0 == "calendar_days", x.countsFrom == nil { x.countsFrom = "loss_date" }; app.saveCard(x) }))
      if c.dateMode == "calendar_days" {
        HintField(label: S.t("card.days"), hint: "60", text: Binding(get: { daysText }, set: { daysText = $0; var x = c; x.days = Int($0).flatMap { (1...3650).contains($0) ? $0 : nil }; app.saveCard(x) }), keyboard: .numberPad)
        ChoiceRow(label: S.t("card.from"), options: [("loss_date", S.t("setup.date")), ("insurer_request", S.t("card.from_insurer_request")), ("payment", S.t("card.from_payment")), ("other", S.t("card.from_other"))],
                  selection: Binding(get: { c.countsFrom }, set: { var x = c; x.countsFrom = $0; app.saveCard(x) }))
        if c.countsFrom != nil, c.countsFrom != "loss_date" { HintField(label: S.t("page.start"), hint: Dates.example(daysFromToday: -7), text: Binding(get: { c.startDate ?? "" }, set: { var x = c; x.startDate = $0.isEmpty ? nil : $0; app.saveCard(x) })) }
        if let d = dueNow(current(c)) { Text(d).font(T.moneySmall).foregroundStyle(T.p.text) }
      }
      if c.dateMode == "exact_date" {
        HintField(label: S.t("card.exact"), hint: Dates.example(daysFromToday: 30), text: Binding(get: { dateText }, set: { dateText = $0; var x = c; x.exactDueDate = $0; app.saveCard(x) }),
                  error: dateText.isEmpty || DueDates.isRealDate(dateText) ? nil : S.t("common.real_date"))
      }
      if app.ruleNoMath(c) { Text(S.t("card.no_math")).font(T.small).foregroundStyle(T.p.secondText) }
    }
  }

  private func dueNow(_ c: RuleCard) -> String? {
    guard let claim = app.claim else { return nil }
    let r = DueDates.dueFor(.init(dateMode: c.dateMode, start: DueDates.startFor(countsFrom: c.countsFrom, startDate: c.startDate, lossDate: claim.lossDate), days: c.days, exactDueDate: c.exactDueDate), today: app.today())
    return r.due.map { S.t("policy.left", ["date": Dates.medium($0), "days": r.left ?? 0]) } ?? r.words
  }
}

extension Money {
  static func parseOrNil(_ text: String, places: Int, max: Int = Money.unitMax) -> Int? {
    if case let .success(v) = parse(text, places: places, max: max) { return v }
    return nil
  }
}
