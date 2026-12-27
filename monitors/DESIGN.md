# prostor-monitors: how it is made

For who changes the module; how to use it is in `README.md`.

| Class | Role |
|---|---|
| `MonitorRig`, `MonitorCount` | how a player's monitors stand, by a ruler, and the `Displays` of it. No window |
| `MonitorDesk` | the monitors of a desk: which three are a row, why none are, what is known before a word. A value made of a list, so any desk is a test |
| `DeskWindow`, `WindowSpread` | a window on that desk and how far it goes over it |
| `RigPanel`, `NumberRow`, `SeenMonitor` | the panel; a number in it, with steps and a field to type in; what a tape measure would say |

## Why so
- **The field of view is a scale beside the distance**: where it only follows from the distance, players look for it and do not find it. `displaysAt` moves the eyes along the normal of the middle
  picture, all monitors with them, and so does a scale. Each picture stays a window with its frames, so a line goes on straight over a seam at any field of view. *Rejected*: turning three equal cameras, for then frames and unequal
  turns are lost, and lines break at a seam unless the desk happens to be round.
- **A scale is kept and not an angle**: with an angle the distance and the size of a monitor would do nothing, and a click on "true size" would be true until the next of them. *Rejected* too: the distance alone,
  which the fov moves, for then what the tape measure said is forgotten and there is no way back to it.
- **A program with an angle of its own is asked for it by the panel**, `fovY`: the first move of the distance or the size begins from the picture that is seen, and tells its scale.
- **The program's angle gives way** to the player's in `displaysAt` itself, and `zoom` is apart: with a method to ask for the angle, each program that forgot it would have a slider that does nothing.
- **The eyes aside go nearer with the rest**, by the same share: the middle picture keeps the look it has for the player.
- **The usual desk**, before a word: sides at 45°, frames of 1 cm, 70 cm from the eyes. Round it would be 48° for a width of 60 cm. In line, the first guess before, is the desk of few.
- **`count` may be `Auto`**: the numbers of a player are one value for the window and for the triple, so nothing has to be kept twice or put back.
- **The panel asks for `count` only where it means something**: three that a driver joins, or a player who has told it before. On an ordinary desk the row above it, a window, full screen, over three, says the same.
- **Three by the width of the window**, more than 2.5 monitors, and not by its shape: *rejected* "wider than √3 panels" by aspect, for a window of 1600×400 is no triple.
- **Exactly one row or none.** Four in a row have two, and nobody knows which is meant. A gap or a step in height is refused, not mended: `span` is one rectangle, and a row with a step would show each monitor other lines
  than its neighbour.
- **One name for the three**, that of the middle one: a window drifts between monitors, and by the monitor under it the numbers would be lost on the way. The other two names are tried when nothing is under the first, for files of
  before.
- **Joined by the driver** is wider than 3.8 heights: 32:9 is 3.6, three of 4:3 are 4. **Corrected frames** are told by width alone: up to 12 % beyond three of 16:9. 48:10 is narrower than that and gives none. Three of 21:9
  are as well over it and give none: the player tells.
- **A window that is put away has no size**, on Windows 0: `area` is one pixel at least, so no camera is of nothing.
- **Numbers of a file are clamped, those of a program are refused**: a file may be of another version or a hand's, and the rest of it is worth keeping.
- `DeskWindow` asks the system when the window has moved, by `GlfwWindow.placeChanges`, and once more at a turn: a question to an X server may take 30 ms.
- **Left out**: a near plane as a number of the player's, for `displays.copy(near = 0.05)` is the program's to say; sides turned beyond 90°, for nobody sits so.

## Tests
`MonitorRigSuite` and `MonitorDeskSuite` need nothing. `DeskWindowSuite` takes the screen, so it runs where `PROSTOR_FULL_SCREEN=1` lets it, on a hidden display cut into three:

```
PROSTOR_FULL_SCREEN=1 HIDDEN_SCREEN=3840x720 HIDDEN_MONITORS="left 1280x720+0+0 middle 1280x720+1280+0 right 1280x720+2560+0" tools/hidden-display sbt monitors/test
```
Xvfb has one output, and GLFW counts outputs, so `tools/several-monitors.c` stands before `libXrandr` there and tells each monitor of the server as an output. GLFW, `span`, Xinerama and the window manager are real; that a
driver with three cables does the same is not proved by it. metacity alone gets `tools/metacity-monitors.c`, against a fault of its own when a monitor goes (`glfw/DESIGN.md`): without it the test of unplugging failed in 2 runs of 9.
