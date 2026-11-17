// swift-tools-version: 6.1
import PackageDescription

// The code only logic of spec section 6, in Swift. No Firebase and no UI here, so `swift test` runs it on the Mac
// against the same `shared/fixtures` as the web and Android.
let package = Package(
  name: "HighwaterLogic",
  platforms: [.iOS("26.0"), .macOS("26.0")],
  products: [.library(name: "HighwaterLogic", targets: ["HighwaterLogic"])],
  targets: [
    .target(name: "HighwaterLogic"),
    .testTarget(name: "HighwaterLogicTests", dependencies: ["HighwaterLogic"]),
  ]
)
