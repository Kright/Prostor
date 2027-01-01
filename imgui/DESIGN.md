# prostor-imgui: how it is made

For who changes the module; how to use it is in `README.md`. Panels of Dear ImGui drawn by `prostor-vulkan`, with the keys and the mouse of a window of `prostor-glfw`.

## The binding
**imgui-java 1.92.7.1** (MIT; Dear ImGui 1.92.7 of the docking branch, FreeType inside; natives of 10 MB for Linux and Windows): the only one kept up to date
for the JVM, and it covers the widgets. LWJGL has none. What it lacks is `ImTextureData`, through which ImGui asks for its textures. Without it glyphs come from
ranges fixed beforehand, blurred at any other size, and the binding hands ImGui a pointer to a Java array of ranges that the collector may move. So
`ImGuiTextures` reads that structure itself, for this version of ImGui and no other: another one is refused by name.

## Conventions
- **Colours are encoded already**, as everything ImGui has. They are blended as they are into a plain `Rgba8` or `Bgra8`, **after the tone**, so what is under a
  half-transparent panel looks as in any program. An HDR picture or an sRGB view as the target is refused by name.
- **A display of HDR**: `panels.draw(list, render, signal, paper = 203)` into 10 bits or floats. White of a panel is white paper and not the peak, black is black; a `Screen` of
  `prostor-tone` has both numbers. Gamma and the other corrections of a player are not for panels: a menu must be read while they are wrong. **Trap**: panels are blended in what the
  target holds. Over `Hdr10` a panel looks nearly as over sRGB; over `ScRgb`, which is light, half-transparent ones let far more through.
- **A picture in a panel** is shown as it is; one of an sRGB format, which a sampler decodes, is encoded again. Its alpha counts. An HDR picture goes through a
  tone first. A closed picture is refused by name, so is the one the panels are drawn into.
- **Pixels.** The size given to `frame`, places and the mouse are pixels of the picture; `scale` multiplies the font and the paddings. Letters are drawn anew
  for every size, `ImGui.pushFont(ImGui.getFont, size)` too, and are sharp if a pixel of the panels is a pixel of the window. Another monitor with another
  scale: make the panels again.
- **`frame` is the panels, `draw` records them**: in a pass of yours, inside its rectangle, over what is there, as often as you like until the next `frame`.
  Vertices and indices are pulled out of the memory of the list, so nothing is kept between frames.
- **Input** is added to the callbacks of the window and takes nothing from the program: it asks `wantsMouse` and `wantsKeys` whether the panels want it. A mouse
  captured by the program does not exist for the panels.
- **A context for each `ImGuiPanels`.** Panels in one window of several: one object. Panels in two: two objects, each with an `ImGuiInput`. What is called
  outside of `frame` (style, flags) goes to the one that was used last: `panels.makeCurrent()` before it. ImGui's own windows on the desktop are not supported.

## Traps
- The binding unpacks its natives over those another process is running from (SIGBUS, seen), into the common temporary folder, where another user
  could put theirs before us. `ImGuiLibrary` unpacks them once into the caches of the user, `NativesFolder` and `UnpackedLibrary` of `prostor-natives`: `$XDG_CACHE_HOME` or `~/.cache`,
  `%LOCALAPPDATA%` on Windows.
  `-Dimgui.library.path` names another folder with them. 
- **A call of `ImGui` before the first `ImGuiPanels`, or after the last is closed, is SIGSEGV**: ImGui asks for no context, and a check in the way would be one for each call. The first call of a process
  can be stopped at no cost, since it loads the library: after `ImGuiPanels.refuse("why")` it is an `UnsatisfiedLinkError` that says why. `ProstorApp` without `panels = true` does so.
- ImGui prints numbers by the C library, where Java has set the language of the system: 0,5 would be shown, and 0.5 typed read as 0. `ImGuiPanels` sets
  `LC_NUMERIC` of the process to `C`.

## The cost
Three windows of 16 000 vertices and 7 draws (30 sliders, 40 lines of text, a picture, the times of a frame of 64 rows), `PanelsBenchmark` of
`prostor-inspector`, medians in µs:

| | calls of ImGui | `draw` | GPU |
|---|---|---|---|
| RTX 4080, 2560×1440 | 120 | 40 | 20–30 |
| Steam Deck, 1280×800 (11 000 vertices are seen) | 190 | 32 | 210 |

The GPU pays for the pixels under panels. A warm frame allocates nothing, the binding neither (`ImGuiAllocationSuite`, through JNI).
