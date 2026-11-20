import FirebaseAuth
import FirebaseCore
import FirebaseFirestore
import Foundation
import GoogleSignIn
import HybridKit
import HybridKitFirebase
import UIKit

/// The Google picker comes back to the app on the config's REVERSED_CLIENT_ID (tools/google-url-scheme.sh).
enum GoogleSignInReturn {
  static func handle(_ url: URL) { _ = GIDSignIn.sharedInstance.handle(url) }
}

/// Link Google on Firebase, as the Android kit's `linkGoogle`, `peek` and `signInWith`: the Google picker gives an ID
/// token, which is linked to the sign in in use. When that Google account already has its own sign in, its credential
/// comes back so the app can count its list and let the person pick.
final class FirebaseGoogleLinker: GoogleLinker {
  var isGoogle: Bool { Auth.auth().currentUser?.providerData.contains { $0.providerID == GoogleAuthProviderID } == true }

  var isApple: Bool { Auth.auth().currentUser?.providerData.contains { $0.providerID == "apple.com" } == true }

  /// Links the Sign in with Apple answer (Firebase `OAuthProvider.appleCredential`) to the sign in in use.
  func linkApple(_ token: AppleToken) async -> LinkOut {
    let credential = OAuthProvider.appleCredential(withIDToken: token.idToken, rawNonce: token.rawNonce, fullName: token.fullName)
    return await link(credential)
  }

  func signOut() async {
    GIDSignIn.sharedInstance.signOut()
    try? Auth.auth().signOut()
  }

  func link() async -> LinkOut {
    guard let clientID = FirebaseApp.app()?.options.clientID, let top = Self.topController() else { return .failed }
    GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: clientID)
    let result: GIDSignInResult
    do {
      result = try await GIDSignIn.sharedInstance.signIn(withPresenting: top)
    } catch {
      return (error as NSError).code == GIDSignInError.canceled.rawValue ? .cancelled : .failed
    }
    guard let idToken = result.user.idToken?.tokenString else { return .failed }
    return await link(GoogleAuthProvider.credential(withIDToken: idToken, accessToken: result.user.accessToken.tokenString))
  }

  private func link(_ credential: AuthCredential) async -> LinkOut {
    if Auth.auth().currentUser == nil { _ = await FirebaseBase.signInQuietly() }
    guard let user = Auth.auth().currentUser else { return .failed }
    do {
      _ = try await user.link(with: credential)
      return .linked
    } catch {
      let ns = error as NSError
      guard ns.code == AuthErrorCode.credentialAlreadyInUse.rawValue else { return .failed }
      return .inUse(LinkHandle(ns.userInfo[AuthErrorUserInfoUpdatedCredentialKey] as? AuthCredential ?? credential))
    }
  }

  /// Looks at the other sign in from a second Firebase app with a memory only cache, deleted after (Android `peek`).
  func peekList(_ handle: LinkHandle, claimPath: String) async -> OtherList? {
    guard let credential = handle.value as? AuthCredential, let options = FirebaseApp.app()?.options else { return nil }
    let name = "inspect\(Int(Date().timeIntervalSince1970 * 1000))"
    FirebaseApp.configure(name: name, options: options)
    guard let side = FirebaseApp.app(name: name) else { return nil }
    defer { side.delete { _ in } }
    do {
      let uid = try await Auth.auth(app: side).signIn(with: credential).user.uid
      let db = Firestore.firestore(app: side)
      let settings = FirestoreSettings()
      settings.cacheSettings = MemoryCacheSettings()
      db.settings = settings
      let base = "users/\(uid)/\(claimPath)"
      let claim = try await db.document(base).getDocument(source: .server)
      guard claim.exists else { return OtherList(items: 0, savedAt: nil) }
      let items = try await db.collection("\(base)/items").getDocuments(source: .server).count
      let at = claim.get("updated_at")
      return OtherList(items: items, savedAt: Self.savedAt((at as? Timestamp)?.dateValue() ?? at))
    } catch {
      return nil
    }
  }

  /// updated_at as ISO text: the app writes text; a Firestore time (given here as its Date) reads as ISO text too.
  static func savedAt(_ v: Any?) -> String? {
    switch v {
    case let s as String: s.isEmpty ? nil : s
    case let d as Date: Dates.stamp(d)
    default: nil
    }
  }

  func useAccount(_ handle: LinkHandle) async -> Bool {
    guard let credential = handle.value as? AuthCredential else { return false }
    return (try? await Auth.auth().signIn(with: credential)) != nil
  }

  func readTree(claimPath: String) async -> CloudTree? {
    guard let uid = Auth.auth().currentUser?.uid else { return nil }
    let remote = FirestoreAccountRemote()
    let base = "users/\(uid)/\(claimPath)"
    do {
      let claim = try await remote.read(base)
      func rows(_ sub: String) async throws -> [JSONValue] { try await remote.documents("\(base)/\(sub)").map(\.data) }
      return CloudTree(claim: claim, rooms: try await rows("rooms"), items: try await rows("items"), cards: try await rows("cards"))
    } catch {
      return nil
    }
  }

  private static func topController() -> UIViewController? {
    let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
    var top = scene?.keyWindow?.rootViewController
    while let next = top?.presentedViewController { top = next }
    return top
  }
}
