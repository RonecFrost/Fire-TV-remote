# Fire-TV-remote
Local Fire Remote v0.1. Experimental Android remote for Fire TV over private LAN. Pair using the displayed PIN. Hardware compatibility is untested. APK build available from Actions.

## v0.2
PIN acceptance no longer depends on a second status check. Longer timeouts, connection-close handling, and endpoint-specific errors. Download the APK from Releases. Retest on a physical Fire TV.

## v0.3
Directional buttons use the native keyDown/keyUp pair for Fine (100ms), Medium (350ms), and Long (900ms). Single sends a discrete legacy key event. Press-and-hold repeats bounded pulses; the step setting is saved. These durations are not guaranteed pixel distances: the browser controls pointer speed. True mouse tracking is not implemented. Retest on a physical TV.
