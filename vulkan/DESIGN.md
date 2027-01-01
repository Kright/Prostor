# prostor-vulkan: how it is made

For who changes the module; how to use it is in `README.md`. A thin wrapper, not a render graph and not a wall: it knows no window system and no GLSL compiler, so its tests that need GLSL are in
`glsl/src/test`. **D** are the numbers of `docs/decisions.md`. Measured on an RTX 4080 ("4080"), a Steam Deck ("Deck") and llvmpipe.

## Classes, one role each
| Class | Role |
|---|---|
| `Instance`, `DriverKeeper`, `Messages`; `PhysicalDevice`, `Needs`, `Feature`; `Device` | loader, or what others have made; holds the driver of NVIDIA loaded; messages of validation; what a device can; what a program asks; makes the parts below in one scope |
| `Lifetimes`, `Lifespan`, `Resource`; `Allocator`; `Names` | the clock and the live set; the time of one list; VMA and budgets; debug names |
| `Queue`, `Timeline`, `Ticket`, `ListPool`, `ListWatcher`, `ListOrder`, `ListObserver` | submit; the semaphore that counts submits, a value of it; lists used again; hears what became of a list; lists that count on those before; a tool that looks at lists while they are recorded |
| `Uploads`, `UploadWrite`, `Staging`, `CopyTargets` | pending copies; one write in progress; their memory; which copies overlap |
| `DrawIndexed`; `IndirectDraws` | a command of an indirect draw; how a device draws a list of them, with the count or without |
| `RawBuffer`; `Buffer`, `IndexBuffer`, `BufferPart`: `Slice`, `IndexSlice`; `Readback`; `Image`, `ImageView`; `Table`, `TableSlots`, `StandIns`, `Samplers`; `Addresses` | resources, no state of recording; slots, what a freed one shows; one sampler for equal infos; whose memory an address is in |
| `CommandList`, `ListState`, `CommandBuffer` | brackets, which pass is open; holds the parts of the next two rows; a command buffer with its pool |
| `ImageStates`, `BufferStates`, `Barriers`; `Declared`; `Copies`, `Transients`, `Checks` | last uses in this list (`ImageUse`, `BufferUse`) and what it leaves (`Left`), gathering barriers; `reads` and `writes` of the next bracket; copies and blits; bump memory; the checks of what was declared and pushed |
| `Structure`, `StructureKind`, `StructureInstance`; `StructureMemory`, `StructureBlock`; `StructureBuilder`, `StructureGeometry`; `StructureSizes` | what rays go through, of triangles or instances; the blocks they lie in; the commands of its bracket, how Vulkan is told of triangles; how small copies will be |
| `RenderPass`, `Attachment`, `Load`, `Resolve`; `Rendering`; `BracketCommands`: `RenderCommands`, `ComputeCommands` | declarations; begin and end; commands, their pushes in common |
| `Program`, `Pipeline`, `PipelineBuilder`; `PipelineState`, `TargetFormats`; `ShaderCompiler`, `Spirv` | modules and pipelines found; one of them; how it is made; what it is asked for by; text into SPIR-V, a compiled stage |
| `Reflection`, `SpirvModule`, `StructComparison` | a stage held to the rules; its SPIR-V read; its structures compared with `GpuKind` |
| `PushConstants`, `PushType` | what is bound and pushed in a bracket, for draws and dispatches; where the handles and addresses of a pushed type lie |
| `SamplesPassed` | which draws of a list have passed the depth |
| `Record`, `RowKind`, `Stamps`; `RowUses`, `RowUse`; `Nodes`, `Node`; `Frames`; `FrameHistory`, `Frame`; `Report`, `ReportRow` | rows; queries; what rows use; times by labels; pacing; finished frames, one of them; a copy for tools |
| `WindowSurface`, `Surface`; `Swapchain`, `SwapchainState`, `WindowImage`; `Presents`; `Window` | follows the window; its `VkSurfaceKHR` and format; images of one size, one of them; the windows of a submit; the trait |

Names are without the prefix `Vulkan`. **Not there**: descriptor sets, vertex layouts, meshes, cube and 3D images, calibrated clocks, present wait, the sample mask (D17).

| Helper | For what repeats |
|---|---|
| `VulkanCall.check`, `.handle`, `.list` | a result into an exception by name; make an object on a stack; enumerate twice, again on `VK_INCOMPLETE` |
| of `gametools-util`: `scope.onClose(vkDestroy…(…))`; `scope.addOrCloseScope(new …)`; `scope.closeOnFailure { … }` | frees one Vulkan object with its scope; a constructor that throws halfway closes what it made, a list whose body throws is given up, and the first error is the one thrown. **`onClose` takes the action itself**: a lambda or an `AutoCloseable` given to it would never be called, and only `-Werror` refuses it; the second is `scope(closeable)` |
| `FeatureChain`, `FeatureBit` | the `pNext` chain; a feature is found in it by its struct and name, so asking and enabling is one walk, for a host too |
| `MappedMemory extends AutoCloseable` | VMA's pointer as a `MemorySegment`; the block is mapped once by VMA, so there is nothing to unmap |
| `VulkanQueryPool` | the pool behind stamps, questions of the depth and sizes of structures |
| `StructArray` | native structs with views taken once, growing: barriers, copies, attachments, submits, without allocation a frame |

## Instance and device
- **Choosing.** `instance.devices` lists `VulkanPhysicalDevice(name, uuid, discrete, …)`, the discrete first; `on = null` takes the first where
  `missing(needs)` is empty. Save the `uuid`: two equal cards differ by it.
- **The driver of NVIDIA on Linux stays loaded from the first instance to the exit**: `VulkanDriverKeeper` holds an instance of its own, made before the program's, on a thread of its own. The first instance is made
  in the same 0.5 s, each later one in 18 ms and not 180 (4080). Unloaded with the last instance and loaded again it did this (595.99.02, glibc 2.39, 2026-12-26):

  | What was tried | What came of it |
  |---|---|
  | nothing at all | the 18th instance without a display finds no card: glibc does not get back the static TLS of `libnvidia-tls.so` (`VK_LOADER_DEBUG=error`) |
  | that library alone kept loaded, ours until then | it gives back its pthread key at the unload and goes on using the number. If the driver's compiler gets that number the next time, it takes the driver's data for its own: SIGSEGV in `libnvidia-gpucomp.so` in the first pipeline that is not in the driver's cache, 5 of 5, with validation and without. It hangs on how many keys the process has taken in between, so our tests never met it and a car simulator did |
  | the last instance closed by another thread than has made the first, and so an instance held from after the first, or closed by the thread of a shutdown hook | SIGSEGV in a thread of the driver, `libEGL_nvidia.so+0xb56ae` |
  | the whole driver kept, or an instance never closed | the same at the exit |

  So whoever leaves an instance open dies at the exit still; a suite whose `afterAll` forgets that of `super` does: `VulkanDeviceSuite` names it. What a host has made before our first instance is not covered.
- **Several apps, instances or devices that come and go on threads of one process kill it**, inside the loader and where no lock of ours would help (2026-12-23): it is unloaded with
  the last instance while another thread is in `vkEnumerateInstanceExtensionProperties` (1.3.275, `LoaderThreads` with 3 threads, 5 of 5, with one never; not beside a card of NVIDIA any more, where an instance is held: alive with 3 and 8), and
  `vkSetDebugUtilsObjectNameEXT` walks its list of all devices while another is closed (1.4.321 of the Deck). One after another, or a process each.
- **The driver's compiler may crash under load**, seen once, in a car simulator (595.99.02, 2026-12-26): `NVVM compilation failed: 3` on stderr and a SIGSEGV at address 0 in `libnvidia-glcore.so+0xe9d419` inside
  `vkCreateGraphicsPipelines`, while five threads made pipelines and the load of the machine was 35. It was not met again in seven starts. NVVM is what that driver makes shaders with ray queries by. Nothing in a process can catch it: `needs.pipelineFolder` keeps
  what was made until then for the next start.
- **A refusal** lists all that is missing, by the names of Vulkan with the reason: ``RTX …: no `descriptorIndexing`, needed for the table of textures``.
- **When memory is short** `new VulkanImage` and the buffers throw a `VulkanException` with the label, and nothing is left of them. An image that is drawn into is never put into
  the memory of the computer instead. `needs.heapBytes` makes the heaps smaller than they are, to test what a program does then.
- **On a card with memory of its own nothing else refuses**: what finds no room there lies in the memory of the computer, and the card reads it over the bus. `device.allocator.strayedBytes` counts it, by the
  type of memory that each buffer and image was given, and asks nobody, so it is for every frame. The budget of the driver is no such sign: it is a guess that others change. What a driver moves out by itself later is not seen.

| Needed | For |
|---|---|
| `descriptorIndexing` | the table. It guarantees the bits, each still enabled by itself: `runtimeDescriptorArray`, `shaderSampledImageArray`{`Dynamic`, `NonUniform`}`Indexing`, `descriptorBinding`{`PartiallyBound`, `UpdateUnusedWhilePending`, `SampledImageUpdateAfterBind`, `StorageImageUpdateAfterBind`} |
| `shaderStorageImageArrayDynamicIndexing` | `storages[push.to]`. Guaranteed from 1.4 only, and the validation layer is silent without it |
| `bufferDeviceAddress`, `timelineSemaphore`, `synchronization2`, `dynamicRendering`, `multiview` | addresses, tickets, barriers, passes, eyes. Every 1.3 has them, but they must be switched on |
| `shaderDemoteToHelperInvocation` | `discard`: shaderc makes a demote of it. Every 1.3 has it |

| Lacking | What happens |
|---|---|
| `DrawIndirectFirstInstance` | `drawIndirect` is refused by name; direct draws remain. A scene puts it into its needs |
| `DrawIndirectCount` | `clearDraws` empties the commands too, `drawIndirect` draws the full length, split by `maxDrawIndirectCount` (65 535 at least). So are buffers of more commands than that drawn on any device, and without `MultiDrawIndirect` it is a call a command. llvmpipe counts as lacking it: there a draw without a count takes that of the counted one before it (Mesa 25.2.8) |
| `DepthClamp`, `DepthResolveMinMax`, `DualSourceBlend`, `TextureCompressionBc`, `Swapchain` | the pipeline, the pass, the image, the window surface is refused by name; ask `has` first |
| `RayQuery` | one name for the features `rayQuery` and `accelerationStructure` with their three extensions; without them the classes of a `VulkanStructure` are refused by name, and nothing else is different |
| `Barycentrics` | `fragmentShaderBarycentric` with its extension, `gl_BaryCoordEXT` in GLSL; without it a shader that asks for it is not made: ask `has` first |
| `SamplerAnisotropy`, `HdrMetadata`, `MemoryBudget`, `DebugUtils`, `Timestamps`, `PipelineStatistics` | without it; the display is told nothing; the size of the heap; no names; `gpuNsOf` is -1; null |

## Made by others: OpenXR, an engine with a device of its own
- **OpenXR** makes both from our create infos and adds what it needs: `make` is `xrCreateVulkanInstanceKHR` and `xrCreateVulkanDeviceKHR`, it returns
  the `VkResult` and throws for an `XrResult`. `on` is the one of `instance.devices` whose `vk.address` is given by `xrGetVulkanGraphicsDevice2KHR`; the
  session is bound to `queue.family` and the queue 0 of it. Both are ours to close, after the session.
- **A host with an engine of its own** has made them already, wraps them by `foreign`, and closes them itself after ours. As in `VulkanForeignSuite`:
  ```scala
  val instance = scope(VulkanInstance.foreign(theirInstance))
  val card = instance.devices.head
  chain.enableNeeds(card.features)                                // a FeatureChain: the `pNext` of their VkDeviceCreateInfo is `chain.head`
  val device = scope(VulkanDevice.foreign(instance, theirQueue, family, lock, enabled = card.features))
  val eyes = scope(VulkanImage.foreign(VulkanImageInfo("host/eyes", VulkanFormat.Rgba8, 16, 16, layers = 2, target = true),
    theirImage, rest = VulkanImageUse.ColorTarget)(using device))
  ```
- **Vulkan does not tell which features a device was made with.** The host switches on all that is needed, the table above, and the bits and extensions of the optional
  ones it names in `enabled`; `has` is true for those alone. Refused by name: what `needs` asks for and `enabled` lacks; what is named and the card or the
  `VkDevice` has not; a family that is not for graphics and compute; an instance for less than 1.3. The version and the extensions are what LWJGL has read
  in the create info, so a raw handle is to be wrapped with the info it was made by.
- **A needed feature the host has forgotten is told by the validation layer alone**, and here only if the host says by `validation` that it has the layer
  on: the four `descriptorBinding…` and `timelineSemaphore` when the device is wrapped, others when first used, `descriptorIndexing` and both
  `…ArrayDynamicIndexing` never (layer 1.4.370). The layer does not know whose fault it is: those of the host are thrown here too.
- **`queue.lock`** is public, for `make` too, and held around every use of the queue; hold it for OpenXR's begin and end of a frame, acquire and release.
  A host gives a lock of its own. Our `close` holds it until the queue is idle, the host's work in it too.
- **A foreign image** arrives and leaves in its `rest`, layout and access, owned by the family of our queue; OpenXR's is `ColorTarget`, `COLOR_ATTACHMENT_OPTIMAL` and
  not `ATTACHMENT_OPTIMAL`, or `DepthTarget`, and is released to it after the submit without a wait. Its maker frees it after our `close` and `await` of the
  last ticket. Vulkan does not tell its `usage`: what it was not made for is told by the layer.

## Lifetime
The maker closes, from any thread, inside a list too. A list takes a number from one clock when it begins, a close takes one as well: **memory goes
when no list begun before the close is alive**, on the owner's thread, in `submit`, `flush`, `await`. A list dies when the GPU has passed its ticket
or when it is closed unsubmitted. The true last use is hidden by addresses and indices; this bound is late by the lists in flight at most.
`submit` and `await` free 8 of what is due, or a sixteenth of more, for 180 images of 5.6 MB at once took 15 to 22 ms; `flush` frees all.
- A `VulkanResource` holds its Vulkan objects in a `CloseableScope`; its `close()` hands that scope to `closeLater`.
- **A submit or a present that Vulkan refuses ends the queue**, whatever the error: tickets were given for what will never run, and semaphores of windows are in no
  known state. As on a lost device, every ticket then counts as done, `await` throws the first cause at once, on threads that wait already too, nothing more is sent, and
  `close` still frees. What throws before anything is sent changes nothing: the submit may be tried again.
- **Pending uploads are a list too.** A write counts from the moment it begins, so a mesh closed after a cancelled load outlives the copy into it.
- **Addresses inside buffers**: first upload the removal of the record, then close the mesh. Lists begun later run after that upload.
- **Leaks**: a resource has a label (`models/house/walls`) and the stack of its making; `device.close()` waits, closes what is left and throws them all.
  A list neither submitted nor closed holds all that is closed after it: it is in that report, and `lifetimes.oldest` names it at any time.
- **What there is**: `device.lifetimes.live` are the resources with their `label`, `shape` and `allocatedBytes`, a copy at each call; while `lifetimes.changes` stays they are
  the same. `device.allocator.heaps` is the memory of the device, what this process has of it and may have, asked of the driver at each call.
- **Nothing on the thread of frames closes a shared `Arena`**: its close waits until every thread of the JVM has answered. 1000 closes take 13 ms alone, 1.1 s beside 24 threads that make and
  close arenas too, 2.7 s beside 48; without an arena 0.1 ms (`ClosingBenchmark`). And it feeds itself: a slow loop frees the ring of staging late, a write without room there gets a buffer of its own, and there is
  more to close. So mapped memory has no arena, and what the loop makes and drops is of `Arena.ofAuto`. `AppClosingSuite` turns a loop beside a thread that never answers.
- **What is lost by it**: a `MemorySegment` taken from `mapped` and kept after the buffer is freed no longer throws: it reads and writes what lies there now, or kills the JVM. `mapped` itself throws, so ask it anew and keep
  none. With validation on each mapped buffer has its arena and a kept segment throws, at the price above.
- **More queues later**: another `VulkanQueue`; the high bits of a ticket, zero today, will name its queue, a list belongs to one, `close` and `await` stay as they are.

## Command lists
- **First and last uses are not joined at submission**: a list records its barriers alone, from rest to rest; the next uploads bring new images to rest. The price:
  an attachment continued in another list changes its layout twice. `submit` knows the order of lists and refuses to load or copy what none has stored,
  or what a pass with `store = false` has dropped; a pass over a part of an image counts as one over all of it when it stores, not when it drops.
  Nothing is sent then, the lists may be submitted later, only `run` closes its own.
- **A body that throws drops its list.** Nothing shared was changed; uploads and held window images wait for the next submit.
- **Who hands something to a list and must take it back** if the list never runs calls `list.watch(this)`, one object for all lists. It hears `submitted` in the submit,
  or `givenUp`, after a throw as after a `close`; it may upload there, not submit. Until then it keeps what it handed over, marked by the list. A list recorded meanwhile that counts on
  the first one is given up with it. A ticket to ask later would not do, for a list has none until it is submitted.
- **Lists that count on one another**, for each changes what the next one reads, say so by `order.next(list)` of one `VulkanListOrder`. `submit` then refuses by name, before
  anything is sent, a list that would overtake one it counts on, or whose such one was given up. Without it nobody notices: a shader reads places not written yet, and
  a loop by such a count can hang the GPU. Rejected: to find it by the buffers of lists, for those recorded in parallel may be submitted in any order.
- **What such lists read and write anew**, the tables of a sky or of smoke, is in a `VulkanHeldPool`: a list that needs two of them at once gets two, and one that is given up is told to who fills them.

## Uploads and waiting
- **Uploads** run before the lists of their submit. The first copy waits for all before it; a copy into bytes written since the last barrier gets a
  barrier first, and so does every 64th, for only 64 targets are remembered. Constants of a frame that
  lists of several threads share go through `uploads.write`.
- `uploads.fillPart` is one copy with an offset; barriers and the state "written" are of the whole layer, so a part of a new image leaves the rest undefined.
- **`uploads.awaitRoom(bytes) { … }` around each large write of a loader** lets no more than `needs.loadedBytes`, 16 MB, go with one submit: 1.9 GB/s at 120 frames a second.
  It waits for the next submit, never on the owner's thread, nor when none came for 0.1 s, so an owner that waits for a loader hangs nobody. A larger write goes
  alone. The write is its body, for a submit may come between the two: when the wait stood before the write, that submit forgot the bytes let through, and the next one had 8 MB of a mesh in place of 4. 960 MB by eight loaders at once: 17 MB a submit in place of 67, 1.5 to 2.6 ms of the RTX 4080 in place of 5 to 7, and 0.7 s in place of 0.5; on the Steam Deck 1.9 ms in
  place of up to 5. A `Scene` calls it for its images and meshes (`LoadingBenchmark` of the engine, 2026-12-23).
- **Memory is taken from the driver by blocks of 64 MB**, not the 256 of VMA: while one is made, a submit on another thread waits for it, 10 to 25 ms on the Steam Deck, now 3 to 6.
- **A wait has patience**: `await` of a ticket, of a readback and of `VulkanFrames` throws after `device.physical.patienceNs`, 10 s for a card, for there it tells of a hang, 60 s for a
  processor: llvmpipe beside other programs was seen to need more than 10. `await(timeoutNs)` is for a time of one's own.
- **Else loaders block only in `await`**: for an upload it flushes first on the owner's thread and waits for the owner on another; past the timeout the error says who must flush.
  Staging is a ring of `needs.stagingBytes`, 64 MB; a write that does not fit gets a buffer of its own, an element that throws gives its staging back.
  Loaders bound memory by awaiting, and end before `device.close()`, which drops uploads nobody has submitted.
- **`ticket.isAwaited`** is that the owner has waited for it or a later one, as frames do: the same in each run, which `isDone` is not.

## No allocation once warm
- **No allocation once warm**: a frame of an upload, a list with scopes and a copy, a submit and a wait makes no object after
  5 000 to 7 000 frames, and about 1 KB a frame before (4080 and Deck, 2026-12-23). The suite that counts runs through JNI, the next point: through FFM a frame of images
  kept 40 to 80 bytes for good. LWJGL makes an object for each struct and only HotSpot takes it away. Traps: a closure that captures, the message
  of a `require` among them (hence `inlineRequire`), and `ArrayBuffer.indexOf` or `-=` make objects that may stay, so what runs every frame has none.
  So does a look at a struct inside a struct (`barrier.subresourceRange()`), and the setter that takes one: through the FFM memory of LWJGL it copies between two segments,
  80 bytes for good. Fill one of your own and `StructPart.copyInto`: `islands` with the options of programs made 79 KB a frame by the setters, 49 KB by this and by
  LWJGL on `Unsafe` (4080, JFR finds no object of LWJGL in a warm frame since, 2026-12-25).
  So does a slice of a segment: `uploads.fill` has none. So does a `VulkanSlice` handed to a method: whether HotSpot takes it away depends on what ran before, so
  `drawIndirect` and `clearDraws` have forms by numbers. A `SceneCuller` kept 72 to 144 bytes a frame after some suites and 0 after others (2026-12-24).
  So does `for (i <- FastRange(from, to))`: past a size of the method it compiles HotSpot inlines no more constructors (`NodeCountInliningCutoff`), and a range is 16 bytes a
  frame for good (4080, 7 runs of 8, 2026-12-23). `FastRange(n)` is a value class since KrightGameTools 0.13.0 and makes none; a loop of every frame with another start, step or direction, or whose end
  moves while it runs, is `FastRange.cfor`.
  So does a buffer of the stack, `stack.mallocInt(1)`, and LWJGL makes one itself in the short forms, `vkResetFences(device, fence)`: 56 bytes a frame for good in 7 runs of 15 on
  llvmpipe, by JFR, until `Swapchain` took an image by addresses, and in none of 16 since (2026-12-24).
  What is called now and then, a wait for the GPU, is not compiled for minutes: there addresses and `MemoryUtil` stand for the structs of LWJGL.
- **The suites that count allocations run through JNI**: a warm frame of three pushes and dispatches allocates nothing
  through JNI; through FFM, the way of LWJGL on Java 25, 2 runs of 8 kept 40 bytes a frame for good, the `MemorySegment` LWJGL makes for a call that HotSpot
  has not inlined (4080, seen by JFR, 2026-12-23). So they are, by their name `*AllocationSuite` and in every module, given
  `-Djdk.util.jar.enableMultiRelease=false`, and with `-Xbatch`: compiled in the background, beside a busy machine, the same frame was quiet after 38 to 47 batches
  and in some runs never, with it after as many in each of 12. `-XX:CompileThresholdScaling=0.1` compiles ten times sooner: a frame is quiet after 1 to 7 batches of 500
  in place of up to 11, and a suite takes a third of the time (RTX 4080 and llvmpipe, 2026-12-24). The build and `tools/deck` give all of them, out of `tools/allocation-suites.jvm`.
  And with G1, though programs run in ZGC: in ZGC HotSpot spares fewer objects, and a warm turn of an app kept 24 or 80 bytes for good in 4 tests of 8, one of the headlamps 24 (2026-12-25). That is 10 KB a second.
- **How many short-lived objects HotSpot spares depends on what has run before in the JVM**: after four other tests a turn of an app took 1776 to 1968 bytes from run to run, its scene alone 1800 to 1944, and one run in six was over a bound of 127 between them.
  They are the vectors, planes and matrices of `GpuView`, `CullView` and `PyramidView` of one display. `SceneTurnAllocationSuite` has a JVM of its own (`ofAllocations` of `build.sbt`): in nine runs the app took 24 bytes more than the scene, a lambda, whatever the scene took, 1688 to 1848.
  Rejected: the two loops in turn, batch by batch, for the scene alone stayed at 10 034 bytes a turn; `-XX:-DoEscapeAnalysis`, which counts all that the code makes, 17 KB, and tells nothing of what is left.

## Buffers, images, barriers
- **Images**: every image can be sampled, multisampled and depth ones too, and its rest is that layout, `READ_ONLY_OPTIMAL`. A list keeps the last use of each
  mip and layer. A new image rests from the next uploads on, so `flush` has work after one is made. Before a pass one `vkCmdPipelineBarrier2` returns to rest all
  that the pass does not take, for any of it may be sampled. A storage image is `General` where written.
- **A write waits for the reads before it too, not only for the last write.** For images the layout changes between the two, and since sampling is not declared,
  the barrier that takes an image out of rest waits for every stage that may sample. Where the layout stays, two writes still get a barrier: an attachment
  of two passes (a prepass, then colour), a storage image of two brackets. The layer is silent about it.
- **The accesses of shaders are `SHADER_READ` and `SHADER_WRITE` of the first Vulkan**, not `SHADER_SAMPLED_READ`, `SHADER_STORAGE_READ` and `SHADER_STORAGE_WRITE`, which are bits above the 32nd. The driver of Intel
  for Windows (101.2127, UHD 630, 2026-12-26) takes those without a word and does nothing: what a pass had drawn was sampled as what lay there before, a glare was NaN.
- **Copies** (`copy`, `blit`, `read`, `clear`, `clearDraws`) know what they touch, their targets need no declaration. They do not sample, so what they have used goes back
  to rest with the barriers of the next pass or of the list's end, buffers too: a chain of copies turns each image once.
  Rectangles are gathered in a `VulkanCopyRectangles`, one object for all frames, and go by one command: a call for each waits for the one before. None is written over
  another, nor over what is read: of the first the layer is silent. Several mips of a D16 are not read at once: Vulkan wants each at a multiple of 4 bytes.
  `copy(memory, buffer, first)` takes bytes of the CPU through the transient memory of the list: they arrive between its commands, while an upload goes before all lists of
  its submit and must not touch what they read. `copyBytes(memory, indices, firstByte)` counts bytes, for a buffer of indices may hold other things too; its name says so, since a `copy` whose last
  number means another thing by its type is a trap. `copyTaken(taken, buffer, first)` copies what was made for this alone: `taken` is what `takeTransient` or `write` has returned, and one that is not the last is refused.
- **Buffers**: one that only the CPU fills is never declared. A buffer's first write in a list waits for all before it; a later use waits for its last
  write, and a later write also for the reads declared since then, or records changed between two panes of an editor would be read half new. It is
  one `VkMemoryBarrier2` a pass. Dispatches that depend on each other are two brackets. Only compute writes buffers and storage images: `writes` before a pass is
  refused, and so is a push of an output into one. `writes` allows to read too.
- **Declarations have no guard but ours**: the layer is silent about buffers behind addresses and textures in arrays (1.4.370, 2026-12-23). Refused by name:
  - when a program is made: a shader that writes through a `GpuAddress`. glslang accepts it, so `Reflection` looks for stores behind `readonly` (tried);
  - in `push`, always: an output that is not in `writes`; an address of a buffer written earlier in this list and not declared; a closed buffer; an address where
    no buffer is, 0 too; another list's transient memory. An address is found in a sorted `Array[Long]`, `device.addresses`, where `add` puts a `VkBuffer` of
    your own. `indices` and `drawIndirect` check their slices the same way; with validation on, transient blocks are followed from the push. All fields are
    looked at, used by the shader or not: two programs that share a push must both be allowed all of it, else each gets a structure of its own.
  - at the end of the list: `reads` and `writes` that no bracket followed.
  - **Not caught**: an address or index a shader reads out of an uploaded buffer. So GPU-written buffers are reached by push or transient block only.
- **Transient memory**: `list.write(value): GpuAddress[T]`, `list.write(count)(i => value)`, both `inline` with `inline` values; good until the list is done, 16-byte aligned.
  A list object starts with 64 KB, doubles when it needs more and keeps the last buffer alone, so one long frame leaves its size behind.
- **Indirect draws**: `list.clearDraws(draws, counts)` before the bracket that writes them, `render.drawIndirect(draws, count)` in the pass, both slices of a
  `VulkanBuffer[DrawIndexed]` and of a `VulkanBuffer[Int]`. One clear may empty the lists of many draws, a draw takes one count. After a clear the same
  declarations are asked for on every device, though only some have their commands emptied. Without a count all of the slice is drawn, for who knows its length and
  leaves `instanceCount` at 0 in what is not to be seen; nothing is cleared then. First indices count from the slice of `indices`, and nobody holds
  what a shader writes there to its end.
- Also on a list: `scope`, `show`. **`use` goes before Vulkan calls of your own** in `list.vk`, for images and buffers, `Sampled` too: after a copy its images are not at rest yet.
  A buffer written so by a shader, `ComputeWrite`, is told by `reads` to the brackets after it, one that was copied into is at rest for them. The arguments of a `vkCmdDispatchIndirect` are `DrawRead`,
  before the bracket: `reads` before a `compute` waits for its shaders alone.

## Structures for rays
- **Structures for rays** (acceleration structures), on a device with `RayQuery`: the 4080, the Deck and llvmpipe (Mesa 25.2.8) have it.
  ```scala
  val memory = scope(new VulkanStructureMemory("rays/memory"))    // blocks of 4 MB that structures share
  val builder = scope(new VulkanStructureBuilder("rays/builder")) // for one list at a time; its scratch memory is as large as the largest bracket was
  val hill = scope(VulkanStructure.ofTriangles("rays/hill", memory, most = 1000, vertices = 600, VulkanIndexType.UInt16))
  val top = scope(VulkanStructure.ofInstances("rays/top", memory, most = 100))
  list.build("hill", builder)(_.triangles(hill, positions, firstVertex = 0, vertices = 600, indices.slice(0, 3000)))
  list.reads(instances).build("top", builder)(_.instances(top, instances, count = 100))       // VulkanStructureInstance: all zeros are nothing
  compute.push(RayPush(top.address, …))                           // a GpuUntypedAddress: accelerationStructureEXT(push.top), GL_EXT_ray_query
  ```
  - What one bracket builds is built side by side; what needs it, instances over triangles, goes into the next one. Fragment and compute shaders after it see it without a word.
    No other stage may trace.
  - A structure is filled again when its owner likes, up to `most`, after the rays of all lists before. Of the barrier for that the layer is silent, of a lost one after the building it is not (tried).
  - **Vertices that move**: `ofTriangles(…, moves = true)`, built once, then `refit(hill, positions, …)` in later brackets, in its place. Before a bracket that reads what a pass of the same list wrote, `reads(positions)`.
  - **A smaller copy**: `askSmaller(structure, sizes, place)` in a bracket after the building; when that list is done, `ofCopy(…, bytes = sizes(place))` and `copySmaller(from, to)`. 27 bytes a triangle in place of 70 on the
    4080, the same hits; llvmpipe gives no smaller ones.
  - **Trap: no zeros between instances, only after them.** llvmpipe (Mesa 25.2.8) packs those that are something and looks for them by their first numbers: the ones behind a hole are missing, and in memory that was used before the process dies.
  - A structure is a resource, freed by the clock of lifetimes. One of instances does not hold those it names: their owner keeps them open while rays go through it, and nobody checks that.
  - A buffer for each structure took the CPU longer than the building took the GPU, hence the blocks.

## The bindless table
One set, bound for graphics and compute. `VulkanTable.glsl` has an array and a binding for each kind of view (two kinds in one binding: VUID-07752):
0 `textures`, 1 `arrays`, 2 `samplers` and `shadowSamplers`, 3 `storages`.
The four are aliases of `GpuHandle[Kind]`, an `int` in GLSL.
- `texture` is of any mips of one layer, of an array too; `textureArray` of an image without layers too; `storage` of one mip of one layer; none of a multisampled view. A slot is taken at the first call.
- `device.table.add(GpuHandleKind.Texture, view, owner)` is for a `VkImageView` of the caller's own: the slot is freed with its owner.
- **`SampledTexture(texture, sampler)`** is a `GpuTexture` with the index of a sampler in its bits 22 to 30, one more, so that 0 is none; the checks know it. A shader takes the two apart, as the maps of a scene do: `textures[]` is not asked for it as it is.
- **A slot** is freed by the clock of lifetimes, then shows a magenta checker (in `storages` a texel nobody reads), and is reused oldest first, so a stale index is
  seen. A full table says its size:
  `textures`, `arrays` and `storages` have `needs.textures` slots each, 16 384 by default, or what the limits leave: 524 288 on the 4080, 333 248 on llvmpipe.
  `samplers` has 256. Infos that differ only in what the device cannot, in anisotropy, are one sampler.
- **Indices** are checked in `push` as addresses are: an empty slot, a closed image, or mips and layers that the pass draws into or writes, so a chain of mips
  (Hi-Z, bloom) may read one while it writes the next. Any other is at rest, so its layout is right. There is no index for "none": a push says it by a field of its own.
- **Storage images** are `writeonly image2D` without a format: one array serves all formats, and reading goes through `textures`. The format needs the bit
  `STORAGE_WRITE_WITHOUT_FORMAT`; an image with `storage = true` whose format lacks it is refused by name.

## Programs and pipelines
- **A pipeline is asked for by value**, and found again by one: `pipeline(state, pass)` may stand in a frame, it makes no object if `state` is a `val`, and passes
  of equal formats share one. `render.bind` takes a `VulkanPipeline`, so it never makes one.
- **The first call for a state and formats compiles, on the thread that calls**, and for a heavy shader that is a frame lost, or several. So a program asks for all it will
  draw with while it loads; formats are enough, no image is needed:
  ```scala
  for (program <- programs; state <- states) executor.execute(() => program.pipeline(state, VulkanTargetFormats(ArraySeq(Rgba16Float), D32Float, samples = 4)))
  ```
  Several programs are compiled at once, the pipelines of one program one after another; whoever asks for one that is there does not wait. `pipeline.madeInNs`
  tells what each took: sum them after loading, a new one later is a pipeline somebody forgot.

  | Made, ms | 4080 | Deck |
  |---|---|---|
  | shaders of a line, never seen by the driver | 3.4 | 2.8 |
  | a fragment shader of 60 lines of arithmetic | 64 | 20 |
  | the same with another `blend` | 65 | 20 |
  | the same for other samples | 0.1 | 20 |
  | the same shaders again: the driver keeps them, on the disk too | 0.06 | 0.2 |
  | what the first draw adds to its frame | 0.1 | 1.5 |

  (`VulkanPipelinesBenchmark`, 2026-12-23.) llvmpipe compiles at the first draw instead, 0.8 s for the 60 lines, so its pipeline cache stays empty.
- **`VulkanPipelineCache` keeps the pipelines of a program in a file**, null by default: a driver has a cache of its own, but it is bounded, common to all programs and can be switched off or emptied by others.
  - The folder is given with `VulkanNeeds`, so whoever makes the device has it in one place, `ProstorApp` by its `needs`; an app saves beside its frames, when no pipeline came for 2 s and every 15 s while they come. Without an app
    `device.pipelineCache.save()` does, and the close of the device.
  - **One file for a card and a driver**, `prostor-<vendor>-<device>-<pipelineCacheUUID>.pipelines`. Vulkan has the driver check its own head, but drivers trust the bytes after it, so a head of ours has the length and a CRC-32C of them:
    what is cut or changed never reaches the driver. What is wrong is told by `trouble` and is as no file.
  - **Written beside and moved into place**, so who is killed leaves the file of before; a part a minute old is removed by the next that writes. If another program has written since, both are merged (`vkMergePipelineCaches`), into a third cache, for ours may be in use.
  - **Its size**: what no program asks for any more stays in it, nobody can tell which that is. A file for another version of the driver is removed; one past 256 MB is begun anew.
- **A program without a fragment shader** draws a depth alone, and is refused for a pass with colours. **A fragment shader writes each colour of its pass, all
  its channels, the alpha too where it is blended by, and no other**: refused by name when the pipeline is made, for in a colour nobody writes one card leaves the last picture and another black, and the
  layer says nothing of it. The second output of `VulkanBlend.PremultipliedByChannel`, `index = 1`, is held to the same: it is there with this blend, with no other, and for one colour. Colours, layers, samples and formats the device has no pass into are refused there too: llvmpipe dies of a pipeline for them. What
  a vertex shader hands to a fragment one is held together by the layer alone.
- **A fragment shader may know what it writes**: with `VulkanTargetFormats.glsl` in its text `colorFormat` is the `VkFormat` of the first colour of the pass. It is the constant of
  specialization 0, set when the pipeline is made, so a branch by it costs nothing, and nobody has to tell the shader. Others are not set: they keep their defaults.
- `format.targetSamplesOn(card)` tells beforehand with how many samples a card draws into images of a format, none for a format it does not draw into.
  `program.pipelines` are those made by now: `HdrPicture.prepare` makes the same for other formats.
- **A program may take other stages while it is drawn with**: `val next = program.remade(stages)` on any thread makes all the pipelines `program` has by now and compares the types that were
  pushed, so what does not fit is refused there; `program.become(next)` between two frames. Whoever holds the program or a `VulkanPipeline` of it holds the new one; the old handles are freed after
  the lists that have bound them. Rejected: a new program for each holder to fetch, for every pass would have to ask every frame.
- **`close` of a program** waits for a pipeline another thread makes of it. Who asks for one after that is refused.
- **Structures of shaders** (D10) are the package `me.kright.prostor.vulkan.struct`, with a README of its own beside its code: `derives GpuStruct` is the only way to one. A record with
  a hidden hole does not compile, hence the `Pad[4]` of many a push.
- **Writing is inline** where `T` is known: `push`, `list.write` and `uploads.write` take `inline value: T` or `inline element: Int => T` and are a `begin`, `GpuStruct.write`
  or `writeAll`, and a `commit`; only `begin`, `commit` and the checks are ordinary methods. A value passed as an ordinary parameter is allocated.
  A structure written in the call itself, `push(QuadPush(list.write(…)))`, is taken by its arguments and never made.
- **Text becomes SPIR-V** by the trait `ShaderCompiler` (D8), declared here, for `prostor-imgui` and `prostor-inspector` see this module and not `prostor-glsl`. Programs take SPIR-V.
- **Checked by name still**, against the `GpuKind` of the type, push constants and the structs behind their `buffer_reference`s. The first `push` of a type into a
  program compares names, kinds and offsets to the bottom, later ones a reference: 50 ns a push with its handles. A program is refused for
  a stage compiled as another one, a binding outside the table or push constants over 128 bytes, a draw or dispatch until a push of its program's type, a
  dispatch for more groups than the device takes (65 535 each way everywhere, 2³¹ along x on NVIDIA). An indexed draw is held to the slice of `indices`.
- **The words of SPIR-V are read by `SpirvModule`, not by SPIRV-Cross** (LWJGL 3.4.3). That one does not show the stores behind `readonly`, and it kills the JVM on a structure used both
  by value and behind an address if it refers to one that refers to itself, a sound shader: finding both takes the types anyway. The tests hold the reader to
  500 random structures compiled by shaderc. Of `lwjgl-spvc` only constants are used, a program needs no natives of it.
- **Traps**: a field named by a word of GLSL (`sampler`, `filter`) is refused only by shaderc. glslang gives a length to an array of the table that is indexed by constants
  alone, or not at all. SPIR-V without names, stripped or optimized, is refused at the first push.
- **LWJGL unpacks its natives into `lwjgl_<user>` of the common temporary folder** and trusts a file that is there by its CRC, so another user of the machine
  may put one there before you. `VulkanInstance`, `Glfw` and `ShadercCompiler` send them into the caches of the user before they call LWJGL: `natives/README.md`. A program that has
  named a folder itself, by `-Dorg.lwjgl.system.SharedLibraryExtractPath` or `…ExtractDirectory`, keeps it. After the first class of LWJGL with natives it is too late:
  each struct is one, but `VulkanNeeds` and `VulkanFeature` are not.
- **Vertices are pulled**, there is no other way: one indirect call draws meshes of many formats, only indices are bound. It costs nothing: a mesh of a million
  triangles and half a million vertices, 12 bytes of a position and 16 of a surface, indexed, 1280x800 with 4 samples, half of it turned away; us of the GPU:

  | Prepass / shading | 4080 | Deck | of the vertices alone, into 8x8 pixels: 4080 | Deck |
  |---|---|---|---|---|
  | vertex input of Vulkan | 69 / 70 | 678 / 904 | 45 / 45 | 265 / 264 |
  | pulled, the address in the push | 69 / 70 | 676 / 902 | 45 / 45 | 264 / 264 |
  | pulled, the address in a record of the mesh, as a scene does | 69 / 70 | 679 / 902 | 45 / 45 | 269 / 272 |

  (`VulkanVertexBenchmark`, 2026-12-23, both cards idle before it; a step of the clock of the 4080 is 1 us.)

## Render passes
- **A pass is a value made once**, for any list and thread: it holds no object of Vulkan and is not closed. Its constructor refuses by name images that do not go
  together: other sizes, layers or samples, no `target = true`, several mips, a colour for a depth, one image twice.
- **A pass is a bracket**: `list.reads(buffer)` goes before it, a picture it draws or resolves into is refused in its pushes, and is read by the next one without a word.
  Two passes into one attachment are ordered by a barrier, whose loss the layer sees only for a depth resolved by the first. `Keep` in a pass without draws and a `resolve` is how a picture drawn by several passes is resolved.
- **Clear, Discard, Keep** act inside the rectangle, `store = false` too. Without `store` a picture is gone after the pass, a resolve of it stays.
- **A rectangle is a display**: -1 to 1 of a shader is the rectangle, `gl_FragCoord` counts from the corner of the image.
- **Many small pictures of one image**, tiles of shadows, are one pass that keeps, `within` a rectangle for each: a pass for each waits for the one before, 3.3 us on the Deck and 1.2 on the
  4080 (`ShadowAtlasBenchmark`, 2026-12-23). Clear all of them before the first draw: with
  rectangles of 64² a clear between draws is another 0.7 and 0.1 us, with larger ones the Deck does not care.
- **Prepass**: `VulkanPipelineState(depthCompare = Equal, depthWrite = false)` after a pass with `depth` alone, `invariant gl_Position` in both vertex shaders: no
  holes on the 4080, the Deck and llvmpipe in 3000 random triangles with four samples (`VulkanRenderSuite`).
- **Layers are views**: an attachment is one mip of n layers, n the same for all; n > 1 is multiview (6 at least), `gl_ViewIndex` is 0 for n = 1.
- **Is it behind something**: `new VulkanSamplesPassed(label, list, count, layers)` before the bracket, `asking` in it, `await()` after the submit: a yes or a no for each number, of all layers together. For
  tools: it waits, and is made anew for each list.
- **Resolve**: `Average` is for colour. For depth every device has `Sample0`; `Min` and `Max` are `DepthResolveMinMax` (llvmpipe has neither). Depth is reversed,
  0 is far, so **`Min` is the farthest**: Hi-Z takes it, for by sample 0 what shows past an edge would be culled.
  Vulkan resolves a depth in the stage of colours, as a colour, so `DepthTarget` names that stage too.

## Frames and windows
`VulkanFrames(inFlight = 2, kept = 120)` knows no window. `await` waits for the frame of `inFlight` frames ago, after `xrWaitFrame` with OpenXR; `frame` never waits.
A body that throws ends no frame: nothing of it is sent, what was submitted before it belongs to the next one. One a device until it is closed: the queue feeds one history.
Trap: a long loading without a frame gathers the rows of all its submits in one; make the frames after it.
```scala
trait VulkanWindow { def createSurface(instance: VkInstance): Long; def width: Int; def height: Int }   // sizes from events, no query
frames.await()                                                    // first the GPU, then the display, then the input
main.acquire(vsync = true, timeoutNs = 100_000_000L)              // a VulkanWindowSurface; the pace. False: no area, a sleeping monitor, a lost surface
others.foreach(_.acquire(vsync = true, timeoutNs = 0L))           // not ready: it skips this frame, nobody waits
val input = readInput()                                           // after all waits: this order is the latency
frames.frame { list =>
  draw(list, input, picture)
  surfaces.foreach(list.show(picture.whole, _))                   // a scaled copy; nothing where no image is held
}
```
- **The surface follows its window** in `acquire`: another size or `vsync` is another swapchain, a lost surface is made again, a window without an area has no image.
  `false` is no error: `show` does nothing then, the next frame tries again. Into a closed surface it is refused.
  A suboptimal swapchain of the right size stays: some drivers never call one better.
  Mesa tells of another size mostly by refusing an image (llvmpipe: 132 windows of 150), NVIDIA by the present before: refused so, `acquire` makes another and asks once more, once only, for a size
  may change at every turn. So a resize loses no frame.
- **An image is held until a submit shows it**, also through a list that was dropped, a frame without a `show`, a change of size. `surface.image` is it, a target of passes too, after
  `show` in the same list: `show` writes all of it and what was there is dropped. The owner of the queue shows, once a window and submit.
  No shader samples it: `texture` of it is refused, `show` is what brings it a picture.
- **The picture is upright** on a display mounted on its side too: the system turns it, where it can.
- **Colours are not changed**: what the picture holds is encoded for the window already, and `show` copies it value by value. `Rgba8Srgb` is refused, the copy would decode it.
- **HDR and 10 bits are asked for**: `surface.asked = VulkanSignal.Hdr10` between two frames, back by `Srgb8`. After `acquire` look at `surface.signal` and draw for that: a window without
  such images stays with `Srgb8`, `surface.refusal` says why, and an image of 8 bits is refused by a window of HDR. The images are of `signal.format`; `VulkanSignal.glsl` encodes.
  `surface.tellLight(peak, black)` gives the display the metadata; it promises nothing about what a display makes of them.
- **Who offers it**, asked on 2026-12-23 (`vulkaninfo`, `GlfwSurfaceSuite`):

  | | |
  |---|---|
  | NVIDIA 595.99 on X11 | `Srgb8` alone; the server runs 8 bits. HDR of NVIDIA needs Wayland or Windows, by their forum: not tried here |
  | RADV on X11 | `Srgb8` alone |
  | RADV on Wayland, KWin 6.4 of the Steam Deck | all four, though KDE calls the screen no HDR one: KWin turns them into what it can show |
  | gamescope, the Game Mode of the Deck | adds `Hdr10` and `ScRgb` to a window of X11 alone, by its layer, while HDR is on (source of its layer); not run here |

- **Trap**: the signals are asked of the system when a swapchain is made. A display switched to HDR later is noticed at the next one; `asked` back and forth makes one.
- `vsync = false` takes `IMMEDIATE`, else `MAILBOX`, else stays with the display. Neither sets a pace: 0.21 and 0.23 ms a frame on the Steam Deck, against 11.04 of `FIFO`. A submit shows all its windows by one present; windows at different rates are not measured yet.
- **Whether a screen has a variable rate** is for `VK_EXT_present_timing` to tell (`refreshInterval` of all ones). Both cards have it, and it did not know, 2026-12-23: NVIDIA 595.99 on Xvfb
  gives 0 for all; RADV under KWin 6.4.3 gives the period of 90 Hz and 0, "unknown", for the rest, and only to a program that asks for times with each present. Then its queue must be
  emptied each frame: from a full one a present fails, and the image is not given back. So it is not used. `present_wait2` tells when a picture is shown, not how the screen runs.
- **Another size and `close` wait for the GPU to be idle**: without `VK_EXT_swapchain_maintenance1` nothing else tells when a present is done with its semaphore. So `close` of a surface
  frees at once, before its window goes.
- **Latency.** `acquire` waits on the CPU by a fence: the CPU is then one frame ahead of the display, against four with a semaphore (measured in a car simulator). From the poll of input to
  the return of the present without `vsync`: 0.2 ms on the 4080 for one to three windows, 0.3 to 0.9 on llvmpipe (`GlfwWindowBenchmark`, 2026-12-23, monitors asleep). With `vsync` it is not
  measured here on a monitor that is awake.
- Traps: a monitor that sleeps holds the frame shown with `vsync` for a second on NVIDIA; `timeoutNs` does not help, for it is not `acquire` that waits. NVIDIA (595.99) crashes when
  asked about a surface of `VK_EXT_headless_surface`, so tests with one are cancelled there; the same tests run on windows in `prostor-glfw`. A window destroyed before its surface
  costs the whole device on NVIDIA, and the connection on Wayland: so `window.surface` is what shows in it, one at a time, and `GlfwWindow.close` refuses while there is one. A
  window of your own asks it too.

## The record, times, errors
- A list records rows: scopes, passes, copies, with CPU (but for uploads, which many threads write) and GPU time, calls of draws and dispatches, triangles, bytes copied, and the barriers right before
  a row: one for each part of an image, one for all buffers. An indirect draw is one call, and the triangles of its row are not known. A frame is the lists since the frame before. `frames.history.completed` is the last one done,
  `history(i)` any of the `kept`, `.timings` the times by path of labels over all of them. It advances by tickets, so without timestamps too, when the owner calls `submit`, `flush` or `await`.
  ```scala
  val frame = frames.history.completed                            // null before the first; the object is used again `kept` frames later
  if (frame != null) println(VulkanReport.of(frame).text)         // the report is a copy to keep, plain data
  ```
  ```
  frame 30, ms: period 1.457, await 0.002, cpu 0.435, gpu 0.139; lists: 2
     cpu ms    gpu ms         copied  row
          -     0.127    3.0 MB in 3  uploads  (barriers 3)
      0.214     0.010                 scene
      0.012     0.002            4 B    quads/draws  (barriers 1)
      0.044     0.003                   choose  (dispatches 1, barriers 1)
      0.091     0.003                   quads  (draws 1, barriers 2)
      0.044     0.002        16.0 KB  test/pixels  (barriers 1)
  ```
- **A frame is one record, the rows of its lists copied when the queue takes them back.** Handing the records over was not worth its swaps: the copy of 128 rows in 4 lists takes 0.6 µs, on the
  PC and on the Deck, their stamps 6 and 50; the report 1 to 4, its text 200, `timings` of 120 such frames 300 to 500: not for every frame (`VulkanFramesBenchmark`, 2026-12-23).
- **The time of the GPU** is there once the list is done and the owner has called `submit`, `flush` or `await` after it; -1 before that, without `Timestamps`,
  for a scope never left. Read the record before anybody begins a list or an upload: the queue gives the object out again.
  ```scala
  val list = device.queue.record("frame") { list => list.scope("shadows") { … } }
  device.queue.submit(list).await()
  nodes.add(list.record)                                          // VulkanNodes: sums of times and copied bytes by path of labels, until `reset`
  nodes.root.children.foreach(node => println(s"${node.path}: ${node.gpuNs / node.rowCount} ns"))
  ```
  A stamp is taken when all before it is done (`ALL_COMMANDS`), so rows do not overlap and those inside one add up to it at most; what a pass still runs
  while the next one begins is counted to the pass. A sum is -1 when a time in it is.
- **What a row uses** is recorded while somebody looks: `device.queue.observer`, a tool, hears of each row right after it, between brackets, and may add commands to the list, a copy
  of what the row has drawn. Meanwhile `record.uses` tells for each row the images and buffers it draws into, continues, resolves into, writes, reads, samples, copies.
  ```scala
  device.queue.observer = (list, row) => ()                       // null again when nobody looks
  val uses = frames.history.completed.nn.record.uses
  for (i <- 0 until uses.length) println(s"${uses.rowOf(i)} ${uses.useOf(i)} ${uses.resourceOf(i).label}")
  ```
  - *Known*: attachments, resolves, copies, uploads, `reads` and `writes`, the index buffer and the lists of indirect draws; every handle and address of a push, also behind
    transient memory, which is read back for it. A copy of a part of a buffer counts as the buffer, a pass in a rectangle as one that continues.
  - *Not known*: **an index or an address a shader reads out of a buffer**, as those of the textures of materials; views and buffers of the caller's own in the table; whether a shader
    of compute reads what it writes; and whether a shader uses what it is pushed.
  - Commands of one's own in `vk` are a row when a `scope` goes around them, and it uses what `list.use` has named.
  - *It costs* 50 ns a bracket on the 4080; without an observer it is one look at a null, below the noise of 2 % of the two benchmarks below, and nothing is written.
- **A pair of stamps costs** on the 4080 about 50 ns of recording, 10 ns when the list is begun and collected, 60 ns on the GPU; on the Deck 400, 100 and 270
  (`VulkanStampsBenchmark`, 2026-12-23): a row is for a pass, not for a draw. On llvmpipe it holds the drawing up by 32 µs.
- **A compute bracket costs the CPU** 0.75 µs on the 4080 and 0.55 on the Deck with two buffers read, one written, a push of three addresses and a dispatch, checks
  included, stamps not: 0.25 of it are the declarations and the barrier. 48 bytes of transient memory add 0.2 and 0.05, a mip written out of the last one takes 0.9
  and 0.8 (`VulkanBracketBenchmark`, 2026-12-23).
- **A pass costs the CPU** 1.3 µs on the 4080 and 2.3 on the Deck with one colour, 2.6 and 5.7 with a colour and a depth of four samples and a resolve;
  **a draw** 0.03 and 0.12, with a push of an address and two handles, checks included, 0.10 and 0.27, with another pipeline too 0.33 and 0.81
  (`VulkanRenderBenchmark`, 2026-12-23).
- **A frame seen without a window**: `VulkanPng.save(shown.whole, Path.of("frame.png"))` between frames, by the owner of the queue; `Rgba8`, one mip of one layer.
- `VulkanReadback.ready` never waits, null until done. A query inside a multiview pass takes as many places as there are views: the stamps of a pass are outside it, and a
  `scope` inside any pass is refused. Trap: llvmpipe takes the second of two stamps in a row after the drawing that follows, so the time of a pass that opens a scope
  may be below 0 there. Trap: Mesa's driver for Intel (25.2.8) forgets to leave multiview at the end of a pass, so each stamp after it writes zeros into the places behind its own:
  stamps are numbered in the order of writing, where those places are of stamps to come, and a pool has room behind its last one.
- **Errors** name the pass and the object by label and say what to do; tests check the text. Messages of validation are thrown by the submit after the call.
- **Validation** is set by `VK_EXT_layer_settings`: `validate_sync`, `syncval_shader_accesses_heuristic`, `enable_message_limit = false` (else an id is cut after 10).
  `VulkanValidation.GpuAssisted`, slow, finds addresses out of bounds. Only the ids of the layer about itself are not thrown. Tests of barriers are cancelled if `instance.layerVersion` is below 1.4.370.
- **An old layer**, 1.3.275 of Ubuntu 24.04, has no such extension: `Core` asks it for the barriers by `VK_EXT_validation_features`, it cuts no id, and `lessValidation` says that it is one. It sees no hazard between shaders
  that reach a buffer by a descriptor, and says two things wrongly, in every frame of a scene: of a `vkCmdFillBuffer`, which it takes for a copy and not a clear, and of the resolve of a depth against the draws of its own
  pass. `VulkanMessages` drops both, so a true hazard of a cleared buffer is not told either, and each costs a call from the layer: 0.6 to 15 KB of garbage a frame. `GpuAssisted` is refused: it told limits below 0.
  The suites of ten modules were run under it (2026-12-26): no other false word but one on a lost device, about a fence that is freed. Red are those that want no garbage or nothing told,
  so ours are run with a new one. `VulkanLayerSuite` asks the old one in a process of its own, where the system has it.
- **The probe of barriers is a fixture of tests, not of the library**: after a pass, `vkCmdDispatch(0, 0, 0)` of a shader with the buffer in a single
  descriptor. It checks our barriers, not the user's declarations; `VulkanProbe` does it for buffers, textures and storage images. False alarm: dispatches writing
  halves of one buffer.
