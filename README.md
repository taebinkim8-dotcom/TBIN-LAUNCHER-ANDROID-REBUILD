# TBIN-LAUNCHER Android

Independent Android Minecraft Java launcher rebuild.

## Current status

This repository is an active implementation, **not yet a playable launcher**.

Implemented in the first foundation commit:
- Android Kotlin + Jetpack Compose project
- Landscape-only split-pane crimson/dark launcher UI
- Fetches the official Mojang version manifest over HTTPS
- Version selector populated from Mojang metadata
- Gradle build workflow

Not implemented yet:
- Version JSON, client, libraries and assets installer
- ARM64 Java runtime provisioning and native extraction
- Microsoft account authentication / entitlement checks
- JVM launch orchestration and graphics bridge
- In-game touch controls and controller editor

## Build

Requires JDK 17 and Gradle 8.9:
```bash
gradle assembleDebug
```

## Authentication policy

The launcher will support legitimate Microsoft authentication for users who own Minecraft Java Edition. It will not bypass paid entitlements or impersonate Microsoft accounts. An offline local profile may be provided for local development/testing, without online authentication or entitlement bypass.

## Download efficiency goals

The installer will use a persistent cache, skip files already matching their expected SHA-1 and size, download to temporary files before atomic rename, stream files without loading them into RAM, and limit parallel downloads to a configurable small number.
