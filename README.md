# TBIN Launcher — Android

Independent Android Minecraft Java launcher developed by Primordium Studio® 2025–2026.

- Android application ID: `com.taebin.tbinlauncher`
- Kotlin namespace: `com.tbin.launcher`
- Minimum Android: Android 10 (API 29)
- Initial device target: ARM64 Android, Java 21, Minecraft Java Vanilla 1.21.x
- UI: landscape, crimson/black, Vietnamese/English-ready foundation

## M3 — Java 21 ARM64 runtime installer

- Downloads the Android ARM64 OpenJDK 21 archive from the AngelAuraMC OpenJDK build release.
- Pins the archive URL, exact size (28,675,516 bytes) and SHA-256 (`8d41ec401ee59f7722df60ed991f81ad146e130452804bfdd8a05d3436f7bbfe`).
- Uses HTTPS, validates the final GitHub release asset host, supports HTTP Range resume, and discards invalid size/hash results.
- Extracts tar.xz with path traversal, symlink, hardlink, entry-count and expanded-size checks.
- Validates Java major version, AArch64 metadata, `bin/java` and `libjvm.so` before activating the runtime.
- Uses a staging directory and keeps one previous runtime directory for rollback.

Runtime distribution is downloaded separately; it is not bundled into the APK. The runtime archive retains its upstream license files.

## M4 — ARM64 native artifact handling

- Mojang library metadata is inspected for explicitly Android ARM64 classifiers (`natives-android-arm64`, `natives-android-aarch64`, or the TBIN extension classifier).
- Only these Android-targeted classifiers are downloaded and extracted.
- ZIP paths, file sizes and ELF headers are checked; only AArch64 ELF shared libraries are accepted.
- Linux x86_64 native classifiers are intentionally not treated as Android ARM64 binaries.
- Current Mojang vanilla metadata does not provide the custom Android LWJGL/GLFW native bridge required by Minecraft, so this stage reports missing bridge libraries instead of pretending they exist.

## M5 — JVM process layer

- Adds an Android subprocess launcher using the installed Android-targeted `bin/java` executable.
- Adds an on-device `java -version` probe with a timeout and captured output.
- Minecraft process creation is guarded until the required Android ARM64 LWJGL/GLFW native libraries are present.
- This does not yet replace the specialized in-process JVM/native loader used by mature Android launchers. Process execution must be verified on physical devices.

## M6 — Android graphics and input smoke test

- Adds a real Android OpenGL ES 3 `GLSurfaceView` activity.
- Reports GL version, GPU renderer/vendor, and receives touch, keyboard and mouse events.
- This validates the Android graphics surface and input event path only. It is not a Minecraft renderer and is not connected to GLFW/LWJGL.

## Current status — not yet playable

The launcher can download vanilla client/library/assets and install the pinned Java 21 ARM64 runtime. It can probe the Java executable and test an Android GLES3 surface. It still lacks the compatible custom Android LWJGL/GLFW package, native JVM loader/bridge, Minecraft surface integration, and verified end-to-end launch. The PLAY action must remain disabled until these components are present and a real world can be loaded and saved on a physical ARM64 device.

Microsoft OAuth, authenticated multiplayer, offline-mode server compatibility, touch-control editor, world management and mod/shader management are not implemented in this milestone.

## Build

Open in Android Studio with JDK 17, or run `./gradlew assembleDebug`.

## Upstream runtime and license notes

- Android OpenJDK 21 ARM64 runtime package: <https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/tag/download_jre21>
- Runtime project source and its license notices remain with the downloaded runtime distribution.
- Amethyst-Android is an LGPL-3.0 project and was used as a technical reference for Android runtime architecture; this milestone does not copy its launcher source files. See <https://github.com/AngelAuraMC/Amethyst-Android>.
- Mojang game files are downloaded from Mojang metadata and official asset/library hosts only.


## M7 — Device diagnostics (0.5.0)

- On-device Android/ABI, memory, storage, Java runtime, native-library and input-device diagnostics.
- Plain-text report export through Android Sharesheet after explicit user action.
- Compiler fixes use an Activity-owned coroutine scope and explicit input-device iteration.

## M8 — Launch readiness preflight (0.6.0)

- Checks Java/JVM, Android natives, engine readiness and Minecraft data folders.
- Diagnostic only: it does not start Minecraft while Android LWJGL/GLFW and native JVM bootstrap are missing.
- A playable release still requires a compatible Android GLFW/LWJGL bridge, native JVM bootstrap, Android game surface/input integration, and verified world load/save on ARM64 hardware.
