# prostor-vulkan

A thin wrapper over Vulkan 1.3, for passes of your own: no render graph, every handle is a public `val`. It knows no window system, no compiler of GLSL. Inside: `DESIGN.md`.
1. **Between command lists everything is at rest**: images sampled, buffers readable by all.
2. **What is closed goes when every list begun before the close is done.** Close once no buffer names its address: first rewrite those that did.
3. **A shader gets data by address and textures by index**: no descriptor sets, no vertex formats.
4. **Before a pass a list says which buffers written by the GPU it reads, and what it writes.** Textures are never declared.
5. **What a device lacks has a substitute or is refused by name.**

## Example: compute, then draws
With `prostor-glsl`; `me.kright.prostor.vulkan.*`, `me.kright.prostor.vulkan.struct.*`, `me.kright.gametools.util.CloseableScope` are imported.
```scala
final case class RingsPush(to: GpuStorageImage, size: Int, width: Float) derives GpuStruct   // a structure of GLSL
final case class Card(x: Float, y: Float, size: Float) derives GpuStruct
final case class CardsPush(cards: GpuAddress[Card], picture: GpuTexture, linear: GpuSampler) derives GpuStruct
private val ringsText =
  s"""#version 460
     |${GpuStruct[RingsPush].glsl}
     |${VulkanTable.glsl}
     |layout(local_size_x = 8, local_size_y = 8) in;
     |layout(push_constant) uniform Push { RingsPush push; };
     |void main() {
     |  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
     |  float wave = sin(distance(texel + 0.5, vec2(push.size) / 2.0) / push.width);
     |  imageStore(storages[push.to], texel, vec4(0.5 + 0.5 * wave, 0.5, 1.0, 1.0));
     |}""".stripMargin
private val cardsHead =
  s"""#version 460
     |${GpuStruct[CardsPush].glsl}
     |${VulkanTable.glsl}
     |layout(push_constant) uniform Push { CardsPush push; };""".stripMargin
private val cardsVertex =
  s"""$cardsHead
     |layout(location = 0) out vec2 uv;
     |void main() {
     |  int corner = int[](0, 2, 1, 1, 2, 3)[gl_VertexIndex];   // counter-clockwise
     |  uv = vec2(corner & 1, corner >> 1);   // (0, 0) is the top left
     |  Card card = push.cards.at[gl_InstanceIndex];
     |  gl_Position = vec4(card.x + uv.x * card.size, card.y - uv.y * card.size, 0.5, 1.0);   // y is up
     |}""".stripMargin
private val cardsFragment =
  s"""$cardsHead
     |layout(location = 0) in vec2 uv;
     |layout(location = 0) out vec4 result;
     |void main() { result = texture(sampler2D(textures[push.picture], samplers[push.linear]), uv); }""".stripMargin

val scope = new CloseableScope
try {
  val instance = scope(new VulkanInstance("cards", VulkanValidation.Core))   // Off for players
  given device: VulkanDevice = scope(new VulkanDevice(instance))
  val glsl = scope(new ShadercCompiler)

  val rings = scope(new VulkanImage(VulkanImageInfo("cards/rings", VulkanFormat.Rgba8, 64, 64, storage = true)))
  val picture = scope(new VulkanImage(VulkanImageInfo("cards/picture", VulkanFormat.Rgba8, 160, 160, target = true)))
  val cards = scope(new VulkanBuffer[Card]("cards/places", 4))
  device.uploads.write(cards.all)(i => Card(x = i % 2 - 0.9f, y = i / 2 - 0.1f, size = 0.8f))
  val linear = device.samplers(VulkanSamplerInfo(VulkanFilter.Linear))

  val ringsProgram = scope(new VulkanProgram("cards/rings", ArraySeq(glsl.compile(VulkanShaderStage.Compute, ringsText, "rings.comp"))))
  val cardsProgram = scope(new VulkanProgram("cards/program", ArraySeq(
    glsl.compile(VulkanShaderStage.Vertex, cardsVertex, "cards.vert"),
    glsl.compile(VulkanShaderStage.Fragment, cardsFragment, "cards.frag"))))
  val pass = new VulkanRenderPass("cards", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f))))
  val pipeline = cardsProgram.pipeline(VulkanPipelineState(), pass)
  val pixels = scope(new VulkanReadback("cards/pixels", picture.whole.bytes))

  device.queue.run("cards") { list =>
    list.writes(rings.whole).compute("rings") { compute =>   // what it writes is said before it
      compute.bind(ringsProgram)
      compute.push(RingsPush(rings.whole.storage, size = 64, width = 2f))
      compute.dispatch(8, 8, 1)   // groups, of 8 × 8 here
    }
    list.render(pass) { render =>   // samples the rings without a word
      render.bind(pipeline)
      render.push(CardsPush(cards.address, rings.whole.texture, linear))
      render.draw(vertices = 6, instances = 4)
    }
    list.read(picture.whole, pixels)
  }
  val rgba: MemorySegment = pixels.await()   // row 0 is the top
} finally scope.close()
```
Kinds of fields of a structure: `vulkan/src/main/scala/me/kright/prostor/vulkan/struct/README.md`.

## Device
```scala signatures
new VulkanInstance(appName, validation, extensions = ArraySeq.empty, …)  // of windows: those the window system asks for
VulkanInstance.refusal(validation): String | Null  // beforehand: why it would throw, else null
new VulkanDevice(instance, needs = VulkanNeeds(), on = null, …)  // null: the first that has what is needed, a discrete one first
VulkanNeeds(features = Set.empty, without = Set.empty, extensions = ArraySeq.empty, textures = 16 * 1024, …, pipelineFolder = null)
device.has(feature): Boolean
```
- **A `VulkanFeature` is on where the device has it.** `has` tells, `needs.features` refuses devices without it, `needs.without` hides it, to test the substitute. Refused by name where they lack:
  `DrawIndirectFirstInstance` (all of `drawIndirect`), `DepthClamp`, `DepthResolveMinMax`, `TextureCompressionBc`, `Swapchain`, `RayQuery`, `Barycentrics`.
- **Errors** name the object by its label, a path like `models/house/walls`, and say what to do. What validation says is thrown by the submit after the call.
- **What does not fit into the card** lies in the memory of the computer, slowly: `device.allocator.strayedBytes`. What fits nowhere is a `VulkanException`.
- **`pipelineFolder`**: a file there, one for a card and a driver, keeps compiled shaders for the next start: `device.pipelineCache.save()`, `close()`.
- **`Core` with an old layer**, 1.3.275 of Ubuntu 24.04, finds less: `instance.lessValidation` says so, else null. `GpuAssisted` is refused.
- **Trap: instances or devices that come and go on several threads** kill the loader of Vulkan.

## Threads, lists, uploads

| Thread | May |
|---|---|
| any | make and close resources, programs, pipelines, passes; `uploads`; `queue.record`; tickets |
| the one that began a list | all on that list until it is submitted |
| `queue.owner`: who made the device | `run`, `submit`, `flush`, frames, windows |

```scala signatures
queue.run(label)(body): VulkanTicket                   // record and submit; `list.scope(label) { … }` groups passes in the times
queue.record(label)(body): VulkanCommandList           // to be submitted once, or closed
queue.submit(lists: VulkanCommandList*): VulkanTicket  // the uploads so far, then the lists in this order
queue.flush(): VulkanTicket                            // the uploads alone
ticket.isDone; ticket.await()                          // throws after 10 s, 60 on llvmpipe
uploads.write(to: VulkanSlice[T])(element: Int => T)   // `buffer.all`, `buffer.slice(first, count)`; indices too, also as an ArraySeq
uploads.writeImage(to, mip = 0, layer = 0)(fillBytes)  // rows from the top without gaps, `image.levelBytes(mip)`
uploads.awaitRoom(bytes)(write)                        // around large writes of a loader: 16 MB a submit
list.write(value): GpuAddress[T]; list.write(count)(element)  // memory of this list alone: constants of a pass, instances of a frame
list.read(from, to: VulkanReadback)                    // `readback.await()`; `ready` never waits, null until done
lifetimes.closeLater(resource)                         // the rule of closing for what is yours
```
- **Trap: do not keep a submitted list**, it is used again. Keep the ticket.
- **A body that throws drops its list.** Who must know calls `list.watch(this)`; lists that count on one another: a `VulkanListOrder`.
- **`device.close()` throws the resources left open**, with the stacks of their making. `lifetimes.oldest` names a list neither submitted nor closed: it holds all closed after it.
- **Nothing is allocated in a warm frame.** So a method that takes the value of a `push` or a `write` is `inline`, passes and states are `val`s, a loop is `FastRange(n)` or `cfor`.
- Ask for `buffer.mapped` each time: one kept after the close reads what lies there now.

## Buffers, images, textures
```scala signatures
new VulkanBuffer(label, count, memory = Gpu)    // CpuWrite, CpuRead: `mapped`; `address` for a shader that reads, `output` for one that writes
new VulkanIndexBuffer(label, indexType, count)  // UInt16, UInt32
VulkanImageInfo(label, format, width, height, mipLevels = 1, layers = 0, samples = 1, target = false, storage = false, grey = false, viewFormats = ArraySeq.empty)
image.view(mips = 0 until info.mipLevels, layers = 0 until arrayLayers, format = info.format)  // made once; `image.whole`; they go with the image
view.texture: GpuTexture                        // in `textures`: of one layer
view.textureArray: GpuTextureArray              // in `arrays`
view.storage: GpuStorageImage                   // in `storages`: of one mip and layer, written only; read it by `texture`
VulkanSamplerInfo(filter = Trilinear, wrapU = Repeat, wrapV = Repeat, anisotropy = 1, compare = null)
list.copy(from, to); list.blit(from, to, linear = true); list.clear(buffer, first, count)
list.reads(buffer); list.writes(buffer); list.writes(view)  // for the next bracket, each returns the list
```
- **A dispatch does not wait for the one before it in its bracket.** One that needs what another has written goes into the next `compute`.
- **Declare** `writes` before a bracket of compute that writes, `reads` before any that reads what a bracket of this list wrote. Never declare: what uploads, copies and earlier lists wrote, textures.
- **What you forget is refused at `push`** by the name of the field: an output that was not declared, a closed buffer or image, an address of nothing, a picture that the pass draws into.
  **Not seen**: an address or index that a shader reads out of a buffer. Put those of what the GPU writes into the push.
- Different indices inside one draw or dispatch need `nonuniformEXT(…)`. No index means none: tell it by a field.
- **Vulkan calls of your own**: `list.vk`, after `list.use(view, use)` or `list.use(buffer, use)` for all they touch.

## Programs and passes
```scala signatures
program.pipeline(state, targets): VulkanPipeline            // or a pass; the same object for equal arguments
VulkanPipelineState(cull = Back, depthCompare = GreaterOrEqual, depthWrite = true, depthBias = none, depthClamp = false, blend = Opaque)
VulkanTargetFormats(colors, depth = null, samples = 1, layers = 1)
new VulkanRenderPass(label, colors, depth = null)           // a value made once, for any list; it is not closed
VulkanAttachment(view, load, store = true, resolve = null)  // VulkanLoad.Clear, ClearDepth, Keep, Discard; VulkanResolve.Average(to)
list.render(pass, x, y, width, height)(body)                // a rectangle from the top left: -1 to 1 is its width
render.within(x, y, width, height)                          // many small pictures in one pass
render.draw(vertices, instances = 1, firstVertex = 0, firstInstance = 0)
render.drawIndexed(count, instances = 1, first = 0, vertexOffset = 0, firstInstance = 0)
```
- **Trap: the first `pipeline` for a state and formats compiles**, 3 to 65 ms, 2 s with rays. Ask for all while loading, on any thread.
- **Depth is reversed**: 1 near, 0 far, cleared to 0. **y is up, fronts are counter-clockwise**, `Back` is not drawn: if nothing is seen, try `VulkanCull.None`.
- A push has 128 bytes at most, larger constants: `list.write`. A fragment shader writes every colour of its pass, a program without one draws depth alone.
- **After a prepass** `depthCompare = Equal, depthWrite = false`, `invariant gl_Position` in both vertex shaders.
- **Eyes**: attachments of n layers, `gl_ViewIndex` in the shader. `Min` of `VulkanResolve` is the farthest depth.
- `program.become(program.remade(stages))`: other shaders in a program in use.

**The GPU chooses what is drawn**: a shader writes `DrawIndexed(6, 1, 0, 0, i)` into `push.draws.at[atomicAdd(push.count.at[0], 1)]`, the last is `gl_InstanceIndex`.
```scala
list.clearDraws(draws.all, count.all)   // always: where counts are lacking, all of `draws` is drawn
list.writes(draws).writes(count).compute("cull") { compute =>
  compute.bind(cullProgram)
  compute.push(CullPush(quads.address, draws.output, count.output, total = 100))
  compute.dispatch(2, 1, 1)
}
list.reads(draws).reads(count).render(drawn) { render =>
  render.bind(quadPipeline)
  render.push(QuadPush(quads.address))
  render.indices(corners.all)
  render.drawIndirect(draws.all, count.all)
}
```

## Frames and windows
```scala signatures
new VulkanFrames(inFlight = 2, kept = 120)    // one a device, after the long loading
new VulkanWindowSurface(label, window)        // a `VulkanWindow`: `prostor-glfw` has one
```
In order: `frames.await()`, `surface.acquire(vsync = true)`, the input, then `frames.frame { list => … list.show(picture.whole, surface) }`. `acquire` is false for a window without an area: `show` does
nothing then. It copies numbers as they are, encoded for a screen. HDR: `surface.asked = VulkanSignal.Hdr10`, then draw for `surface.signal`.

## What is slow
`VulkanReport.of(frame).text` is a table of the CPU and GPU time, draws, copies and barriers of each pass; `frame` is `frames.history.completed`, null before the first.
A pass costs the CPU 1.3 µs on the RTX 4080 and 2.3 on the Steam Deck, a bracket of compute 0.75 and 0.55, a draw with a push 0.10 and 0.27. `VulkanPng.save(picture.whole, path)`: a png.

In `DESIGN.md`: rays (`VulkanStructure`), an instance made by OpenXR or another engine (`VulkanDevice.foreign`), questions of the depth (`VulkanSamplesPassed`).
