import CryptoKit
import Foundation
import FoundationModels
import HighwaterLogic
import HybridKit
import HybridKitFirebase
#if DEBUG
import HybridKitTesting
#endif
import Observation
import os
import UIKit

/// The app's state and its acts. Every write goes to the local store first; "Saved here" shows only after the file
/// write commits. With sync on, each saved record then goes up to the account (AppModel+Sync.swift).
@MainActor @Observable
final class AppModel {
  static let claimId = "00000000-0000-4000-8000-000000000001"
  /// The kit's Highwater queue: it stops after 20 tries (R39), and try 21 runs only after Try now or Retry.
  nonisolated static let queuePolicy = QueuePolicy.lossList

  let shared: URL
  let folder: URL
  let guards: [String: SchemaGuard]
  let store: LocalStore
  let privateStore: LocalStore
  let labels: Labels
  let defaults: UserDefaults
  /// Firestore's offline cache and this install's id; nil with no Firebase (tests, debug runs).
  @ObservationIgnored var localCache: (any LocalCache)?
  @ObservationIgnored var pathSignal: PathSignal?
  /// What the events already told: ledger rows read, and each job's last state.
  @ObservationIgnored var ledgerRowsSeen = 0
  @ObservationIgnored var jobStatusSeen: [String: CloudJob.Status] = [:]
  /// Files made for the share sheet ("Save a copy", the export PDFs and CSV) and booklet copies picked to import.
  var exportFolder: URL {
    try? FileManager.default.createDirectory(at: exportsURL, withIntermediateDirectories: true)
    return exportsURL
  }
  private let exportsURL: URL
  let flags: AIFlags
  let ai: AIService
  /// The kit's settings: model lists and the cloud switch from Remote Config, in app defaults until a fetch worked.
  let config: KitConfig
  /// True when the backend is the real Firebase one, so the app fetches Remote Config after start.
  let usesFirebase: Bool
  let telemetry = Telemetry()
  let events: EventTable
  /// The pages and words the offer check cites (`shared/rules/offer-sources.json`).
  let offerSources: OfferSources
  let _jobStore: FileJobStore
  let standing = StandingYes()
  let queue: CloudQueue
  /// The kit's account sync; nil with no Firebase and no test account (most tests, debug runs).
  @ObservationIgnored var accountSync: AccountSync?
  @ObservationIgnored let syncFlag = SyncFlag()
  /// Journal writes in the order the saves were made.
  @ObservationIgnored var syncChain: Task<Void, Never>?
  /// Changes not yet in the account, and the ones that wait on a problem (path: reason).
  var syncWaiting = 0
  var syncProblems: [String: String] = [:]
  /// Changes the account holds another revision of (AppModel+Conflict.swift); the sheet shows the first.
  var syncConflicts: [SyncChange] = []
  var syncJournal: (any SyncJournal)?
  var syncRemote: (any AccountRemote)?

  var claim: Claim?
  var rooms: [Room] = []
  var items: [Item] = []
  var cards: [RuleCard] = []
  var photos: [PhotoRec] = []
  var sources: [PolicySource] = []
  var page: PersonalPage?
  var letter: LetterRec?
  var prefs: Prefs
  var consent: Consent
  var payloads: [PayloadLogRec] = []
  /// The owner store or the cloud job queue did not read: the app shows the error and Try again, and writes nothing.
  var storeUnreadable: Bool { localUnreadable || jobsUnreadable }
  var localUnreadable = false
  var jobsUnreadable = false
  var lastError: String?
  var today: () -> String = { Dates.today() }

  // Environment the top bar shows.
  var online: Bool
  var gateState: ModelGate.State
  var modelDownloadPercent: Int?
  var signedIn = false
  /// S19 Link Google (AppModel+Link.swift): the Google side, and the other sign in while the person picks a list.
  var linker: (any GoogleLinker)?
  var linkHandle: LinkHandle?
  /// "google" or "apple": the sign in of the link that waits on the collision sheet.
  var linkProvider = "google"
  /// True only after a Remote Config fetch in this session (`connectCloud`); until then the cloud stays off.
  var remoteFresh = false
  /// `cloud_enabled` from the last fetch: on only in the allowed regions (condition `cloud_allow_region`).
  var remoteCloudEnabled = true

  // Jobs (S22) and the last merge (S8).
  var jobs: [CloudJob] = []
  var jobCredentialWaits: [String: CredentialWaitStatus] = [:]
  var ledgerCounts: [String: LedgerCounts] = [:]
  var bytesUp = 0
  var lastMerge: MergeUndo?
  var waitingUntil: [String: Date] = [:]
  var routeToRoom: String?
  var handlersReady = false
  var pendingPhotoLink: String?
  var lastBooklet: BookletOutcome?

  struct MergeUndo {
    var keep: Item
    var deleted: Item
    var expires: Date
  }

  init(shared: URL? = nil, folder: URL? = nil, defaults: UserDefaults = .standard, backend: (any ModelBackend)? = nil, online: Bool = true,
       account: (any AccountRemote)? = nil, now: @escaping () -> String = { Dates.today() },
       configSource: (any ConfigSource)? = nil, clock: any HybridKit.Clock = SystemClock()) {
    let sharedURL = shared ?? Bundle.main.url(forResource: "shared", withExtension: nil)!
    self.shared = sharedURL
    let base = folder ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appending(path: "local")
    self.folder = base
    exportsURL = folder == nil ? FileManager.default.temporaryDirectory.appending(path: "exports") : base.appending(path: "exports")
    guards = Schemas.load(shared: sharedURL)
    store = LocalStore(file: "workspace.json", folder: base, guards: guards)
    privateStore = LocalStore(file: "private.json", folder: base, guards: guards)
    labels = (try? JSONDecoder().decode(Labels.self, from: Data(contentsOf: sharedURL.appending(path: "tables/labels.json")))) ?? Self.emptyLabels
    events = EventTable(url: sharedURL.appending(path: "tables/events.json"))
    offerSources = OfferSources(url: sharedURL.appending(path: "rules/offer-sources.json"))
    self.defaults = defaults
    today = now
    flags = AIFlags(online: online, cloudOn: false)
    // The backend: the one passed in (tests), else the scripted one in a debug build run with `-fakeModel`, else the real one.
    // A release build has no scripted model at all.
    var picked = backend
    #if DEBUG
    var scripted = false
    let quotaDemo = Launch.fakeModel && Launch.demoBookletQuota ? DemoScript.bookletQuota(shared: sharedURL) : nil
    if picked == nil, Launch.fakeModel {
      picked = FakeBackend([], availability: Launch.modelMissing ? .appleIntelligenceNotEnabled : (Launch.modelDownloading ? .modelNotReady : .available))
      scripted = true
    }
    #endif
    let remoteDefaults = ModelLists.remoteDefaults(shared: sharedURL)
    #if DEBUG
    let appCheck = AppCheckMode.debug
    #else
    let appCheck = AppCheckMode.appAttest
    #endif
    let chosen = picked ?? HybridStart.backend(appCheck: appCheck, remoteDefaults: remoteDefaults)
    let firebase = picked == nil && !(chosen is NoModelBackend)
    usesFirebase = firebase
    let source: any ConfigSource
    if let configSource {
      source = configSource
    } else if firebase {
      source = RemoteConfigSource()
    } else {
      #if DEBUG
      source = DictionaryConfigSource(quotaDemo.map { [ModelLists.heavyKey: $0.models] } ?? [:])
      #else
      source = DictionaryConfigSource()
      #endif
    }
    let kit = KitConfig(defaults: remoteDefaults, allowList: Set(ModelLists.allow(shared: sharedURL)), source: source, store: UserDefaultsStore(defaults))
    config = kit
    ai = AIService(backend: chosen, flags: flags, config: kit, shared: sharedURL, clock: clock,
                   currentUid: { firebase ? FirebaseBase.uid : nil })
    #if DEBUG
    ai.autoScript = scripted
    ai.demoBookletQuota = quotaDemo?.step
    #endif
    self.online = online
    gateState = ai.gate.state
    #if DEBUG
    modelDownloadPercent = scripted && Launch.modelDownloading ? 42 : nil
    #else
    modelDownloadPercent = nil
    #endif
    let owner = "device"
    let loadedPrefs = privateStore.get("prefs", "self", as: Prefs.self) ?? Prefs(deviceId: Dates.newId())
    prefs = loadedPrefs
    consent = privateStore.get("consent", "self", as: Consent.self) ?? Consent(ownerKey: owner, updatedAt: Dates.stamp())
    _jobStore = FileJobStore(url: base.appending(path: "jobs.json"))
    queue = CloudQueue(store: _jobStore, policy: Self.queuePolicy, clock: clock, signal: flags, cloudSwitch: flags, deviceId: loadedPrefs.deviceId,
                       models: { [kit] feature in kit.modelList(feature == "F4_booklet" ? ModelLists.heavyKey : ModelLists.lightKey) },
                       hasStandingYes: { [standing] in standing.has($0) })
    // Account sync: the test account when one is passed, else Firestore when the app runs on Firebase.
    var remote: (any AccountRemote)? = account
    if remote == nil, firebase { remote = FirestoreAccountRemote() }
    if let remote {
      let journal = FileSyncJournal(url: base.appending(path: "sync-journal.json"))
      syncJournal = journal
      syncRemote = remote
      accountSync = AccountSync(remote: remote, journal: journal,
                                schemas: Self.syncSchemas(guards), signal: flags, syncOn: { [syncFlag] in syncFlag.isOn })
    }
    reload()
    refreshStandingYes()
    // Loads the jobs, then applies a result saved before the app died (row R09), signal or not. Once only: appliedJobs.
    Task { await applyFinishedJobs() }
    if privateStore.get("prefs", "self", as: Prefs.self) == nil { savePrefs() }
    if privateStore.get("consent", "self", as: Consent.self) == nil { saveConsent() }
    if firebase {
      localCache = FirebaseLocalCache()
      linker = FirebaseGoogleLinker()
      // The real app follows the phone's signal (before this, it always thought it had signal).
      let path = PathSignal()
      path.onChange = { [weak self] on in Task { @MainActor in self?.setOnline(on) } }
      pathSignal = path
      Task { await connectCloud() }
    }
    Task { await refreshGate() }
  }

  /// Signs in and fetches Remote Config. When the fetch worked the cloud follows the live `cloud_enabled`.
  func connectCloud() async {
    await retryInstallationDelete()
    guard await HybridStart.connect() else { return }
    config.markFetched()
    remoteCloudEnabled = config.bool(KitConfig.cloudEnabledKey)
    remoteFresh = true
    refreshCloudFlag()
    await syncAccount()
  }

  static let emptyLabels = Labels()

  // MARK: Loading

  /// A local file could not be read (damaged or locked): the screen says so, and nothing is saved over it until
  /// Try again reads it.
  func retryLoad() {
    for s in [store, privateStore] { s.load() }
    reload()
    Task {
      await jobStore.load()
      await refreshJobs()
    }
  }

  func reload() {
    localUnreadable = [store, privateStore].contains { $0.loadError != nil }
    claim = store.all("claim", as: Claim.self).first
    rooms = store.all("room", as: Room.self).sorted { ($0.order, $0.id) < ($1.order, $1.id) }
    items = store.all("item", as: Item.self).sorted { ($0.createdAt, $0.id) < ($1.createdAt, $1.id) }
    cards = store.all("rule_card", as: RuleCard.self).sorted { ($0.createdAt, $0.id) < ($1.createdAt, $1.id) }
    photos = store.all("photo", as: PhotoRec.self).sorted { ($0.takenAt, $0.id) < ($1.takenAt, $1.id) }
    sources = store.all("policy_source", as: PolicySource.self)
    page = privateStore.get("personal_page", "page", as: PersonalPage.self)
    letter = privateStore.get("letter", "draft", as: LetterRec.self)
    if let p = privateStore.get("prefs", "self", as: Prefs.self) { prefs = p }
    if let c = privateStore.get("consent", "self", as: Consent.self) { consent = c }
    payloads = (privateStore.all(PayloadLogRec.kind, as: PayloadLogRec.self)
      + privateStore.all(PayloadLogRec.modelTestKind, as: PayloadLogRec.self)).sorted { $0.at > $1.at }
    syncFlag.set(consent.syncOn)
    gateState = ai.gate.state
    refreshCloudFlag()
  }

  func refreshGate() async { gateState = await ai.gate.check() }

  // MARK: Saving

  @discardableResult
  func commit(_ put: [(kind: String, id: String, value: any Encodable)] = [], remove: [(kind: String, id: String)] = []) -> Bool {
    do {
      if !put.isEmpty { try store.put(put) }
      if !remove.isEmpty {
        let sourceMarks = remove.filter { $0.kind == "item" }.map { (Self.unreportedSourceKind, $0.id) }
        try store.remove(remove + sourceMarks)
      }
      reload()
      journalSync(put: put.map { ($0.kind, $0.id) }, remove: remove)
      return true
    } catch {
      lastError = "Not saved. \(error)"  // words-ok: for logs and tests, no screen shows it
      log("error_shown", ["code": .word("save_failed")])
      return false
    }
  }

  @discardableResult
  func commitPrivate(_ put: [(kind: String, id: String, value: any Encodable)]) -> Bool {
    do {
      try privateStore.put(put)
      reload()
      return true
    } catch {
      lastError = "Not saved. \(error)"  // words-ok: for logs and tests, no screen shows it
      return false
    }
  }

  func savePrefs() { commitPrivate([("prefs", "self", prefs)]) }

  func saveConsent() {
    consent.updatedAt = Dates.stamp()
    commitPrivate([("consent", "self", consent)])
    refreshStandingYes()
    refreshCloudFlag()
  }

  /// Bumps a record's revision and time for a write.
  private func touched<T>(_ value: T, revision: WritableKeyPath<T, Int>, updated: WritableKeyPath<T, String>) -> T {
    var v = value
    v[keyPath: revision] += 1
    v[keyPath: updated] = Dates.stamp()
    return v
  }

  // MARK: Numbers on the screens

  var confirmedItems: [Item] { items.filter(\.confirmed) }
  var proposals: [Item] { items.filter { !$0.confirmed } }
  var totals: Totals { Sums.totals(items.map(\.priced)) }
  var places: Int { claim?.currencyPlaces ?? 2 }
  var currency: String { claim?.currency ?? "USD" }

  func money(_ minor: Int) -> String { Money.format(minor, currency: currency, places: places) }

  func room(_ id: String) -> Room? { rooms.first { $0.id == id } }
  func items(in roomId: String) -> [Item] { items.filter { $0.roomId == roomId } }
  func item(_ id: String) -> Item? { items.first { $0.id == id } }

  func roomTotal(_ roomId: String) -> Int {
    items(in: roomId).filter(\.confirmed).reduce(0) { $0 + Sums.rowValue($1.priced) }
  }

  var pairs: [(Item, Item)] {
    let rows = confirmedItems.map {
      DoubleRow(id: $0.id, roomId: $0.roomId, name: $0.name, confirmed: $0.confirmed, notDoubleOf: $0.notDoubleOf, photoIds: $0.photoIds, madeBy: $0.madeBy)
    }
    return Names.findPairs(rows).compactMap { a, b in
      guard let x = item(a.id), let y = item(b.id) else { return nil }
      return (x, y)
    }
  }

  var ready: ReadyResult {
    ReadyCheck.check(items.map {
      ReadyItem(confirmed: $0.confirmed, priceState: $0.priceState.rawValue, priceChecked: $0.priceChecked, ageYears: $0.ageYears, condition: $0.condition, photoIds: $0.photoIds)
    }, pairs: pairs.count)
  }

  /// "Photos stay on this device (212 MB). 38 KB sent." The sent number is model content bytes only.
  var bytesLineText: String {
    let l = Bytes.line(sent: bytesUp, keptPhotos: bytesKept)
    // A no break space keeps each number on the same line as its unit.
    return S.t(l.key, l.vars.mapValues { $0.replacingOccurrences(of: " ", with: "\u{00A0}") })
  }
  var bytesSentText: String { Bytes.text(bytesUp) }
  var bytesKept: Int { photos.filter { !$0.sharedCrop }.reduce(0) { $0 + $1.originalBytes } }
  var bytesKeptText: String { Bytes.text(bytesKept) }

  // MARK: Deadlines and limits

  struct DueLine: Identifiable {
    var card: RuleCard
    var due: DueDates.Due
    var id: String { card.id }
  }

  var dues: [DueLine] {
    guard let claim else { return [] }
    let now = today()
    return cards.filter { $0.kind == "deadline" && $0.inUse }.map { c in
      let start = DueDates.startFor(countsFrom: c.countsFrom, startDate: c.startDate, lossDate: claim.lossDate)
      return DueLine(card: c, due: DueDates.dueFor(.init(dateMode: c.dateMode, start: start, days: c.days, exactDueDate: c.exactDueDate), today: now))
    }
  }

  /// The earliest due date that is not more than 30 days late (S3).
  var nextDue: DueLine? {
    dues.filter { ($0.due.left ?? -999) >= -30 }.min { ($0.due.due ?? "9") < ($1.due.due ?? "9") }
  }

  struct LimitLine: Identifiable {
    var card: RuleCard
    var result: LimitListed?
    var id: String { card.id }
  }

  var limits: [LimitLine] {
    cards.filter { $0.kind == "sub_limit" && $0.inUse }.map { c in
      LimitLine(card: c, result: Limits.listed(card: LimitCard(scope: c.scope, itemIds: c.itemIds, amountMinor: c.amountMinor), items: items.map(\.priced)))
    }
  }

  /// The contents limit from the personal page, checked against everything listed.
  var contentsLimit: (limit: Int, listed: Int, status: LimitStatus)? {
    guard let amount = page?.contentsLimitMinor else { return nil }
    let t = totals
    let listed = t.documented + t.estimated
    return (amount, listed, Limits.status(listed: listed, amount: amount, covered: t.items))
  }

  // MARK: Signal and sync words

  var signalWords: String { online ? S.t("chip.online") : S.t("chip.offline") }

  var pendingSync: Int { consent.syncOn ? syncWaiting : 0 }

  /// "Saved here", "12 waiting" or "All synced". "Saved here" shows only after the local write committed.
  var syncWords: String {
    guard let waiting = syncWaitingCount else { return S.t("chip.saved_here") }
    return waiting == 0 ? S.t("chip.synced") : S.t("chip.waiting", ["n": waiting])
  }

  /// nil while the list is kept on this device only.
  private var syncWaitingCount: Int? {
    if !consent.syncOn || !signedIn && pendingSync == 0 { return nil }
    return pendingSync + jobs.filter(\.isLive).count
  }

  /// The icon of the sync chip: a check when saved here or all synced, the sync arrows while changes wait.
  var syncIcon: String { (syncWaitingCount ?? 0) == 0 ? T.icon.saved : T.icon.sync }

  func setOnline(_ value: Bool) {
    online = value
    flags.set(online: value)
    refreshCloudFlag()
    if value { Task { await retryInstallationDelete(); await syncAccount() } }
  }

  /// A Delete my data whose Firebase install id step failed with no signal tries that step again at start and when
  /// signal returns (kit `installationsDeletePending`, kept across restarts; row 7.9).
  func retryInstallationDelete() async {
    guard localCache != nil, online, FirebaseBase.installationsDeletePending else { return }
    try? await FirebaseBase.deleteInstallation()
  }

  func refreshCloudFlag() {
    flags.set(online: online, cloudOn: cloudHelpPassesGlobal)
  }

  // MARK: Telemetry

  /// Spec A 16.A9, web act.ts: `<base>_start`, the action, then exactly one `<base>_end` with its result (success,
  /// failed, cancelled or blocked). The same parameters go on both.
  @discardableResult
  func act<T>(_ base: String, _ params: [String: String] = [:], _ run: () -> T, result: (T) -> String) -> T {
    let p = params.mapValues { TelemetryValue.word($0) }
    log("\(base)_start", p)
    let out = run()
    log("\(base)_end", p.merging(["result": .word(result(out))]) { $1 })
    return out
  }

  @discardableResult
  func act(_ base: String, _ params: [String: String] = [:], _ run: () -> Bool) -> Bool {
    act(base, params, run) { $0 ? "success" : "failed" }
  }

  func log(_ name: String, _ params: [String: TelemetryValue] = [:]) {
    guard events.allows(name, params) else {
      lastError = nil
      // A refused event sends nothing; only events.json names go out. A debug build notes it here.
      #if DEBUG
      os_log("event refused: %{public}@", name)
      #endif
      return
    }
    telemetry.log(name, params)
  }
}

/// The allowed events and parameters of `shared/tables/events.json`. An event or parameter that is not listed is
/// rejected locally, in release builds too, with no crash.
struct EventTable {
  private let table: [String: [String: Any]]

  init(url: URL) {
    let any = (try? JSONSerialization.jsonObject(with: Data(contentsOf: url))) as? [String: Any] ?? [:]
    table = any.compactMapValues { $0 as? [String: Any] }
  }

  var names: Set<String> { Set(table.keys) }

  /// The name is in the table.
  func knows(_ name: String) -> Bool { table[name] != nil }

  func allows(_ name: String, _ params: [String: TelemetryValue]) -> Bool {
    guard let spec = table[name] else { return false }
    for (key, value) in params {
      guard let rule = spec[key] else { return false }
      switch (rule, value) {
      case let (allowed as [String], .word(w)): if !allowed.contains(w) { return false }
      case let (kind as String, .number): if kind != "int" { return false }
      case let (kind as String, .word(w)): if kind == "int" || w.isEmpty { return false }
      default: return false
      }
    }
    return true
  }
}
