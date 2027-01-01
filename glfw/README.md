# prostor-glfw

Windows, their monitors and what the user does, by GLFW 3.4. A `ProstorApp` has it all already: `app.window`, `app.input`, `engine/README.md`, 2. What GLFW does by one call is not wrapped: every class has its
`handle`, and titles, icons, cursors, the clipboard, `glfwWindowShouldClose` are called on it. How it is made and tested: `DESIGN.md`, for who changes this module.

## What a program writes
```scala
val glfw = scope(new Glfw)
val window = scope(new GlfwWindow(glfw, "Fly", 1280, 720))
val instance = scope(new VulkanInstance("fly", VulkanValidation.Off, glfw.surfaceExtensions))
given device: VulkanDevice = scope(new VulkanDevice(instance, VulkanNeeds(Set(VulkanFeature.Swapchain))))
val surface = scope(new VulkanWindowSurface("main", window))
val frames = scope(new VulkanFrames)
val controllers = new GlfwControllers(glfw)

while (!glfwWindowShouldClose(window.handle)) {
  frames.await()
  surface.acquire()                                                // false while the window is minimized: a frame shown nowhere
  glfw.poll()                                                      // after the waits: what is read now is the newest there is
  controllers.read()

  if (window.keys.wasPressed(GLFW_KEY_F11)) { if (window.isFullScreen) window.leaveFullScreen() else window.fullScreen() }
  window.mouse.isCaptured = window.mouse.buttons.isDown(GLFW_MOUSE_BUTTON_RIGHT)
  if (window.mouse.isCaptured) camera.turn(window.mouse.dx, window.mouse.dy)
  if (window.keys.isDown(GLFW_KEY_W)) camera.go()
  for (controller <- controllers.connected) camera.steer(controller.axes(0))

  frames.frame { list =>
    camera.draw(list)
    list.show(camera.picture, surface)
  }
}
```

`GlfwReadmeSuite` compiles and runs it.
```scala signatures
new Glfw(hasDesktop = true)
new GlfwWindow(glfw, title, startWidth, startHeight, isShown = true)
window.fullScreen(on = monitor); window.span(over = glfw.monitors); window.leaveFullScreen()
window.typed: String; window.dropped: ArraySeq[String]         // letters, and files dropped on the window, of this frame; `mouse` is where they were let go, but on Wayland
window.isFocused; window.isMinimized; window.scale: Double
window.isCloseAsked; window.keepOpen(); window.hide(); window.show()
mouse.x; mouse.y; mouse.dx; mouse.dy; mouse.wheelX; mouse.wheelY; mouse.isInside; mouse.isCaptured
glfw.monitors: ArraySeq[GlfwMonitor]                           // name, place, size in pixels and metres, refreshHz, scale
```

## Conventions
- **Input is a state, read once a frame**, not a stream of events: everybody who asks in one frame gets one answer, and nobody has to be subscribed. `glfw.poll()`
  begins it anew for all windows. A tap shorter than a frame is not lost: `wasPressed` is true for the frame though `isDown` is false. Moves and turns of the wheel are
  sums since the last poll. The order of a press and a letter inside one frame is lost; who needs it (imgui has a backend of its own) sets a callback of GLFW on
  `handle` and calls the one that was there, after `GlfwWindow` is made.
- **Pixels.** `width`, `height`, `mouse.x`, `mouse.y` are pixels of the picture, `y` down from the top as in GLFW. `scale` is what a font is multiplied by.
  Places of monitors are in units of the desktop: pixels on X11 and Windows, on Wayland pixels divided by its scale.
- **A window opens as large as it is asked for, times `scale`**, as other programs do: 1280×720 at 200 % has 2560×1440 pixels. If the work area of its monitor is too small for that, it is as large as fits, in the same
  shape. From then on its size is the user's: on a monitor of another scale it keeps its pixels, and `leaveFullScreen` brings back the size it had. At a scale of 1, and with `hasDesktop = false`, it has just the pixels it is asked for.
  Exact pixels at any scale: `glfwSetWindowSize(window.handle, 1920, 1080)` after it is made; on Wayland those are units.
- **`isCloseAsked`** is a wish of the user, and the program does what it likes with it: `keepOpen()`, `hide()`, or the end of the loop.
- **`isShown = false`** makes a window that waits for its `show()`, when there is a picture for it: a new one is white and answers the system only in `glfw.poll()`. `fullScreen` and `span` of a
  hidden window wait for the `show()` too, for GLFW would put it on the desktop at once.
- **`new Glfw(hasDesktop = false)`** is for tests: its windows are in memory, on any system and without a display, and nobody sees them. They are shown, resized, put away, full screen and focused as others, with one monitor of 1920×1080 and a clipboard of
  their own, but no key comes by itself: call the callbacks of the `handle`. No controllers, and no surface is needed for them.
- **Buttons of one's own** are a `GlfwButtons` too: `begin`, `set` and `forget` are open, for keys joined of several windows, pressed by a test or answered to already.
- **Hints are GLFW's own**: `glfwWindowHint(GLFW_DECORATED, GLFW_FALSE)` between `new Glfw` and `new GlfwWindow`. The window sets those for Vulkan itself.
- **Keys** are `GLFW_KEY_…`, places on the keyboard and not letters: W is where it is on a US keyboard. Letters are in `typed`. A window that loses the focus has
  all its keys and buttons up.
- **One thread**, that of `main`, owns GLFW and the queue of the device.
- **Close** the surface before the window, windows before `Glfw`: a `CloseableScope` does. A window closed first is refused by name: Wayland ends the connection of
  such a program, NVIDIA loses the device.

## Several monitors
| | One window over all: `span` | A window a monitor: `fullScreen(monitor)` |
|---|---|---|
| Shown | one picture, one swapchain | a surface each; one present shows them all |
| For | a cockpit of three equal monitors | monitors that differ in size or rate, an editor with a second view |
| Not on | Wayland, which lets no program place a window: refused by name; over a single monitor it is `fullScreen` there too | |

`glfw.monitors` go from left to right, as they are at the call: GLFW tells of a monitor that comes or goes, not of a mode or a place that changes. Three monitors joined by the driver (NVIDIA Surround) are one, 48:9. A size in metres is what the monitor tells: 0 or
nonsense for some. `glfw.canSpan` is false on Wayland; of a window over several `window.monitor` is the middle one, `window.monitorsCovered` how many. Which three are a row, and what is seen through them: `monitors/README.md`.

## Controllers
`GlfwControllers.read()` gives wheels, pedals, sticks and gamepads as they are: `axes` from -1 to 1, a released pedal is at an end and not at 0; hats are the last buttons,
four each. `guid` is what settings are kept by, it is the same for two equal devices. Buttons of gamepads by name: `app.input.pad` of `prostor-engine`, or glfwGetGamepadState of `controller.slot`.
**No force feedback**: GLFW has none, a wheel that pushes back needs SDL3 beside this.

## What to know
- **Ask GLFW nothing in a frame**, `glfwGetWindowSize` for one: a question to the X server waits 10 to 37 ms at times. Sizes, focus and hover are here already.
- **A window that is put away** is `isMinimized`, not of size 0: on X11 it keeps its size.
- A window under a compositor repeats a frame now and then; full screen goes around it. It keeps the mode of the desktop.
- **Windows** stops `glfwPollEvents` while the user drags the border: the picture stands still.
- A monitor that is unplugged leaves its window plain at the next `poll`. A `GlfwMonitor` kept from before is refused by name.
- `span` on X11 needs Xinerama: where it is off, or its library is not there, the panels of the desktop stay over the picture.
