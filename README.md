# Fire-TV-remote
Local Fire Remote v0.1. Experimental Android remote for Fire TV over private LAN. Pair using the displayed PIN. Hardware compatibility is untested. APK build available from Actions.

## v0.2
PIN acceptance no longer depends on a second status check. Longer timeouts, connection-close handling, and endpoint-specific errors. Download the APK from Releases. Retest on a physical Fire TV.

## v0.3
Directional buttons use the native keyDown/keyUp pair for Fine (100ms), Medium (350ms), and Long (900ms). Single sends a discrete legacy key event. Press-and-hold repeats bounded pulses; the step setting is saved. These durations are not guaranteed pixel distances: the browser controls pointer speed. True mouse tracking is not implemented. Retest on a physical TV.

## v0.4
Replaces movement presets with a saved slider: single tap, then 25–675 ms in 5 ms increments. Previous Fine/Medium/Long settings migrate to 75/265/675 ms (25% shorter, rounded to the nearest 5 ms). Actual cursor displacement depends on Fire TV and network timing. Directional hold-to-repeat is unchanged.

## v0.4.1
Rebuild of v0.4; no movement or pairing changes. CI checks ZIP integrity, package metadata, signatures and byte equality of the release download. Debug signing can differ between CI runs; a clean install may be necessary until a private persistent signing key is configured. On installation failure, record the exact Android Package Installer message.

## v0.5
Adds a switchable Wi-Fi trackpad mode with drag-to-move, tap-to-select, a dedicated click button and separate saved 25–200% sensitivity (default 75%). The trackpad converts finger movement into bounded directional key pulses; it is not a native Bluetooth mouse. Unsent motion is discarded on release, focus loss or mode switch to reduce cursor drift. Multi-finger gestures are not supported yet. Existing arrows and slider remain available. APK signature and release integrity checks remain enabled.

## v0.6
Shared Hold/Release button in both arrow and trackpad modes. Hold sends select keyDown, Release sends select keyUp; use arrows or trackpad while held. Mode changes preserve the hold. OK releases an active hold, other non-movement buttons release before their normal action can be used, and leaving the app or losing focus attempts release. Failed release can be retried. Actual scrollbar dragging depends on whether the TV browser maps held Select to a mouse-button hold. No native mouse-wheel support yet.

## v0.7
Native black/orange restyle. Custom circular wheel remains usable in both modes; gray trackpad expands upward above the shared slider while the wheel shrinks and moves up. Closing it centers and enlarges the wheel. Slider shows arrow step in Arrows mode and trackpad sensitivity in Trackpad mode. Existing Hold/Release behavior, pairing and controls remain; Devices/Wake/Power move into header menu. Visuals and touch hit testing need physical-phone testing. APK release integrity checks unchanged.

## v0.7.1
Recover from a connection refusal or a TCP connection timeout before sending a command by activating the remote service through DIAL and waiting for port 8080. Recovery is bounded and rate-limited; response timeouts are not automatically replayed. Pairing remains intact. Manual Reconnect in header menu, tappable compact diagnostics, explicit Legacy keyboard option. Browser text-entry support and recovery still require physical-device testing.

## v0.7.2
Keyboard dialog stays open after sending or failure, preserving draft text in memory only. Check field queries native keyboard state and mode without exposing receiver text. Send requires visible/text state when the endpoint is supported; explicit Legacy remains available for older firmware/custom keyboards. HTTP success is not a guarantee of visible input. Compare a native Fire TV home search field with the browser field. Bluetooth HID is not implemented.

## v0.8
Live typing is opt-in and debounced. It reads the active field, checks the previously confirmed value, sends the new whole string and verifies readback. If the receiver appends instead of replaces or hides field text, live mode stops; no automatic retry or legacy replay. Backspace respects selection/Unicode code points; Clear empties the draft and synchronizes in Live mode. Manual Send can explicitly clear a readable field. Saved text is AES-GCM encrypted in app-private preferences using an authentication-required Android Keystore key, with phone screen lock confirmation for save/load/delete. Loaded values are masked, never auto-sent. Keyboard windows block screenshots; no cloud sync or backup. Removing the app or changing/resetting screen lock can lose access to saved entries. Browser/firmware compatibility requires testing.

## v0.9
Home sends an explicit keyDown/keyUp pulse (120 ms); long-press Home requests a 1.5-second Home hold for the Fire TV quick-access panel. Both need physical TV verification. Menu retains its native context-sensitive command (in Silk this shows browser navigation). Apps shortcuts removed; Keyboard fills the bottom row. Existing active Hold must be released before non-movement commands. Saved-text vault unchanged. Debug signing can differ across CI runs; uninstalling removes saved entries.

## v0.9.1
Default Home now attempts to launch the stock Fire TV launcher via the paired REST app-launch endpoint, instead of repeating the already unsuccessful key events. The header menu offers per-device Home method selection (stock launcher, standard key, key-down/up, alternate launcher if installed) and device firmware information. No Apps shortcuts restored, no ADB required. A successful HTTP response does not guarantee the launcher appeared on this firmware; hardware testing is required. Existing saved text vault retained.

## v0.10
Adds experimental single-tap Vol −, Mute, Vol + using community-reported Wi-Fi action names volume_down, mute, volume_up. No fabricated absolute volume slider. HTTP success does not prove an audible change. Fire TV Stick HDMI stream may be fixed; external TV gain normally needs CEC/IR. Volume help in header menu. Existing Home method, saved text and navigation preserved. No ADB or additional permissions introduced. Actual TV volume behavior is unverified.

## v0.10.1
Uses the selected orange D-pad artwork (resized from the provided image to 192×192 WebP) as the launcher icon and in-app header mark. No change to remote commands, pairing or encrypted saved text. Launcher shape may vary by device. Debug signing is unchanged.
