<img src="docs/icon.png" width="86" align="right" alt="ClubClient icon">

# ClubClient

A client-side Fabric mod for Minecraft Java **1.21.1**, **1.21.6**, **1.21.8** and **1.21.11**. Set up your HUD, adjust held items separately on each side and copy the parts of your profile you want to keep across instances.

**Right Shift** opens the menu. Press **/** to search every category. Click the name to edit a configurable module or its switch to toggle it.

[![Modrinth](https://img.shields.io/modrinth/dt/clubclient?logo=modrinth&label=Modrinth&color=00AF5C)](https://modrinth.com/mod/clubclient)
[![Discord](https://img.shields.io/discord/1526569728850661466?logo=discord&label=Discord&color=5865F2)](https://discord.gg/kq2DYuTQnW)
[![build](https://github.com/ClubClient/clubclient/actions/workflows/build.yml/badge.svg)](https://github.com/ClubClient/clubclient/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

## [ClubClient 0.1.8](docs/CHANGELOG.md)

Open **Right Shift** and click the Club emblem to switch between **Sakura** and **Constellation**. Right-click it for **Appearance**. Turn off blur, animation or decorations individually, or pause all three with **Lightweight mode**. Press **/** to search the four groups.

[What's new](https://github.com/ClubClient/clubclient/releases/tag/v0.1.8) · [Что нового на русском](https://github.com/ClubClient/clubclient/blob/v0.1.8/docs/UPDATE-0.1.8-RU.md)

![Sakura in Minecraft](docs/gallery/01-ClubClient.jpg)

## Install

Install Java 21, [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api) for your version. Close the game, back up `config/club_settings.json` and keep just one Club JAR in the instance’s `mods` folder. Match its suffix to the exact Minecraft version, for example `+mc1.21.8.jar` for Minecraft 1.21.8. The mod runs on the client. Check the rules of the server you play on before enabling features.

### Finding a setting

Open **Right Shift** and type in the search field, or press **/**. Search spans all categories and accepts the original English names. The Russian UI also searches localized labels. Press **↓** to focus the first search result or **Enter** to activate it. On a module name, **Space** toggles the feature if it has a switch, and otherwise opens it. **Enter** opens a configurable module or toggles a simple one. **Tab** and **Shift+Tab** move between controls. **Esc** clears active search or leaves the editor before you close the menu.

**C** is the default hold key for Zoom. Set Zoom and the menu key in Minecraft Controls → Club. Fullbright and Toggle Sprint have optional toggle keys in their settings. The Zoom row shows the current key. An action can share a key with Minecraft, so check the warning in the module.

### Modules

The catalogue has 24 entries on 1.21.6, 1.21.8 and 1.21.11. Minecraft 1.21.1 has 25, including Background FPS.

| Module | What to expect |
|---|---|
| **Armor** | Equipped armor with remaining durability as a count or percentage. Choose a row or column. |
| **Background FPS** | 1.21.1 only. Limits frames after the window has been in the background for 500 ms. |
| **FPS** | Current frame rate. The editor uses a fixed sample. |
| **Fullbright** | Maximum brightness with the game’s gamma setting preserved. Toggling can trigger a world renderer reload. |
| **Hands** | Set the size, angle and position of flat first-person items per side. Maps retain their readable canvas. |
| **Animations** | Choose one of eight local item swing paths, adjust tempo and travel, or scrub the in-game preview. Enabling this also enables Hands. |
| **Hit Distance** | Optional local measurement from eye to the nearest point of the target box on an attack attempt, for up to 1.5 s. This does not confirm damage. |
| **Hit Outline** | Off by default. A server damage event attributed to you can mark a player for 10 s. Solid walls occlude the white outline. |
| **Hitboxes** | Style the built-in F3+B outlines. Turn on F3+B in the game to see them. |
| **HUD Layout** | Drag, resize or hide widgets. Set Clover tint and opacity separately for FPS, sprint, armor, effects and distance. Arrow keys move the selected widget, Shift increases the step and Ctrl+Z undoes up to 32 changes in this editor session. |
| **Low Shield** | Lower the shield while blocking. Turn it off for the normal position. |
| **No Bobbing** | Suppress camera movement while walking. Minecraft’s own view bobbing setting also applies. |
| **No Fire Overlay** | Hides first-person flames when the HUD is available. The separate Burning widget has been removed. |
| **No Hurt Cam** | Remove the camera tilt when taking damage. Test the horizon in the preview. |
| **Particles** | Search particle IDs or names and hide individual effects or matching groups. Undo the last bulk change. |
| **Saturation** | Food value, hunger and saturation preview. The healing estimate is limited to single-player conditions. |
| **Screen Stretch** | Choose an aspect ratio. Auto leaves the image at the window ratio. |
| **Settings Transfer** | Copy, review, merge or replace a Club profile. Review the most recent pre-import backup before restoring. |
| **Shulker Tooltip** | Preview a shulker box’s visible contents on hover. |
| **Small Totem** | Reduce the activation animation and move it above the crosshair. |
| **Sprint Indicator** | Shows Auto or Sprint when Club’s automatic sprint is active. |
| **Status Effects** | Effect icons, separate levels and remaining times. The last seven seconds are highlighted. Choose a row or column. |
| **Target Info** | Target HP rounded up under the crosshair. Absorption is excluded. |
| **Toggle Sprint** | Automatic sprint. It yields to Minecraft when the game’s sprint toggle is active. |
| **Wear Alert** | Off by default. One sound per tick when monitored armor or a held item crosses from above 10% to 10% or less. Includes a sound test. |
| **Zoom** | Hold to zoom. Adjust magnification with the wheel and tune smoothing in the module. |

### Profiles and recovery

Club saves to `config/club_settings.json`. Copy the profile on one installation and choose **Review clipboard** on the other. In merge mode, use the four section buttons to include or exclude HUD, modules, keys and particles. Paging through the list never limits the changes to just one page. **Apply changes** applies all selected sections. Full replacement is available for complete profiles in the current format. It includes all sections and can remove missing optional hotkeys. A merge keeps local bindings on conflict. Duplicate bindings in the incoming profile are rejected. Menu and Zoom remain Minecraft controls.

An existing profile is backed up under `config/club-backups` before an import. **Review backup** opens the latest pre-import snapshot. Use full replacement for exact key removal when the snapshot supports it. For older backups, close Minecraft and copy the desired file to `config/club_settings.json` after keeping a copy of the current file.

An interrupted launch, a new client crash report or a HUD failure can activate Safe Mode. The journal records what was observed and cannot establish the cause of a crash. Retry on next launch, continue with Club paused, or open the settings folder. A second instance can have read-only settings. Newer profile formats are protected from overwrite.

### In-game screenshots from 0.1.8

[Constellation](docs/gallery/02-Module-Search.jpg) · [Swings](docs/gallery/03-Animations.jpg) · [HUD editor](docs/gallery/04-HUD-Editor.jpg) · [Hands](docs/gallery/05-Hands.jpg) · [Appearance](docs/gallery/06-Update.jpg)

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

Club uses the [MIT license](LICENSE). The interface uses IBM Plex Sans and [Onest](https://github.com/simpals/onest) under the [SIL Open Font License 1.1](https://scripts.sil.org/OFL). See [third-party notices](docs/THIRD-PARTY-NOTICES.md) for details.
