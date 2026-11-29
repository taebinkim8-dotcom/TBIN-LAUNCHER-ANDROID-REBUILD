# TBIN-LAUNCHER Android

Independent Android Minecraft Java launcher rebuild.

## Implemented
- Landscape-only crimson/dark Compose launcher UI.
- Official Mojang version manifest retrieval and version selection.
- Persistent local offline profiles: create, select and delete.
- Metadata-driven download of vanilla client JAR, library artifacts and asset objects.
- Streaming downloads to app-private storage, maximum three simultaneous transfers, temporary files, SHA-1/size verification and reuse of verified cache.
- GitHub Actions debug APK build workflow.

## Offline profiles
Offline profiles are local nicknames and deterministic offline UUIDs. They do not authenticate a Microsoft account, prove game ownership, grant online multiplayer access or bypass server authentication. Online play requires legitimate Microsoft authentication and the required game entitlement.

## Not yet playable
The installer currently covers common vanilla artifacts and assets. Full Mojang OS/architecture rule resolution, native extraction, ARM64 Java runtime provisioning, JVM classpath and argument generation, graphics bridge, launch orchestration and in-game touch controls are not yet implemented. The PLAY action remains disabled until those components are implemented and tested on an Android device.

## Download efficiency
Files stream directly to disk. The installer reuses cached files only after checking expected SHA-1 and size, writes temporary files before finalizing them, and caps concurrent transfers at three to reduce RAM pressure. Storage requirements still depend on the selected version and its assets/libraries.
