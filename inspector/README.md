# prostor-inspector

What the engine knows of itself, in panels of ImGui: the times of a frame, the memory by its owners, any image of the frame, the graph of its passes. **In a `ProstorApp` it is `inspector = true`**: F1 shows the
panels, F2 the graph, F12 saves the picture and prints the times and the graph as text, F11 is full screen. What each number means exactly, and how the panels are made: `DESIGN.md`.

## In a program of your own
Each panel is a class with one `draw()`, called between `ImGui.begin` and `ImGui.end` of the program, which decides where it lies and when it is there:

```scala
val times = new FrameTimes(frames.history)
val memory = new DeviceMemory
val image = scope(new FrameImage(glsl))
image.choose("world/color")                                        // or with the mouse
val graph = scope(new FrameGraphPanel(glsl, frames.history))

panels.frame(width, height, dt) {
  if (ImGui.begin("Times")) times.draw()
  ImGui.end()
  if (ImGui.begin("Memory")) memory.draw()
  ImGui.end()
  if (ImGui.begin("Image")) image.draw()
  ImGui.end()
  if (ImGui.begin("Graph")) graph.draw()                           // needs no `record`: while it is drawn it observes the queue
  ImGui.end()
}
frames.frame { list =>
  list.render(world)(_ => ())
  image.record(list)                                               // the image as it is here, before the panels are drawn
  list.render(cleared)(_ => ())                                    // the way of the program from it to the screen
  list.render(over)(render => panels.draw(list, render))
}
```

`InspectorReadmeSuite` compiles and runs it.
```scala signatures
new FrameTimes(history)
new DeviceMemory; memory.open(path, isOpen = true)             // "models/house"
new FrameImage(compiler, scaleOf = _ => 0.0)                   // scaleOf: HdrPicture.scale for images of light, so that they are told in cd/m²
image.choose(label, mip = 0, layer = 0, isRaw = false)
new FrameGraphPanel(compiler, history, scaleOf = _ => 0.0)
graph.freeze(); graph.fold(group); graph.unfold(group)
FrameGraph.of(frame).text                                      // the graph for one that reads, an agent too
new ObservedFrame(history)                                     // the next frame, recorded with what its passes use: `ready` is null until it is done, and good until the frames after it
new ImageReader(compiler).read(image, mip, layer, x, y, width, height, step = 1): ImageReading   // numbers of any image, nobody waits: `ready`, or `await()`
numbers.spread(channel): NumberSpread                          // least, most, mean without what is broken
numbers.firstBroken: (x: Int, y: Int) | Null                   // the first infinity or nan
```

## How to read them
- **`FrameTimes`**: means of half a second. A dash is a time nobody knows. Bytes and times of a row are those of the rows inside it too; one met in every tenth frame has a tenth of its time.
- **`DeviceMemory`**: labels are paths, `models/house/walls`, so what a program names well it finds here. Room is what the allocator has given, more than the size asked for. *Uploads, lists* is what waits for the GPU.
- **`FrameImage`** shows an image as it is where `record(list)` stands. The range says what is black and what is white; *auto* finds it in the image. **Magenta is an infinity or no number.** Depth is bright near by and dark blue where nothing was
  drawn. The mouse tells the numbers of a texel. A pixel of the panel is one texel, so a thin line may fall between two: mips are there for the rest.
- **`FrameGraphPanel`** is what happened, passes from left to right with their pictures; the colour is their part of the time. It opens with the whole frame in sight, and a card too small to be read is told beside the mouse. Drag, scroll, click on a card: beside a pass are the pictures it has painted, a click on one shows it large, with its mips and layers. What a shader reads by an index out of a buffer, as textures of
  materials are, it cannot know.

## What it costs
| µs a frame, open | CPU | GPU |
|---|---|---|
| times, memory and image, RTX 4080, 2560×1440 | 135 | 26 |
| the same, Steam Deck, 1280×800 | 184 | 203 |
| the graph, RTX 4080; Steam Deck | 60 to 160; 220 | 60; 450 |

Closed they record nothing. Open, the graph makes 7 to 25 kB of garbage a frame.

## Not here
Counts of a scene and why a thing of it is not seen are in `prostor-engine`, `ScenePanel` and `app.explain`: this module knows no scene. What to open for which fault: `docs/faults.md`.
The same for an agent, by MCP: `remote/README.md`.
