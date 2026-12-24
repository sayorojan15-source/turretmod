# Military Barracks (Minecraft 1.21.1 / NeoForge)

A standalone NeoForge mod project containing the Military Barracks block and its deployment/upgrade interaction. It does not include or depend on the turret mod.

## Requirements
- Java 21
- Gradle 8.10.2 or newer compatible with the ModDevGradle plugin
- Minecraft 1.21.1
- NeoForge 21.1.172

## Build

```bash
gradle build
```

The mod jar is created in `build/libs/`.

## In-game controls
- Craft the Military Barracks with the recipe shown in `src/main/resources/data/barracks/recipe/military_barracks.json`.
- Right-click with an empty hand to deploy the currently selected defender. Deployment costs emeralds.
- Shift + right-click with an empty hand to cycle through units unlocked by the current barracks level.
- Right-click while holding gold ingots to upgrade the barracks. Upgrade costs are 8, 16, and 24 gold ingots.

## Current implementation scope

This clean standalone baseline uses a player-created vanilla Iron Golem as the friendly defender. The seven unit names and unlock progression are retained from the supplied Barracks notes, but the different soldier classes currently share the Iron Golem entity and its vanilla combat AI. Custom soldier models, firearms, projectile attacks, reload animations, patrol waypoint storage, and bespoke soldier AI are not implemented in this baseline yet.

The GitHub Actions workflow builds the project and publishes the resulting jar as a workflow artifact. No wrapper binary is included; GitHub Actions installs Gradle directly.
