# Love Macros

love and zynoity

A client-side Fabric mod for Minecraft **1.21.11** with themed GUIs, HUD and visual modules.

| | |
|---|---|
| Version | 3.3.0 |
| Minecraft | 1.21.11 |
| Fabric Loader | 0.18.4 or newer |
| Fabric API | 0.141.7+1.21.11 |
| Java | 21 |

## Build

You need a JDK 21 (for example [Temurin 21](https://adoptium.net/temurin/releases/?version=21)). Gradle itself is downloaded by the wrapper.

```sh
git clone https://github.com/essakicx-lang/4E-Client-Reborn.git
cd 4E-Client-Reborn
./gradlew build        # Windows: gradlew.bat build
```

The mod jar ends up in `build/libs/love-macros-<version>+mc1.21.11.jar` (ignore the `-sources.jar`).

To launch a dev client straight from the source:

```sh
./gradlew runClient
```

Optional flags: `-PwinW=1280 -PwinH=720` sets the window size, and `-PquickWorld="New World"` jumps straight into that singleplayer world.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) for Minecraft 1.21.11.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) for 1.21.11 in your `.minecraft/mods` folder.
3. Put the built `love-macros-…+mc1.21.11.jar` in the same `mods` folder. Remove any older `4e-client-reborn` jar first.
4. Start the game with the Fabric profile and press Right Shift to open the menu.

Settings live in `config/love-macros.json`. The first launch copies them over from an older `4e-client-reborn.json`.

## Project layout

- `src/main/java/dev/xenon/reborn/` – mod code (entrypoint `XenonClient`)
- `src/main/resources/` – `fabric.mod.json`, mixins, access widener, textures
- `gradle.properties` – Minecraft, Fabric and mod versions; bump `mod_version` for a release

Built jars and screenshots are kept out of git; attach jars to a GitHub release instead.
