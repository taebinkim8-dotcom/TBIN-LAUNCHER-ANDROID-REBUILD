# TBIN-LAUNCHER Android

Independent Android Minecraft Java launcher rebuild.

## Implemented
- Landscape-only crimson/dark Compose launcher UI.
- Fetches the official Mojang version manifest over HTTPS.
- Persistent local offline profiles: create, select, and delete.
- Minecraft-style offline UUID generation from the selected nickname.
- Username validation (3–16 ASCII letters, digits, underscore).
- GitHub Actions debug APK build workflow.

## Offline profile limitations
Offline profiles are local nicknames only. They do not authenticate a Microsoft account, prove Minecraft ownership, grant online multiplayer access, or bypass server authentication. They are intended for local/offline use and development testing. Online play requires legitimate Microsoft authentication and the required game entitlement.

## Not yet playable
The full game installer, ARM64 Java runtime, libraries/assets downloader, native extraction, Microsoft authentication, JVM launch engine, graphics bridge and in-game touch controls are not yet implemented. The PLAY action remains disabled until those components exist.

## Download efficiency design
The upcoming installer is designed to stream files to disk, reuse verified cached files, verify Mojang SHA-1/size metadata, atomically rename completed downloads, and cap concurrent downloads to reduce RAM pressure.
