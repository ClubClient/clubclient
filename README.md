![ClubClient 0.1.7](docs/gallery/01-ClubClient.jpg)

<img src="docs/icon.png" width="86" align="right" alt="ClubClient icon">

# ClubClient

A client-side Fabric mod for Minecraft Java **1.21.1**, **1.21.6**, **1.21.8** and **1.21.11**. Set up your HUD, pick a first-person swing and copy the parts of your profile you want to keep across instances.

**Right Shift** opens the menu. Press **/** to search every category. Use the switch to toggle a module or the arrow to open its settings.

[![Modrinth](https://img.shields.io/modrinth/dt/clubclient?logo=modrinth&label=Modrinth&color=00AF5C)](https://modrinth.com/mod/clubclient)
[![Discord](https://img.shields.io/discord/1526569728850661466?logo=discord&label=Discord&color=5865F2)](https://discord.gg/kq2DYuTQnW)
[![build](https://github.com/ClubClient/clubclient/actions/workflows/build.yml/badge.svg)](https://github.com/ClubClient/clubclient/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

## New in [0.1.7](https://github.com/ClubClient/clubclient/releases/tag/v0.1.7)

Six new swings bring the count to 12, including vanilla. Compare them on a timeline, choose from three HUD styles and undo layout edits with **Ctrl+Z**. The new menu speaks English and Russian. Wear Alert and Hit Outline are optional. Freelook and Item Scrolling have been removed.

![Search the module catalogue](docs/gallery/02-Module-Search.jpg)

## Install

Install Java 21, [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api) for your version. Put one matching Club JAR in the instance’s `mods` folder. For example, use `club-0.1.7+mc1.21.8.jar` for Minecraft 1.21.8. The four builds target 1.21.1, 1.21.6, 1.21.8 and 1.21.11. The mod runs on the client. Check the rules of the server you play on before enabling features.

### Finding a setting

Open **Right Shift** and type in the search field, or press **/**. Search spans all categories and accepts the original English names. The Russian UI also searches localized labels. Use **Enter** to move from search to the first result. On a module name, **Space** toggles the feature if it has a switch, and otherwise opens it. **Enter** opens details. **Esc** first leaves the active search or editor.

**C** is the default hold key for Zoom. Set Zoom and the menu key in Minecraft Controls → Club. Fullbright and Toggle Sprint have optional toggle keys in their settings. The header shows the current Zoom key. An action can share a key with Minecraft, so check the warning in the module.

![Preview and compare swing styles](docs/gallery/03-Animations.jpg)

### Modules

The catalogue has 25 entries on 1.21.6, 1.21.8 and 1.21.11. Minecraft 1.21.1 has 26, including Background FPS.

| Module | What to expect |
|---|---|
| **Animations** | Choose a first-person swing, change speed and amplitude, scrub the preview and compare with the original swing. Duration follows whole game ticks. |
| **Armor** | Equipped armor with remaining durability as a count or percentage. Choose a row or column. |
| **Background FPS** | 1.21.1 only. Limits frames after the window has been in the background for 500 ms. |
| **FPS** | Current frame rate. The editor uses a fixed sample. |
| **Fullbright** | Maximum brightness with the game’s gamma setting preserved. Toggling can trigger a world renderer reload. |
| **Hands** | Set scale and offsets per hand. Click a value to reset it. Filled maps retain the game’s pose. |
| **Hit Distance** | Optional local measurement from eye to the nearest point of the target box on an attack attempt, for up to 1.5 s. This does not confirm damage. |
| **Hit Outline** | Off by default. A server damage event attributed to you can mark a player for 10 s. Solid walls occlude the white outline. |
| **Hitboxes** | Style the built-in F3+B outlines. Turn on F3+B in the game to see them. |
| **HUD Layout** | Drag, resize or hide widgets. Arrow keys move the selected widget, Shift increases the step and Ctrl+Z undoes up to 32 changes in this editor session. |
| **Low Shield** | Lower the shield while blocking. Turn it off for the normal position. |
| **No Bobbing** | Suppress camera movement while walking. Minecraft’s own view bobbing setting also applies. |
| **No Fire Overlay** | Replaces first-person flames with a burning indicator while the HUD can display it. F1 intentionally hides the HUD. |
| **No Hurt Cam** | Remove the camera tilt when taking damage. Test the horizon in the preview. |
| **Particles** | Search particle IDs or names and hide individual effects or matching groups. Undo the last bulk change. |
| **Saturation** | Food value, hunger and saturation preview. The healing estimate is limited to single-player conditions. |
| **Screen Stretch** | Choose an aspect ratio. Auto leaves the image at the window ratio. |
| **Settings Transfer** | Copy, review, merge or replace a Club profile. Review the most recent pre-import backup before restoring. |
| **Shulker Tooltip** | Preview a shulker box’s visible contents on hover. |
| **Small Totem** | Reduce the activation animation and move it above the crosshair. |
| **Sprint Indicator** | Shows Auto or Sprint when Club’s automatic sprint is active. |
| **Status Effects** | Effect icons, separate levels and remaining times. Choose a row or column. |
| **Target Info** | Target HP rounded up under the crosshair. Absorption is excluded. |
| **Toggle Sprint** | Automatic sprint. It yields to Minecraft when the game’s sprint toggle is active. |
| **Wear Alert** | Off by default. One sound per tick when monitored armor or a held item crosses from above 10% to 10% or less. Includes a sound test. |
| **Zoom** | Hold to zoom. Adjust magnification with the wheel and tune smoothing in the module. |

| HUD editor | Durability warning |
| --- | --- |
| ![HUD editor](docs/gallery/04-HUD-Editor.jpg) | ![Wear Alert](docs/gallery/05-Wear-Alert.jpg) |

### Profiles and recovery

Club saves to `config/club_settings.json`. Copy the profile on one installation and choose **Review clipboard** on the other. In merge mode, use the four section buttons to include or exclude HUD, modules, keys and particles. Paging through the list never limits the changes to just one page. **Apply changes** applies all selected sections. Full replacement is available for complete profiles in the current format. It includes all sections and can remove missing optional hotkeys. A merge keeps local bindings on conflict. Duplicate bindings in the incoming profile are rejected. Menu and Zoom remain Minecraft controls.

An existing profile is backed up under `config/club-backups` before an import. **Review backup** opens the latest pre-import snapshot. Use full replacement for exact key removal when the snapshot supports it. For older backups, close Minecraft and copy the desired file to `config/club_settings.json` after keeping a copy of the current file.

An interrupted launch, a new client crash report or a HUD failure can activate Safe Mode. The journal records what was observed and cannot establish the cause of a crash. Retry on next launch, continue with Club paused, or open the settings folder. A second instance can have read-only settings. Newer profile formats are protected from overwrite.

### In-game screenshots

[Menu](docs/screenshots/menu.png) · [Editor](docs/screenshots/editor.png) · [HUD and chat](docs/screenshots/hud.png) · [Wear Alert](docs/screenshots/popover.png) · [Lighting off](docs/screenshots/lighting-off.png) · [Fullbright](docs/screenshots/fullbright.png)

### Building and verification

Run the Gradle wrapper with JDK 21. Use a single version node for a game launch.

```powershell
.\gradlew.bat build
.\gradlew.bat :1.21.11:runClient
python tools/verify-jars.py
```

JARs are written to `versions/<version>/build/libs/`. See [the verification guide](docs/VERIFY.md) for disposable test worlds, reports, timings and compatibility boundaries. The optional Sodium and Iris development dependencies are scoped to 1.21.1.

## Help and feedback

[Report a bug](https://github.com/ClubClient/clubclient/issues/new/choose) with your game version, mod list and steps to reproduce it. Please remove private information from logs before sharing them. For installation help, visit [Discord](https://discord.gg/kq2DYuTQnW).

## License

Club uses the [MIT license](LICENSE). The interface is set in [Onest](https://github.com/simpals/onest) by Dmitri Voloshin and Andrey Kudryavtsev, under the [SIL Open Font License 1.1](https://scripts.sil.org/OFL). See [third-party notices](docs/THIRD-PARTY-NOTICES.md) for details.
