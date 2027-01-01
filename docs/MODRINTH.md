# ClubClient

Put your armor above the hotbar, move effect timers next to the crosshair and adjust the items you hold. ClubClient is a free, open-source Fabric mod for Minecraft Java.

## Sakura and Constellation

Open **Right Shift** and click the Club emblem to switch between **Sakura** and **Constellation**. Right-click it for **Appearance**. Turn off blur, animation or decorations individually, or pause all three with **Lightweight mode**. Press **/** to search the four groups.

[What's new](https://github.com/ClubClient/clubclient/releases/tag/v0.1.8) · [Что нового на русском](https://github.com/ClubClient/clubclient/blob/v0.1.8/docs/UPDATE-0.1.8-RU.md)

## Set up your view

Open **Hands** with an item in each hand. Set position and size independently on either side, or use Copy to match them. Hands draws flat item models and keeps filled maps readable. Pick one of eight swings in **Animations** and adjust tempo and travel. Turning on Animations enables Hands. Low Shield and Small Totem have separate switches.

Hold **C** to zoom and turn the wheel to change magnification. You can rebind Zoom and the menu in Minecraft Controls.

## Take your HUD with you

Choose Clover, Air or Contrast. Clover lets you set the tint and opacity separately for FPS, sprint, armor, status effects and hit distance. Drag, resize or hide armor, status effects, FPS, sprint status and other widgets. Use the arrow keys to line things up and **Ctrl+Z** to undo up to 32 changes in the current session.

Switching modpacks? Open **Settings Transfer**, copy your profile and review it in the other instance. Select just the HUD to keep your other settings intact. Club saves a backup before importing over an existing profile.

## Two optional alerts

- **Wear Alert** chimes when armor or a held item drops to 10% durability or lower. You can test the sound in the menu.
- **Hit Outline** marks a player in white for 10 seconds when the server reports damage attributed to you. Solid walls hide the outline. On **1.16.5**, the game omits the attacker, so Club matches a recent melee attack to the target’s hurt animation. It can miss projectiles or pick up another player’s hit.

Both start off. **Hit Distance** measures the distance at the moment of an attack attempt for up to 1.5 seconds. It cannot confirm damage. Hitbox styling uses the game’s **F3+B** display. Check your server’s rules before enabling features.

## Install

1. Choose Minecraft Java **1.16.5**, **1.20.1**, **1.21**, **1.21.1**, **1.21.4**, **1.21.5**, **1.21.6**, **1.21.8** or **1.21.11**.
2. Install Java 21, [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api) for your version. Use Java 21 even on 1.16.5 and 1.20.1.
3. Put **one matching Club JAR** in the instance’s `mods` folder. If you’re updating, move the previous Club JAR out first.

Club runs on the client. On 1.16.5, 1.20.1, 1.21 and the revised 1.21.1 build, click **FPS** to adjust the background limit. The switch beside it only controls the HUD counter. Lighting can differ with shaders. Back up your settings when coming from 0.1.7. The old hand and swing controls have changed.

[Join the Discord](https://discord.gg/kq2DYuTQnW) · [Source code](https://github.com/ClubClient/clubclient) · [Report a bug](https://github.com/ClubClient/clubclient/issues)
