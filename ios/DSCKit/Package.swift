// swift-tools-version: 6.2
import PackageDescription

let package = Package(
  name: "DSCKit",
  // macOS is here so the tests run without a simulator.
  platforms: [.iOS(.v26), .macOS(.v15)],
  products: [.library(name: "DSCKit", targets: ["DSCKit"])],
  targets: [
    .target(name: "DSCKit"),
    .testTarget(name: "DSCKitTests", dependencies: ["DSCKit"], resources: [.copy("Fixtures")]),
  ],
  swiftLanguageModes: [.v6]
)
