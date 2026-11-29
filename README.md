# TBIN-LAUNCHER Android

Independent Android Minecraft Java launcher rebuild.

## Implemented
- Landscape crimson/dark Compose launcher UI.
- Official Mojang version manifest retrieval and version selection.
- Persistent local offline nickname profiles.
- Metadata-driven vanilla client JAR, library artifact and asset downloads with streaming, bounded concurrency, temporary files, SHA-1/size checks and verified-cache reuse.
- Vanilla JVM classpath and argument-plan generation.
- Android runtime preflight diagnostics for ARM64, Java executable, `libjvm.so` and LWJGL native files.
- GitHub Actions debug APK build.

## Offline profiles
Offline profiles are local nicknames and deterministic offline UUIDs only. They do not authenticate a Microsoft account, establish game ownership, grant online multiplayer access, or bypass server authentication. Online play requires legitimate Microsoft authentication and the required game entitlement.

## Runtime status — not yet playable
The runtime probe looks under the app-private `files/runtime` directory and reports whether the expected ARM64 Java and LWJGL files are present. It is a diagnostic only; it does not install a JRE, load native libraries, create a graphics surface, or launch Minecraft.

A complete playable Android port still needs a compatible Android ARM64 JRE, the Android-specific LWJGL/GLFW and input/graphics bridge, native extraction and library-rule handling, JVM invocation integration, and on-device testing. The PLAY action must remain disabled until that pipeline is implemented and verified.

## Build
Open the project in Android Studio with JDK 17, or run `./gradlew assembleDebug`.
