# prostor-inspector: what the panels tell, how they are made and what they cost

For who changes the module, and for who wonders about a number of a panel; how to use it is in `README.md`. Drawn by `prostor-imgui`, read from the public data of the modules, which know nothing of it.

**`FrameTimes`**: how many frames a second, the mean period and the worst one, the CPU in `VulkanFrames.frame`, waiting for the GPU, the GPU; two plots of as
many frames as the history keeps, the last at the right; and the tree of rows of a mean frame with their CPU, GPU and copied bytes.

- Numbers are means of half a second and stay as long, so that they can be read. The plots go on every frame; their height is one of 1, 2, 5, 10, 20, 50… ms and
  is written on them, so they do not jump.
- A dash is a time nobody knows: that of the CPU for uploads, that of the GPU without timestamps. A row once met keeps its place, without numbers when it was in
  none of the frames; for another tree make another `FrameTimes`.
- Bytes and times of a row are those of the rows inside it too. A row met in every tenth frame has a tenth of its time.
- **It costs** 80 µs of the CPU a frame and 12 to record it with a tree of 64 rows, 10 µs of the RTX 4080 at 2560×1440; 120, 15 and 80 µs on the Steam Deck at
  1280×800. The frame that writes new numbers takes 0.6 to 1.4 ms, for code called twice a second is not compiled; one of the first, in a cold JVM, 10 to 40.
  (`PanelsBenchmark`)

**`DeviceMemory`**: the heaps of the device, with what is taken there by all programs, what this one may have by the budget of the driver, and what is ours; the
sums of images and of buffers; and the tree of their labels, `models/house/walls`, the largest first, with the room of all inside a name and how many they are.

- `kB` is 1000 bytes. Room is what the allocator has given, more than the size asked for. Resources without memory of their own, programs and images of a window, are not there.
- *Uploads, lists* is what the allocator holds beyond the names: staging, constants of lists, and what is closed and waits for the GPU.
- A part of a label leaves the names that have it, all open. `memory.open("models")` opens one from the program.
- **It costs** 25 µs of the CPU a frame, 110 with 74 rows in sight, about the same on the Steam Deck, whatever number is scrolled away.
  When something is made or closed all are counted anew, twice a second at most and 0.2 ms a frame: 50 000 resources take 60 to 170 frames, and the last tree is
  shown meanwhile. The frame that sorts 5 000 names of one that is open takes 5 ms. A device without `VK_EXT_memory_budget` has a guess of the allocator in place of the budget.

**`FrameImage`**: any image of the device by its label, one mip of one layer, as large as the panel has room for.

- **The moment** is where `record(list)` stands: between two passes it shows what the first has left. Of several calls in a frame the first counts.
- **The range** says what is black and what is white. It is of the numbers the shader reads, or of cd/m² where the program tells the scale of an image: `new FrameImage(glsl,
  scaleOf = image => …)`, `HdrPicture.scale`. Light is encoded for a display, plain formats without a curve, `Rgba8`, are shown as they are. One channel is grey; alpha is
  not shown. **Magenta** is an infinity or no number.
- **`auto`**, till a range is set or dragged, is for formats of floats and depths, from 24×24 texels of each picture: light is white from four times their mean on, for by the brightest one a sun would blacken
  the rest; a depth goes from its nearest to its farthest. Before it the tables of the sky were white, the maps of shadows of one grey.
- **A depth** is taken as reversed and infinite and shown by its distance, near plane / depth: bright at the near end of the range, dark at the far one, as much darker for each
  tenfold; dark blue where nothing was drawn. The near plane is 0.1 m until it is dragged. A depth of another kind, of a shadow map, is seen by `raw`.
- **Several samples** have no slot in the table, so they are resolved into an image of their own first: the mean of a colour, the farthest of a depth, or its first
  sample without `VulkanFeature.DepthResolveMinMax`. The panel says which. The image itself stays as it was.
- **The mouse over the picture** tells the numbers of the texel under it as they are stored, of any format, and what they are in the unit of the range; they come a few frames later.
- A pixel of the panel is one texel, not a mean: a thin line may fall between two. Mips are there for the rest.
- **An image that is closed** gives its place to the last made of the same label, so the panel goes on after a resize. What cannot be shown is black with the reason under
  it: nothing was written there, it belongs to a window.
- **It costs** 10 µs of the CPU a frame, 7 to record it and 7 µs of the RTX 4080 at 2560×1440, 32 with 4 samples; 21, 18 and 50 µs on the Steam Deck at 1280×800, 145 with 4
  samples. The first look compiles its shaders, 5 to 20 ms. **Closed it records nothing**, and a second later its images are gone; each image that was looked at keeps a slot of
  `arrays` until it is closed.

Open together the three take 110 µs of the CPU, 25 to record and 26 of the GPU on the RTX 4080, 155, 29 and 203 on the Steam Deck, and allocate nothing but twice a second.
(`PanelsBenchmark`; the Deck idle, the RTX 4080 with other work on its GPU, 30 %, and CPU, 10 of 32)

**`FrameGraphPanel`**: the passes of the frame from left to right, what each has written under it, and wires to those who read it.

- **It is what happened**, out of the record of frames the GPU is done with: brackets, copies, uploads, and scopes with commands of one's own that say `list.use`. A pass of a
  program is there by itself. Rows are known by the path of their labels, the second of one path is `#2`; one that is not in every frame stays for 3 s.
- **An image after each pass that has written it is a card of its own**, with a small picture taken right after that pass, six a frame in turns. A buffer has its size. What was
  there before the frame stands in the first column.
- **What is known**: attachments, resolves, copies, `reads`, `writes`, and each index of an image and each address of a buffer that is pushed, by the mip and the layer. **What is
  not**: an image whose index a shader reads out of a buffer, as those of materials are, so textures of a scene are missing, and the panel says how many images and bytes no pass
  is known to use; and a buffer whose address lies in another. Whether a pass reads what it `writes` nobody tells: `?` stands there. A pushed image counts as read even when the
  shader did not touch it.
- **Colour** is the part of the GPU time of the frame, the hottest from 30 % on. The strip above has all passes as wide as their time; a click on it goes to the card. Orange is a
  wire to a pass that draws over, blue leads from a picture, green from a buffer.
- **Groups**: a scope, or passes in a row whose labels begin alike, `glare/0`, `glare/1`. A click on the name folds one, two clicks on its card open it; of more than eight passes
  it is folded at first, but for an outermost scope. A folded one shows what others read of it. More than three buffers or eight pictures of one pass, and all that was there
  before, are gathered by the first name of their labels: a click has the list.
- **A click on a card** shows its parts beside the graph, or under it in a large window; an image is large there, with the texel under the mouse, and `larger` takes the whole
  panel. The ranges are of the small pictures too.
- **`freeze`** keeps the next frame, its times and pictures. A large picture of an image that is chosen later is of the frame after that.
- The mouse drags, the wheel scales. When passes come and go, what is under the mouse or chosen stays where it is.
- **`graph.graph.text`**, or `FrameGraph.of(frame).text`, is the same for one that reads: a line a pass, and the largest resources. A frame is recorded with its uses while
  `device.queue.observer` is set; `FrameGraph.recorder` does no more than that, and `SharedRecorder` counts the `ObservedFrame`s that
  wait at a time, so the first that is closed does not stop the others.
- It is drawn with lines and letters, not with imnodes of the same binding: that has no scale, leads wires over nodes, and wants nodes placed by hand. A layout by the order of
  passes needs neither to be untangled nor to be remembered. It has no dependency of its own, so it is no module of its own.
- **It costs** 50 to 80 µs of the CPU a frame, 10 to 80 more to record a frame of 20 or 60 passes, and 60 µs of the RTX 4080 at 2560×1440; 100, 120 and 450 µs on the Steam Deck
  at 1280×800 with 20 passes. It makes 7 to 25 kB of garbage a frame. (`FrameGraphBenchmark`, 2026-12-23; the first with other work on its CPU, 16 of 32.) **Closed it records
  nothing and allocates nothing**: a second after the last `draw()` it leaves the queue and closes its pictures.
- The second is counted by frames too, here and in `FrameImage`: a frame that stands longer between `draw()` and the panels, for a shader or a breakpoint, still has the pictures it draws.
- The large picture and the small ones have one painter, that of the `viewer`.
