# prostor-imgui

Panels of Dear ImGui: menus, sliders, tools. **Widgets are not wrapped**: a program calls `imgui.ImGui` of the binding, imgui-java 1.92.7.1, itself. How it is made and measured: `DESIGN.md`, for who changes this module.

**In a `ProstorApp`** it is `panels = true`, or `inspector = true`, and then `ImGui.begin("Menu")`, `ImGui.button("Start")`, `ImGui.end()` between `nextFrame` and `draw`. By hand:

```scala
val over = new VulkanRenderPass("panels", ArraySeq(VulkanAttachment(shown.whole, VulkanLoad.Keep)))    // `shown`: Rgba8, of the size of the window
val panels = scope(new ImGuiPanels("panels", glsl, over.targets, scale = window.scale))
val input = scope(new ImGuiInput(panels, window))
val speed = Array(3f)

while (!glfwWindowShouldClose(window.handle)) {
  frames.await()
  surface.acquire()
  glfw.poll()
  input.frame(dt = 1.0 / 60) {
    ImGui.begin("Машина")
    ImGui.sliderFloat("скорость", speed, 0f, 10f)
    ImGui.image(ImGuiTexture.of(camera.picture), 320f, 180f)                  // any view of one layer that can be sampled
    ImGui.end()
  }
  if (!panels.wantsKeys && window.keys.isDown(GLFW_KEY_W)) camera.go()        // after the panels of the frame, not before

  frames.frame { list =>
    camera.draw(list)
    list.blit(camera.picture, shown.whole)                                    // here is the tone of a program that has light
    list.render(over) { render => panels.draw(list, render) }
    list.show(shown.whole, surface)
  }
}
```

`ImGuiReadmeSuite` compiles and runs it.
```scala signatures
new ImGuiPanels(label, compiler, targets, scale = 1.0, addFonts = ImGuiPanels.addDefaultFont)
panels.draw(list, render, signal = VulkanSignal.Srgb8, paper = 1)               // for a screen of HDR: Screen.signal and Screen.paperLight
panels.wantsMouse; panels.wantsKeys                            // asked after the panels of the frame: whether the program is to leave them alone
panels.makeCurrent()                                           // before calls outside of `frame`, style and flags, where there are several
ImGuiTexture.of(view: VulkanImageView): Long                   // for ImGui.image; a picture in light goes through a tone first
```
- **Pixels** of the picture are the unit of places, sizes and the mouse; `scale` multiplies the font and the paddings.
- Panels are drawn **after the tone**, so what is under a half-transparent one looks as in any program. An HDR picture or an sRGB view as the target is refused by name.
- Letters of any alphabet that the font has, on demand. The default is JetBrains Mono (OFL, in the jar), with Cyrillic and Greek; `addFonts` puts others in its place.
- Panels in one window of several: one `ImGuiPanels`. Panels in two: two, each with an `ImGuiInput`. ImGui's own windows on the desktop are not supported.
- Docking is a flag of ImGui, ImGuiConfigFlags.DockingEnable of `ImGui.getIO`. No file of settings is written, unless `setIniFilename` names one.
- Close the input before its window, else it is refused by name, and before its panels: a scope does. One thread, that of `main`.

## What to know
- **An assertion of ImGui ends the process**: the binding prints it and exits. A `begin` without an `end`, by an exception too, is not one of them: it is mended and told in a tooltip.
- **A call of `ImGui` where there are no panels** ends the process too, but for a `ProstorApp` made without `panels = true`, which says so.
- **`ImGui.text("100%")` is a format**: `textUnformatted` for what is not ours.
- Shortcuts are places on the keyboard, as in `prostor-glfw`: Ctrl+Z is where Z is on a US keyboard.
- `pushFont` and all that asks for the size of a letter work inside `frame` only.
- Three large windows of 30 sliders and 40 lines take 0.16 ms of the CPU and 0.03 of the RTX 4080, 0.22 and 0.21 on the Steam Deck; the GPU pays for the pixels under panels. Nothing is allocated.
