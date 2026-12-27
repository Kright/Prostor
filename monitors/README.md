# prostor-monitors

Three monitors in a row before a player, as a game for a triple screen needs them: which monitors of the desk are such a row, a window over them, where they stand before the eyes and what is seen through each,
and a panel where a player tells all this with a ruler, and the field of view. With no word from anybody the picture is already a right one for a usual desk. It needs no `prostor-engine` and draws nothing itself. How it is made: `DESIGN.md`.

## From one window to a triple
**In a `ProstorApp`** there is nothing to do: `app.look(pose, fovY)` gives three displays while the window lies over three monitors, and with `inspector = true` F11 goes from a window to full screen, to three
monitors, and back. The panel, kept in the settings of the player:
```scala
if (app.input.wasPressed(GLFW_KEY_M)) app.inspecting.nn.show(AppPanel.Monitors)
```
**A player has to find it**: name the key on the screen and put it at the top of a menu, as `sbt islands/run` does. More of it: `engine/README.md`, 4.

**With a renderer of your own** it takes a window of `prostor-glfw`; the panel is calls of Dear ImGui, for `prostor-imgui` or whatever draws them:
```scala
val on = new DeskWindow(window)
val panel = new RigPanel(on)
var told = Option.when(Files.exists(file))(MonitorRig.parse(Files.readString(file)))

while (!glfwWindowShouldClose(window.handle)) {
  glfw.poll()
  if (window.keys.wasPressed(GLFW_KEY_F11)) on.spread = on.next()         // a window, one monitor, three, a window
  val rig = told.getOrElse(on.desk.guess)
  input.frame(dt = 1.0 / 60) {
    if (ImGui.begin("Monitors")) {
      val changed = panel.draw(rig, ArraySeq(on.area), fovY = 0.9)
      if (changed != rig) told = Some(changed)
    }
    ImGui.end()
  }

  val displays = on.displaysAt(fovY = 0.9, rig)                           // or on.displays(rig), and `draw` without `fovY`: the true size of the world
  val viewpoint = displays.viewpoint(pose, ArraySeq(on.area))
  for (group <- viewpoint.groups) {
    yours.draw(group.cameras(0), DisplayArea(group.x, group.y, group.width, group.height))
  }
  yours.drawMenu(displays.middleOf(ArraySeq(on.area)))
}
told.foreach(rig => Files.writeString(file, rig.text))
```
`MonitorsReadmeSuite` compiles and runs it. Each `Camera` is an ordinary one, with a frustum that is not symmetric: `camera.toClip(origin)` is its matrix (`view/README.md`).

**Without a window of ours**: `MonitorRig` alone is arithmetic, `rig.displays(ArraySeq(DisplayArea(0, 0, 7680, 1440)), isOverThree = true)`, and `MonitorDesk` takes a list of `GlfwMonitor` made by anybody.

## The numbers of a player
```scala signatures
MonitorRig(count = MonitorCount.Auto, width = 0.6, distance = 0.7, leftTurn = Math.PI / 4, rightTurn = Math.PI / 4, frame = 0.01, eyesRight = 0, eyesUp = 0, hiddenPixels = 0, scaleOfOne = null, scaleOfThree = null)
rig.displays(windows, isOverThree = false): Displays           // as through a window behind the monitors, the world in its true size
rig.displaysAt(fovY, windows, isOverThree = false, zoom = 1): Displays  // the middle picture at `fovY`. Both: until the player has told a scale
rig.text: String; MonitorRig.parse(text): MonitorRig
MonitorRig.widthOf(diagonalInches, aspect): Double             // 27 inches at 16:9 are 0.598 m
SeenMonitor.of(screen, …): SeenMonitor                         // how far a monitor is and at what angle it is seen, for a tape measure
```
- **Metres and radians, all three monitors alike.** `width` is that of a picture without its frame, `frame` that of one monitor beside its picture, a turn is 0 for a monitor in line with the middle one.
- **`count`**: `Auto` is three displays while the window lies over three monitors and one else. A player who has chosen `One` or `Three` keeps it.
- **`displays` or `displaysAt`**: what the program begins with. The first is right for a cockpit, where a hand is as large as a hand; a middle monitor of 27 inches at 70 cm is 27 degrees high then. The second is for a game
  with a field of view of its own, a camera behind a plane. Lines go straight over the seams in both.
- **The field of view and the distance are one thing.** For a distance one angle is true, and a wider one is right for eyes so much nearer: `scaleOfOne`, `scaleOfThree` say how much, 0.5 for all half as large as in
  life. The slider of the fov sets the scale, the panel tells for what distance the picture is right, and "true size" is 1. Once told it holds in `displays` and in `displaysAt`, so no slider is idle in either; the
  distance and the size of a monitor change the angle as they do on a desk. One monitor and three have a scale each, for the sides have what one has to be wide for.
- **Zoom is `zoom`**, 2 for twice as large, of whatever the player has set; what a program puts into `fovY` while it runs is lost once they have.
- **A file outlives its writer**: what is missing is the default, a number out of its limits is brought within them, a word where a number should be is refused by name. A constructor refuses what is out of its limits.
- **`hiddenPixels`**: what a driver that corrects frames ("bezel correction") renders between two pictures and does not show. They count while the window is over all of its monitors.

## The desk and the window
```scala signatures
new DeskWindow(window)
on.next(takesThree = true): WindowSpread                       // what F11 goes to; `on.spread = …` goes there
on.refusal: String | Null                                      // why not over three, in words for a player
on.isOverThree: Boolean
on.displays(rig): Displays; on.displaysAt(fovY, rig, zoom = 1): Displays
on.desk: MonitorDesk                                           // `row`, `names`, `guess`, `text`, as the monitors are now
new RigPanel(of)                                               // of a `DeskWindow`, or null for numbers alone
panel.draw(rig, windows, fovY = null, …): MonitorRig           // inside a window of ImGui; `fovY` as in `displaysAt`, null for `displays`
```
- **What suits**: three monitors of equal pixels, side by side without a gap, at one height. A fourth one elsewhere is left alone. Two, four in a row, unequal ones and Wayland do not, and `refusal` says which it is:
  "the three monitors have to be of one size, and they are 2560x1440, 2560x1440, 1920x1080".
- **Nothing here is an error**: `on.spread = WindowSpread.Three` where it cannot be is full screen on one monitor. A monitor that is unplugged leaves a plain window at the next `poll`.
- **Three that the driver joins** (NVIDIA Surround, AMD Eyefinity) are one monitor of 48:9: its full screen is the triple, and a corrected frame is guessed by the width.
- **Keep the numbers under `on.desk.names(0)`** if there may be several desks: it is the middle monitor of the three, whichever of them the window is on, so nothing is lost on the way back to a window.
- **Menus and text go to the middle**, `displays.middleOf(windows)`: in the middle of the window, for a player looks there and a seam cuts letters.
- A size that the monitor tells is taken, one of none or of nonsense is 60 cm.

## What is not here
Two monitors, one above another, unequal ones, a window for each: `Displays(screens)` takes any rectangles, `rig.displays` takes three windows, and `glfw/README.md` puts them on the monitors. Eyes that move with the head:
make `eyesRight` and `eyesUp` anew each frame. The picture to check the numbers by is `MonitorChart` of `prostor-tone`; `sbt screens` shows it.
