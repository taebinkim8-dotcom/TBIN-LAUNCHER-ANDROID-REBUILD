# TBIN Launcher — Android

Independent Android Minecraft Java launcher developed by Primordium Studio® 2025–2026.

- Android application ID: `com.taebin.tbinlauncher`
- Internal Kotlin namespace: `com.tbin.launcher`
- Minimum Android: Android 10 (API 29)
- Initial runtime target: ARM64 Android, Java 21
- Initial gameplay target: Minecraft Java Vanilla 1.21.x

## Implemented
- Landscape crimson/dark Jetpack Compose launcher UI.
- Official Mojang version manifest retrieval and version selection.
- Persistent local offline nickname profiles.
- Metadata-driven vanilla client JAR, library artifact and asset downloads.
- Bounded concurrency (3 simultaneous downloads).
- HTTPS allow-list and redirect validation for Mojang metadata, client, library and asset hosts.
- Streaming downloads, `.part` files, HTTP Range resume support, SHA-1/size verification and verified-cache reuse.
- Ordered Mojang allow/disallow rule evaluation with OS, architecture, version and feature predicates.
- Vanilla JVM classpath and argument-plan generation.
- Android ARM64 runtime preflight diagnostics.
- GitHub Actions debug APK build.

## Not yet playable
The installer currently downloads standard artifacts only. Android-specific native classifiers, native extraction, a compatible Android ARM64 Java 21 runtime, JVM process invocation, LWJGL/GLFW graphics bridge, input/audio integration and real gameplay are not implemented.

The rule evaluator handles ordered rules and common OS/architecture/version/feature predicates, but the launcher does not yet implement every Minecraft feature-state or version-specific native/argument edge case. Those must be completed before broad version compatibility is claimed.

Offline profiles are local nicknames and deterministic offline UUIDs only. They do not authenticate Microsoft, establish game ownership, grant authenticated multiplayer access or bypass server authentication. Microsoft OAuth is not integrated yet.

The runtime probe is diagnostic only. Finding runtime files does not prove that the JVM can execute or Minecraft can render. Keep PLAY disabled until the full runtime, native, graphics and input pipeline has been implemented and verified on a physical ARM64 Android device.

## Build
Open the project in Android Studio with JDK 17, or run `./gradlew assembleDebug`.
