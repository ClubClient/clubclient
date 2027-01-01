# Verifying ClubClient

## Reproducible build

Use JDK 21 and the checked-in wrapper. Build from the candidate sources including the new files, with no inherited build directories, then repeat in the working copy. A clean checkout must include the same source files.

```powershell
.\gradlew.bat build --console=plain
python tools/verify-jars.py
```

The Python check requires a single matching JAR per version, validates the Minecraft range, entrypoints, registered client mixins, licence files, language keys, archive integrity and exclusion of harness classes. Compare the two `build/club-SHA256SUMS.txt` manifests. CI runs the same check. For static inspection run `bash tools/check-mixins.sh 1.21.11` in Git Bash or Linux after compilation, substituting each supported version. Static inspection cannot cover every injection or rendering path.

## Client checks

Run in a separate development copy with a disposable single-player world. The harness changes the world, writes a test profile and replaces previous Club screenshots in `versions/<version>/run`. Keep your playing instance separate. The PowerShell script checks the process exit code and requires a fresh completed report. It rejects errors, failed assertions, invalid benchmarks and empty checks.

```powershell
.\tools\verify-client.ps1 -Version 1.21.11 -Mode 1 -World ClubVerification
.\tools\verify-client.ps1 -Version 1.21.11 -Mode ui -World ClubVerification
.\tools\verify-client.ps1 -Version 1.21.11 -Mode lighting -World ClubVerification
.\tools\verify-client.ps1 -Version 1.21.11 -Mode ui-timing -World ClubVerification
.\tools\verify-client.ps1 -Version 1.21.1 -Mode bench
```

Create the disposable world first with the matching version's `:runClient` task. Choose the world directory name for `-World`. Add `-Offline` if Gradle has the required inputs. The benchmark creates a separate world. Use a fresh run directory for repeated benchmark runs. Run the normal and UI scenarios on all four versions. Inspect screenshots at small and wide dimensions, in both languages and at GUI scales 1–4. Keep reports from each run before reusing a directory.

For an interrupted launch test, use a separate disposable instance with a test journal containing `STARTING 100 -` at `run/config/club_recovery_state`. Run with `-Mode recovery-check`. Require a positive recovery log entry. This check can clear a test journal to schedule a normal startup.

### Checks before distribution

- Inspect the Clover HUD and menu against snow, sky and a dark interior. Resize the window, change GUI scale and reload resources. Check text contrast and verify that the tinted fallback remains readable if the backdrop is unavailable. The JAR check verifies the fonts and shader resources. Only the game can confirm rendering.
- Check the 0:08 to 0:07 transition in both effect orientations. Check 0:01, expiration and an infinite effect. Compare the warning with the settings preview. Change FPS from 100 to 99, sprint state, durability and hand without moving the widgets. Repeat with saved positions and after undo.
- Switch No Fire Overlay on and off in first person. Test F1 and a missing HUD. Check that no separate Burning widget, hit area or saved layout reservation remains.
- Test both main-arm choices with empty hands, a sword, a second item, a shield, a filled map and food. Compare both skin widths and sleeve settings. Switch slots quickly and inspect the outgoing stack. Repeat with neutral transforms and with scale 0.50, X +0.37, Y −0.55 and Z −0.53 on both sides. Verify single-side reset, explicit copy, undo and restart.
- Press and release Tab in-world with effects inside and outside the player list area. Compare opacity and tint across touching and separated Clover widgets. Change just one widget, undo and reopen the editor. Repeat after a full restart.
- Search for Offset X, use Enter to focus and open Hands, then compare Tab and Shift+Tab. Check Esc, saved scroll position and a slider dragged past the panel edge.

- Exercise copy, cancel, merge, explicit replacement, selection by section and review of the latest backup. Try Fullbright on V locally and Toggle Sprint on V in a complete incoming file. Reject duplicates inside one incoming file.
- Try both states of Low Shield and Small Totem. Check the sound test, a real threshold crossing and an equipment swap. Confirm hit outlines in a permitted test environment with two actual clients, damage attribution, occlusion, no damage and expiry.
- Check dark and bright scenes with and without Fullbright. Verify the player's gamma remains unchanged. Test the desired renderer and shader combinations individually. The optional Gradle flags `-PclubCompat` and `-PclubIris` are scoped to the pinned 1.21.1 development dependencies.
- Use the timing report to distinguish first draw, typical frame cost and p95/p99. Repeat on an idle machine with fixed settings. A skipped probe leaves coverage open. An invalid benchmark provides no FPS claim.

## Testing the built JAR and local multiplayer

Use a separate development directory and a disposable test world for each Minecraft version. Set Java and javac to JDK 21. `clubRuntimeData` records the resolved game libraries without launching the game. Generate the data in the same project directory used below. On Windows, for example,

```powershell
.\gradlew.bat -I tools/qa/runtime.gradle clubRuntimeData build
python tools/qa/check-release.py 1.21.11 .\versions\1.21.11\run\saves\ClubVerification .\build\smoke-11
python tools/qa/check-pair.py .\versions\1.21.11\run\saves\ClubVerification .\build\pair-11
```

Use a new output directory on every run. The scripts copy the specified save. The release probe uses the cached Minecraft client, production Fabric Loader mappings and the exact remapped Club JAR. A separate QA mod checks the file origin, waits for the world and menu, locates Hands and exports the profile. Require a zero exit status and `release-result.txt` with the expected SHA-256. Repeat for all four releases. The local test account does not sign in to Realms. Review the log for other errors.

The pair test uses Minecraft 1.21.11 in two processes with synthetic local identities. The host opens an integrated server on loopback only. The server sends normal damage events with and without attribution. Inspect the before, visible and wall PNGs in the host screenshots folder as well as both reports. A wall must hide the outline while the timer is still active. Dedicated servers, third-party server plugins and authenticated multiplayer need separate coverage.

## Dense scenes and renderer combinations

Run `.\tools\verify-client.ps1 -Version 1.21.11 -Mode load-check -World ClubVerification` on each version. The report must contain four CPU windows with at least ten samples each, alternating Fullbright on a scene with 80 test players. Check gamma and restoration. Only 1.21.1 reports direct GL draw counts.

Test the pinned renderers on 1.21.1. Start with `-PclubCompat` and `CLUB_EXPECT_SODIUM=1`. Add `-PclubIris` and `CLUB_EXPECT_IRIS=1` for Iris. For the active shader pass, place the folder `tools/qa/ClubQA` in the test instance's shaderpacks directory and select ClubQA in Iris. The simple color pass exercises pipeline activation. Use an actual pack with shadows for shadow-quality testing.

```powershell
$env:CLUB_HARNESS='load-check'
$env:CLUB_EXPECT_SODIUM='1'
$env:CLUB_EXPECT_IRIS='1'
$env:CLUB_EXPECT_SHADER='1'
$stamp=[DateTime]::UtcNow
.\gradlew.bat :1.21.1:runClient -PclubCompat -PclubIris '--args=--quickPlaySingleplayer ClubVerification'
if ($LASTEXITCODE) {throw 'Failed to launch test client'}
.\tools\verify-client.ps1 -Version 1.21.1 -Mode load-check -Report .\versions\1.21.1\run\club-harness-report.txt -StartedUtc $stamp
```

Use a fresh shell for each combination. The active pack must be reported before and during the test. Run the lighting fixture separately to compare the four screenshots. Keep skipped and invalid measurements visible in the report.

## Rollback

Close the test instance. Restore the earlier JAR for that exact Minecraft version. Keep a copy of the active settings, then restore the required pre-import backup or the original profile. To roll back source edits, compare the candidate and saved source snapshot first and preserve unrelated local changes.


## Menu regression

After generating runtime data, run the menu probe from the repository root in an isolated directory. Pass a disposable world from the requested Minecraft version. This probe copies it, creates a separate production Fabric instance, changes the copy's settings and plays a quiet test chime. It does ten passes over each catalogue entry, including profile review, cancellation, confirmation and backup. On 1.21.1 it also checks the background frame cap. On 1.21.11 it saves screenshots of both themes and tests lightweight mode. For example, in PowerShell with a disposable world at `build/ClubSmoke` run

```powershell
.\gradlew.bat --offline -I tools/qa/runtime.gradle clubRuntimeData build
python tools/qa/menu/launch.py 1.21.11 build/ClubSmoke build/check11
$env:QA_MODE='restart'
$env:QA_FROM='check11'
python tools/qa/menu/launch.py 1.21.11 build/ClubSmoke build/restore11
Remove-Item Env:QA_MODE, Env:QA_FROM
```

Check the output directory for `steps.txt` and `release-result.txt`. A sound event confirms delivery to the Minecraft sound manager. It does not measure speaker output.
