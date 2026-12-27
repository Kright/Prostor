# prostor-text

Lines of text over a finished picture: a counter, a clock, a message. In a `ProstorApp` it is there already: **`app.text.line("3 of 10", y = 0.1)`** between `nextFrame` and
`draw`, in each frame that it is to be seen in. The font, how letters are made and measured: `DESIGN.md`, for who changes this module.
```scala signatures
text.line(text, x = 0.5, y = 0.5, size = 0.05, color = LineColor.white, align = TextAlign.Middle, display = ScreenText.middle, edge = ScreenText.dark)
TextFont.of(file, letters = usual): TextFont
new ScreenText(compiler, font = TextFont.inter(), tell = System.err.println(_))
text.draw(list, pass, x, y, width, height, display = 0, displays = 1, signal = VulkanSignal.Srgb8, paper = 1)
```
By hand, compiled and run by `TextReadmeSuite`:

```scala
val over = new VulkanRenderPass("text", ArraySeq(VulkanAttachment(shown.whole, VulkanLoad.Keep)))    // `shown`: Rgba8, after the tone
val text = scope(new ScreenText(glsl))
text.prepare(ArraySeq(over.targets))                                                                 // on any thread; till it ends nothing is seen

for (frame <- 0 until 3) {
  text.clear()
  text.line("3 of 10", y = 0.1)
  text.line("Все фонари горят", size = 0.1, color = LineColor(1, 0.8, 0.2))
  text.line(clock, x = 0.97, y = 0.95, align = TextAlign.Right)                                      // any CharSequence, a StringBuilder too
  device.queue.run("frame") { list =>
    list.render(cleared)(_ => ())
    text.draw(list, over, x = 0, y = 0, width = 640, height = 360)
  }
}
```

## Conventions
- **Places and sizes are shares of a display**, `x` from the left and `y` from the top, `size` of its height: the same on any screen. `y` is the middle of a capital letter, so a line
  at `0.5` looks centred.
- **A line is on one display and whole.** With several it is the one in the middle, or `display = 0`, 1, 2 from the left; it never goes over a bezel. A line longer than its display is
  **drawn smaller, so that it fits, and `tell` says so once**; a line near an edge is moved in. Lines are not broken: two lines are two calls.
- **Letters**: Latin of Europe, Cyrillic, the signs of `TextFont.usual`. What the font lacks is a box, told once with its code. Another font, or other letters:
  `new ProstorApp(…, font = () => TextFont.of(Path.of("own.ttf"), letters))`.
- Digits are all as wide as the widest, so a clock does not tremble. Other pairs are kerned by the font.
- **A rim**, soft and dark, keeps letters readable over snow and sky: `edge` is its colour, `LineColor.black.withOpacity(0)` is none. The opacity of `color` fades both.
- Colours are those of a page, encoded, and blended as such, **after the tone**: neither the exposure nor the glare touches them. On a screen of HDR white is the paper of `Screen`.
- Nothing is allocated in a frame. Text lies under the panels of ImGui, and is in a png as it is on the screen.

## What to know
- **A line is of one frame.** What is asked for before `nextFrame` or after `draw` is not seen.
- A first `text.line` in the midst of a game begins to make the letters beside the loop: that line is seen some tenths of a second later. Call `app.text` before the loop.
- 50 lines on three displays of 2560×1440 take 0.03 ms of the RTX 4080 and some 0.1 ms of the CPU.
- A font of one's own may be drawn without its kerning: `tools/cut-font` mends that.
- The default font, Inter Medium, is under the SIL Open Font License; its text lies in the jar, and in the file that a game ships: `THIRD-PARTY.md`.
- **Left out**: paragraphs, scripts from right to left or with joined letters, text in the world, input. A menu is ImGui's: `imgui/README.md`.
