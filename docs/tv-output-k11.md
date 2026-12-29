# TV output · HDR calibration and Android typing

Implemented on the 0.3.0 base (92d78d249), following the drawing.

## Verification on 28 December 2026

The Odin 3 Portal ran Ocarina of Time on a private 1920 × 1080 virtual display in a debug build. Android reported HDR10 on the handheld and SDR on that display. Colour and HDR omitted the calibration row. A controller opened the profile editor on the TV. When Android could not show its keyboard there, the controller keyboard returned twice, keeping the edited name and the cursor before the last digit. X removed the inserted character and Start saved the name. After touch moved the menu to the handheld, Android typing worked there. Save, load, disconnection while paused and quit passed. Local captures are in `build/proof/k11.png`.

The test display helper is outside app sources. After the display check, guards were tightened for changes of display during manual adjustment, a disappearing presentation and missing Vulkan colour-space support. The debug build without the helper and 158 targeted unit tests passed. No new strings.

Still to check on an HDR10 TV: actual switching, clipping of the sun, normal white, X comparison, cancellation, reconnect and the saved values on each screen. A TV that permits Android input is needed to check the installed keyboard there. Android may redirect it briefly. An unidentified generic display keeps calibration for the connection only. Two TVs reporting the same product and name cannot be distinguished. Fallback preserves edits within the open field. If the TV is unplugged, the existing pause menu can reopen its parent page and discard an unsubmitted nested dialog.

## Design and original test plan

![Proposed TV calibration and text entry](tv-output-k11.svg)

The TV should show both the control and its effect. The drawing uses the existing two-step HDR flow and the controller profile editor. The keyboard is an example. The installed Android keyboard owns its appearance. The sun in the illustration cannot measure a screen.

## Which screen wins

| While playing | HDR calibration | Text entry |
| --- | --- | --- |
| TV only or TV + Game info, menu on TV | Test the connected TV on the TV | Keep the field and requested keyboard on the TV where supported |
| TV showing the game, menu opened by handheld touch | Temporarily show both HDR steps on the TV, then return to the invoking row | Follow the touched field on the handheld |
| TV disconnected during either action | Cancel unfinished calibration, restore the handheld picture and keep the game paused | Close the remote editor and carry the draft back to the same field without submitting |
| Mirror, built-in second screen, standalone handheld or Android TV | Existing behavior | Existing behavior |

Use the **active external game display** in [GameDisplay](../app/src/main/java/com/joeysretro/joey64/video/GameDisplay.kt), excluding built-in panels. A saved TV output preference, an attached cable or a companion page alone is insufficient. Keep [OtherScreen.menuThere](../app/src/main/java/com/joeysretro/joey64/video/OtherScreen.kt) for normal routing. The touch exception above preserves intentional local typing. A sleeping handheld must never be a required step for a controller user.

## HDR needs a TV target before it needs a popup

In [MainActivity.moveHdr](../app/src/main/java/com/joeysretro/joey64/MainActivity.kt), moving away turns native HDR off and clears HdrGame.now. [VideoTab](../app/src/main/java/com/joeysretro/joey64/launcher/screens/VideoTab.kt) reads the handheld’s Hdr.screen. [HdrCalibration](../app/src/main/java/com/joeysretro/joey64/launcher/screens/HdrCalibration.kt) calls bringHere when a remote menu has no live HDR game. Just removing that call would still calibrate the wrong screen.

1. Expose the current TV display, Presentation window and surface generation from GameDisplay. Resolve Hdr.read(display) for the TV even if the handheld is SDR. Pass the result explicitly to the Video row, manual sliders, reset, calibration, HdrStore and live game output. Keep the handheld’s global screen intact. Re-resolve on display or mode change.
2. First prove the TV path can show HDR10 with a real cable, active renderer and driver. Apply Hdr.window to the Presentation and drive the native HDR surface for that same display. Confirm the resulting output and restore SDR on failure. If the TV or path is SDR-only, keep TV calibration unavailable. Never save a failed TV attempt against the handheld or mark a cable loss as a driver failure.
3. Show the existing sun, normal-white comparison and completion controls on that display. Use the paused game where supported. A standalone test picture requires its own TV window and HDR-capable surface. Never offer a successful setup if the game cannot use the values. Keep the other screen’s brightness and page unchanged.
4. Store the two completed values against the TV. [HdrStore](../app/src/main/java/com/joeysretro/joey64/video/Hdr.kt) already keys picks by screen. Distinguish an external TV from the handheld, avoid persisting a transient display number and keep ambiguous generic TV identities session-only. Use a fixed TV reference for normal white and ignore changes to the handheld brightness slider. Keep the existing per-game HDR switch semantics.
5. On completion, reapply the saved TV values to play. On Back, restore the previous values. On unplug, discard the unfinished pair, release the TV preview and restore the local HDR state. Ignore late callbacks from the old surface. Keep the existing focus and lost-display pause handling.

## Android typing needs real window focus

[FarMenu](../app/src/main/java/com/joeysretro/joey64/FarMenu.kt) keeps its window non-focusable to protect gamepad input. Its Typing adapter puts a 1×1 editor inside the handheld activity. [ControllerTextField](../app/src/main/java/com/joeysretro/joey64/launcher/components/ControllerTextField.kt) starts with Joey64’s keyboard on TV. Choosing Android then opens the local editor.

Android can put its keyboard on the focused display, redirect it to the default screen or suppress it according to display policy. An app cannot promise an Android keyboard on every TV. [Android multi-display input method support](https://source.android.com/docs/core/display/multi_display/ime-support)

1. Retain the controller keyboard as the normal TV entry point. When Android is requested, try a temporary focusable editor window on the active TV with its display context and window token. Leave the game and menu windows non-focusable. Never change device policy. Keep the game paused and suspend duplicate forwarding of controller events to the underlying menu.
2. Put the actual editable field above the IME insets. Wait for attachment and real window focus before asking the display’s input manager to show it. Preserve selection, composition, password masking, code line breaks and the field’s existing Done action. Extend FarTyping beyond the string-only callback so edits do not keep moving the cursor to the end.
3. Check the TV window’s IME visibility and the handheld window where observable. A request being accepted does not prove placement. If the TV cannot host the IME, dismiss any redirected keyboard, close the temporary window and reopen Joey64’s keyboard on the TV with the draft intact. Allow physical keyboard entry without requiring a visible IME. Keep an explicit handheld typing path for input methods the controller layout cannot supply.
4. Consume Back once, close the editor and restore menu focus. Done calls the original action once. Releasing a button must not resume play. Clear the editor and input connection on disposal, a second request, unplug or loss of the TV. Keep private drafts in memory only.

## Checks before enabling either change

- Test routing independently of Android with TV only, TV + Game info, Mirror, built-in swap, handheld touch, a new TV using an old display ID and a missing TV. Verify no cross-screen writes after unplug.
- On a simulated TV check placement, gamepad navigation, repeated opens, focus after Back and Done, multiline input, masked fields, rotation and cable loss. Exercise both allowed and redirected keyboards. Verify a handheld-only field still behaves normally.
- On a real HDR10 TV check an SDR handheld and the reverse combination. Confirm TV HDR signaling, white levels, X comparison, persistence across reconnect, cancellation in both steps and no change to handheld calibration. Repeat with an SDR TV. A simulator screenshot cannot establish HDR accuracy.
- Run a controller-only pass with the handheld dark. Record menu position, keyboard position, return focus and pause state. A briefly redirected system keyboard remains a platform risk to check on hardware.

Review the fallback and touch behavior before implementation. No new setting or player-facing message is proposed.
