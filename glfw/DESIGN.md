# prostor-glfw: how it is made

For who changes the module; how to use it is in `README.md`. Windows and input by GLFW 3.4: the `VulkanWindow` of `prostor-vulkan`.

- **`isMinimized` is not a size of 0**: on X11 a window that is put away keeps its size and `acquire` goes on giving images of it; on Windows its size is 0 and `acquire` is false.
- **The first size grows here and not by `GLFW_SCALE_TO_MONITOR`**, which knows no work area and on Windows holds as long as the window does: one that leaves full screen for a monitor of another scale is told by Windows to change its size once
  more, against the place it goes back to (read in `win32_window.c` of 3.4, not tried on two monitors). The scale and the work area are those of the window that is made, for Windows chooses its monitor. On X11 the window manager
  changes the size of a window that is hidden too, a moment later, so `growByScale` waits for it, 0.2 s at most; and a hidden window stands at 0,0 there, so the work area is that of the monitor at that place. With no monitor, all
  of them asleep, there is no work area and the window stays as asked for. On Wayland GLFW gives the window more pixels by itself.

## Traps
- **A question to the X server** (`glfwGetWindowSize`, `glfwGetWindowAttrib`, `glfwGetWindowPos`) waits for its turn behind all other programs, 10 to 37 ms seen. So sizes,
  focus and hover come from events here; ask nothing in a frame.
- **A window under a compositor repeats a frame** now and then, when the compositor is late. Full screen goes around it; `span` asks for that by
  `_NET_WM_BYPASS_COMPOSITOR`, since GLFW does it for one monitor only.
- **`span` on X11** needs `_NET_WM_FULLSCREEN_MONITORS`: a window of the size of the desktop is pushed off the panels by the window manager. The message
  goes by hand, for `data_l` of LWJGL 3.4.3 writes beside its place and the window manager read zeros: a window that went to `span` at once stayed on one monitor (seen 2026-12-25). It names monitors by Xinerama; where `xdpyinfo -ext XINERAMA` says it is inactive, the panels stay.
- **A plain window of exactly the size of a monitor** is taken for full screen by metacity, which heeds no new size of it then. GLFW leaves such a one when a monitor is unplugged and another has the same size, so
  `_NET_WM_STATE` is taken from it first. `span` over one monitor is `fullScreen`.
- **A monitor that is unplugged**, and one that sleeps may count as such, leaves its window plain: at the next `poll` a window full screen on it, or spanning it, is back
  where it was, on the first monitor if nothing shows that place now, and `isFullScreen` is false. A `GlfwMonitor` kept from before is refused by name.
- **metacity makes such a window tens of thousands of units wide for a moment**, 29799x24947 for one, if the monitor that is gone was the last of its list (seen 2026-12-25, metacity 3.52, that of GNOME Flashback): it lets a
  number one too large pass and reads past that list. The size is a true one, the server has it, and any program on GLFW gets it; muffin of Cinnamon and mutter forget the numbers. Nothing is done about it here: once `leaveFullScreen` is heard the window
  is as it was. What a program that draws does with such a size is not measured. On the hidden display `tools/metacity-monitors.c` gives metacity one entry more to read.
- **Full screen keeps the mode of the desktop** and does not go down when the focus leaves it: with several windows each would send the others down.

## Tests
A desktop of scale 2, where windows open twice as large: `HIDDEN_DPI=192 PROSTOR_FULL_SCREEN=1 tools/hidden-display sbt glfw/test`. A test that counts pixels sets the size by `GlfwTestWindow.resize`.

On three monitors, where `span` is a real one: the command of `monitors/DESIGN.md` with `"glfw/testOnly *GlfwFullScreenSuite"`.

Windows of the tests are small, for a moment, and do not take the keyboard. `GlfwFullScreenSuite` takes the screen, so it is cancelled without `PROSTOR_FULL_SCREEN=1`; an
Xvfb is a screen nobody looks at:

```
Xvfb :79 -screen 0 1024x768x24 -noreset & export DISPLAY=:79
xrandr --newmode 640x480 25.2 640 656 752 800 480 490 492 525; xrandr --addmode screen 640x480
PROSTOR_FULL_SCREEN=1 XDG_SESSION_TYPE=x11 WAYLAND_DISPLAY= sbt "glfw/testOnly *GlfwFullScreenSuite *GlfwWindowSuite"
```
