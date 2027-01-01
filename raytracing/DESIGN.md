# prostor-raytracing: how it is made

For who changes the module; how to use it is in `README.md`. Reflections by ray queries inside the fragment
shader that draws the surface; no pass of its own, no denoiser, no history.
Stands on `prostor-scene`, which gets an opening for it as for a `SceneLighting`. What nobody has tried is marked **(not tried)**. All times are of an RTX 4080, 7680×1440 as three displays, MSAA 4.

## 1. In an app
`hasRays` of `ProstorApp` is a flag and not an argument for any `SceneReflections`: between `select` and the first draw an app has no place for what another one would need.
`turns = 1` leaves +0.9 ms of +1.1 by day from the seat, and +1.06 of +1.46 at night. 0 rays a pixel is off without a hitch: both kinds of pipelines are made by `prepare`, and what is built stays.

## 2. What a ray sees
- **The light at a hit is that of a fragment**, by the same functions: `standardSurface` of the row of the material, `sunShare` with its shadow, `lampLight`, the light of the sky, `throughAir` on each link of the way. No second light to
  keep in step: a new lamp or fog is in the reflections by itself. **A flat mirror by rays and by a camera are the same
  picture**, by day and at night: the median pixel differs by 1 to 2 of 255 at 16 rays, the most are edges and panes. It is the test of the module; it has found normals turned the wrong way and light counted twice.
- **Without derivatives**, which a hit has not: a cone goes with the ray, `width + spread · metres`, and gives the mip of maps. `spread` is what the reflection turns by within the pixel, so a curved mirror asks for coarser maps by itself.
  `lampLight` takes what the pixel covers as an argument for it.
- **Types of one's own are seen by their standard row** (decision 18): its `Material` stands beside `surface`, so a program gives it colour, maps and roughness that are near. All `surface` functions in one switch would compile every type
  into every traced pipeline, and their vertices move where the structures do not follow.
- **What stands for something else is a `RayStandIn`**: a coarse mesh of vertices written by the program, met in place of what a shader moves. It lies under that, in its shadow, so a vertex says how many metres up the light is asked for, and how much of the sky gets there, in its uv; `RayThing` has a bit for it. Its colour
  is in the 8 bits of a vertex by its brightest part and the root of that, or earth would have ten steps. No type of a program gets GLSL at a hit by this.
- **A light is seen once.** On paint and panes the sun and the lamps are the highlights of the surface itself, as without rays, steady and with MSAA: a ray that meets the sun's disc or a lens of a lamp adds nothing for it. In a
  `MirrorMaterial` it is the other way: no highlights, the ray sees the disc and the lenses, a lens as large as the cone at least. With both, a headlight behind laid a haze over half of a mirror.
- **Far lamps**, points added over the picture, are in no reflection by a ray: a lens far away is dimmer there than on the display. Their light by direction can be asked for on a miss **(not tried)**. Air and smoke between the
  surface and the hit are asked for once, by `airShare` **(smoke not tried)**.
- **A pane from outside, not from inside, by its data**: the light behind a pane is a cabin, `1 − transmission` of the lobe is left, so its back asks for no ray. The backs are drawn by the plain pipeline and the fronts by the traced
  one, two calls for each thing: with one pipeline for both, the windscreen before the driver cost 0.5 ms by day and 1.5 at night, for rays nobody sent.
- **Cut-outs** are asked in the loop of candidates, the query keeps the nearest that is no hole. Turns instead, a hole being a hit that the ray goes through, cost
  the same at 3 and fill the holes deeper than that with the colour under the hole, dark spots all over a crown; at 8 they have a few spots left and add 3.4 ms where candidates add 2.4.
- **Edges of numbers**: a ray starts `10⁻⁴ + 10⁻⁵·|p|` metres above the triangle, and `5·10⁻⁷` of the side of a thing's triangle at least: without it a sea of two triangles of 120 km, seen in a mirror 37 m over it, was grain, 7268 pixels of 32 400 unlike their neighbour (RTX 4080), 2 with it; its direction is lifted to a sine of 0.01 over it, for normals bend below the surface at edges; where the reflection turns by 0.4 to 0.8 rad within
  a pixel it fades into the sky. The front of a triangle is by its corners, counter-clockwise, not by the flag of the query.

**One ray a pixel is enough, and is stable**: nothing random is in it, the picture depends on the pose alone. It is made once for a fragment, so edges *inside* a reflection are stairs, while the edges of the body have MSAA as before.
A red car at 12 m/s, 0.5 s, against 16 rays, over the pixels that rays change, of 255:

| rays | error, mean square | pixels off by over 25 | the error changes from frame to frame by | the addition to the frame |
|---|---|---|---|---|
| none, the sky | 24.3 | 34 % | 5.1 | 0 |
| 1 | 4.1 | 0.9 % | 4.0 | 1 |
| 2 | 2.7 | 0.25 % | 2.7 | ×1.8 |
| 4 | 1.9 | 0.06 % | 1.9 | ×3.2 |

The stairs are seen in a picture enlarged three times, in crowns of trees above all; nobody has judged them in motion yet.

## 3. Structures
Two levels: a bottom one for the triangles of a mesh, a top one of all things around.

- **A bottom one for a version in use, from the buffers of the scene**, `RayBottoms`, of which `RayQueue` has what waits and `RayTable` the addresses that shaders read: vertices and indices are not copied. The GPU stamps the versions that are drawn or wanted, the CPU hears of those that are missing when the loop
  has waited for that frame, `VulkanFrames.await`, and not when the GPU is done with it: so each run builds the same in the same frame, on a card of any speed. A loop that waits for no frame gets no structures. Those of few triangles come first, so everything is there soon.
- **In every frame a ray meets each thing in the very version that is drawn.** `RayStructures` is the `ReadyVersions` of the scene (`scene/DESIGN.md`, "Versions that are ready"): `select` chooses among what is built, in one place for displays, shadows, mirrors and rays, and `gather`
  takes `chosen` as it is. Building therefore stands in `select`, before the versions, and `follow` builds the top one alone. It holds at a load, on the way, after a structure was forgotten and with any budget.
- **While nothing is there yet**, at the start or after 8 frames and more without rays, versions are chosen freely and all that is marked mirrors the sky, by the pipelines with rays, until the first structures are all built, or for 600 frames: half a world in a reflection
  would flicker. `pending` is 1 at least until then: the street of `rays-day` 4 frames, 2500 things of the islands 12.
- **A model that comes later** waits unseen, its placeholder in its place, until its structures are built (`ModelLoader`): a car of 200 meshes 12 frames, and its first picture is right. What `Scene.add` brings is seen at once and missing in reflections for some frames, never torn. So are the
  parts of a streamed world, which come far away, and a version fixed by `fixVersion`, which the scene draws in the nearest one that is built.
- **A thing none of whose versions is built** is drawn and in no reflection.
- **The meshes of one thing change by and by after a jump**, a cut of the camera or another `pixels`: 25 a frame, and what lies close under a panel may come through it while one of both is still the finer. A body of 200 meshes over a lining 8 mm deeper, seen from 6.75 m after 2.3: 3256 pixels off by a tenth
  in the first frame and 0 in the eleventh, where the stand-in had 79 003 and 9 frames. On the way it is not seen, for versions are asked for a tenth of the distance ahead. To change a whole model at once would need the readiness of all of its meshes in one place **(not tried)**.
- **By a budget**: `trianglesAFrame` in the command list of the frame, then compaction when the size is known. A triangle takes the GPU 3.7 ns; a structure takes it 6 µs and the CPU 40 with its copy, for code that runs seldom stays cold in HotSpot (10 to 15 once it is hot).
  So a budget counts each as 5000 triangles more: 130 000 are 26 structures at most, 0.7 to 1.1 ms of the CPU and 0.5 of the GPU, and the 390 structures of the street, by that count, need 15 frames. At 1700, right for the GPU alone, the CPU had 3 to 4 ms in such a frame.
  All at once they take 3.6 to 4.1 ms of one frame of the GPU, in the street.
- **A frame that builds nothing** takes 13 to 27 µs of the CPU, for 2000 things as for 78 000, and allocates nothing; of the GPU 0.12 ms for 2000 things, 0.14 for 7800, 0.28 for 78 000 (`SceneRaysBenchmark`, 4080, 2026-12-23, on a busy machine).
- **Bytes**: 72 a triangle as built, **32 compacted**, and the time of a ray stays the same (4.44 ms of a frame, 4.42 without compaction). The street: 12.6 MB, the wood of 9 000 things: 20 MB; the top one 1 to 5 MB, scratch 4.
  On the Deck a triangle takes 104. They lie in blocks of 4 MB, not a buffer each.
- **A version that is not there** (`scene/DESIGN.md`, section 3) has the structure of the one drawn in its place. When finer ones come, that one is no more theirs, or a ray would hit it for ever: they are asked for anew. What is given
  up goes at once; versions that stay keep theirs.
- **Forgotten** after 600 selections without a stamp, which are all read each 128th call, and when the mesh leaves the pool: another one may get its numbers of versions.
- **A list that is given up** has built nothing: what it built is asked for again, and what it copied is copied by the next one.
- **The top one is built anew each frame**, on the GPU, from instances that a compute pass writes out of `chosen`, the versions that are chosen once for all displays (decision 14): all around the viewpoint within `metres`, those behind it too. 2000 instances take 0.15 ms and 7200 take 0.175:
  neither the radius nor leaving out what is small is worth a setting for speed; the radius is there for memory.
  Its size has to be known on the CPU, for NVIDIA has no `accelerationStructureIndirectBuild`: the most things of late times 1.25 plus 64, the rest inactive. Those that are something stand first, without holes (`vulkan/DESIGN.md`, "Structures for rays"). If more appear at once, the last are missing for three frames.
  What a switch makes two of is counted twice. A structure for every call of `follow`, so two viewpoints have two; all of them share the bottom ones and the budget.
- **In the middle of a switch both versions are in it**, told apart by the mask of the instance: a ray from a fragment of the finer one (`shownSide`) meets the finer, one from the coarser the coarser, and every other ray, bit 1, the one that holds the greater part of the samples
  (decision 19). With one version for all, the side whose own surface lay under the other mirrored itself: a panelled body in a band of 0.3 had 30 784 pixels off by a tenth, where the switch itself, without rays, has 136; now 412.
- **Live meshes and those with bones** are refitted in their place in each frame whose list writes their vertices (`PooledMesh.vertexChanges`), all of them, whatever the budget: a structure of the pose of before is wrong. The plan was to build them
  anew; a refit is four times cheaper, and rays go through it as fast after a tube of 100 bones was curled from straight by 3 rad (4080, 2026-12-24): of 142 000 triangles 0.11 ms against 0.46, a million rays 0.050 ms against 0.049; of 5000
  0.08 against 0.21. Several in one bracket go side by side. They are never copied into smaller ones, so take 63 bytes a triangle for 32.

## 4. What it costs
RTX 4080, 2026-12-23, medians, of the prototype this module was made after. The street of `drive` or the wood of `bench`, with 13 cars of 200 000 triangles, their paint and glass traced; shadows of the sun by day, at night 40 lanterns and four lamps a car, without shadows. 1 ray, 3 turns.

| | pixels with rays | the frame without | with rays | | 2 rays | 4 rays |
|---|---|---|---|---|---|---|
| street, day, from the seat | 0.43 M, 3.9 % | 3.1 | 4.1 | **+1.0** | +1.7 | +3.2 |
| street, night, from the seat | 0.43 M | 5.6 | 6.9 | **+1.4** | +2.3 | +4.5 |
| wood, day, from the seat | 0.43 M | 4.7 | 6.2 | **+1.5** | +2.2 | +4.3 |
| street, day, a car close before the eye | 1.27–1.33 M, 12 % | 2.5 | 4.5 | **+2.0** | +3.5 | +6.4 |
| street, night, the same | 1.27–1.33 M | 4.4–5.2 | 7.2–8.0 | **+2.8** | +5.2 | +10 |
| wood, day, the same | 1.23 M | 3.0–4.0 | 5.6–6.4 | **+2.5–2.7** | +4.4 | +8.6 |

The street in the engine, not the prototype, 2026-12-23, the middle of seven runs from the seat and four before the car, others on the card: from the seat **+1.1** by day and **+1.5** at night, close before the eye +2.1 and +2.8.
Of the 1.46 at night from the seat: the top structure 0.15; the shaders with rays that meet nothing 0.41; the hits 0.9. Left out one at a time, the lamps at all hits take 0.5, the second and third turn 0.4 (half of it lamps again), panes that the ray meets 0.11, lenses 0.04.

The air asked for once a hit and not twice, 2026-12-24, eight runs of each by turns: 0.05 ms less from the seat, +1.02 by day and +1.35 at night where nothing disturbed the run; the medians, others on the card, do not show it at night.

So 0.15 ms for the top structure, then 1.4 ns a pixel by day and 2.0 at night. **The bound of 1 to 1.5 ms holds from the seat; from outside, with a car over a third of the middle display, it does not**: that is by pixels, and only fewer of them help.
Of the 1.4 ns the search takes 0.4, material and maps nothing that shows, the light at the first hit 0.7, the second and third turn 0.3. No single part of the light stands out by day: leaving out the sun, lamps, lenses or air, one at a time, saves less than 0.2 ms of 2.

**A ray goes on by its own share, not by that of the pixel** (2026-12-26, `road-noon` and `road-moon`, 7680×1440): glass that mirrors 4 % follows a ray to a third thing as a mirror does. `leastShare` of what the pixel shows, in place of what the ray brings, spares 0.10 of 4.45 ms at noon and 0.19 of 7.59 by night,
nearly all in the glass that a mirror shows. Not taken: 14 thousand of 11 million pixels differ, by up to 3 of 255, 4 in a mirror within a mirror. By a quarter of that share the picture is as it was and nothing is spared.

Switched off: the plain pipelines are bound, the same shaders as now. The Deck, 1280×800, one display: 8.7 → 20.2 ms from the seat with 31 000 pixels, 7.5 → 41 with a car before the eye, 4 M rays a second. Not for it: a program does not switch them on there.

## 5. A mirror by a camera or by rays
One flat mirror that shows the road behind, by its pixels on the displays; what it adds, ms. The top structure, 0.14 to 0.17 more, is paid by the bodies of cars already.
Measured before a mirror by rays lost its highlights of lamps, which take time at night.

| pixels | 0.035 M | 0.14 M | 0.56 M | 2.1 M | 3.5 M |
|---|---|---|---|---|---|
| street, day: camera at a `scale` of 1.25 | 0.07 | 0.13 | 0.33 | 0.60 | 0.75 |
| street, day: rays | 0.06 | 0.13 | 0.50 | 1.5 | 2.3 |
| street, night: camera | 0.09 | 0.19 | 0.55 | 1.2 | 1.4 |
| street, night: rays | 0.08 | 0.19 | 0.61 | 2.1 | 3.2 |
| wood, day: camera | 0.10 | 0.16 | 0.39 | 0.70 | 0.89 |
| wood, day: rays | 0.06 | 0.17 | 0.75 | 1.8 | 3.1 |

- **They cross at about 0.14 M pixels, 370×370, in all three scenes**, for lamps make both dearer; at night they are near each other up to 0.6 M. Above it the camera wins, two- to threefold at 3 M. Without other rays in the frame the camera always wins or draws even: the top structure costs as much as a small mirror.
- **What differs in the picture**: a ray has no MSAA inside, so crowns and far cars are grainy, where the camera filters; the camera has the panes of cars, the ray only by what section 6 says; the ray is exact in a bent mirror, and shows mirrors in mirrors, and hollow ones **(not tried)**.
- **A change between them is seen** as grain that comes and goes, not as a shift: flat, both put a thing at the same pixel. In a bent glass the camera errs by 2 to 27 pixels (`scene/DESIGN.md`, "Mirrors"), so there it is also a jump.
- **The rule is a brick**, decision 25: `scene.mirrors.choice = MirrorsByPixels(least = 140_000, band = 1.5)`. A glass of fewer pixels goes by rays; one that goes by a camera stays there until it is below `least / band`. Without rays all have
  a camera, from 4 pixels up. `MirrorsByCamera` and `MirrorsByRays` are the other two, and a program may write its own: it gets the glass, its pixels and what it was. How wide the band is to be is by argument, not by a measurement.
- So the mirrors of one's own car, 0.2 to 0.4 M each on three displays, stay with the camera, and those of all other cars, which had none or the sky, get rays for next to nothing. **That is the default.**
- With rays on, bodies of cars in a camera's picture have their rays too: the call is one, and the pixels are those of the picture.

## 6. Glass in a reflection
A pane is a hit that adds its own light, the sky it reflects among it, tints what is behind channel by channel, and **lets the same ray go on: there is no second ray for what the pane reflects**. It costs 0.1 ms from the seat and 0.0 to 0.15 from outside. Without it a car in a mirror
has no windows, and the mirror by a camera beside it has them. A setting, on by default, takes glass out: one flag of an instance.

## 7. What other modules have for it
- `vulkan`: `VulkanFeature.RayQuery`, wished for and not demanded; `VulkanStructure` and the bracket `list.build` (`vulkan/DESIGN.md`, "Structures for rays").
- `scene`: `SceneReflections`, an opening beside `SceneLighting` (`scene/DESIGN.md`, "The opening for reflections").
- `light`: nothing more; `lampLight` takes what the pixel covers from `lit`, not from derivatives of its own.
- `engine`: `hasRays` of `ProstorApp`, `rays` of its settings, `app.rays`, the call in the frame, two lines in the settings of F1 and one in its scene.
- `examples/street`, `bench`: the paint and the glass of the car marked; scenes `rays-day`, `rays-night`, `rays-mirror`.

**At the start** a traced type costs what the driver takes for its programs, once for a driver: 1.3 to 1.9 s for each, where a plain one takes 0.4 to 0.5. With `perPixel` 0 at the start the plain set is made, else that with rays, the other by a change of it; with `ShaderCompiling.Beforehand` both. With both
the car of `examples/street` has materials of two such types, 12 programs: made side by side (`scene/DESIGN.md`, section 6) it is there after 5.5 s and not 12.8 the very first time, without rays after 2.8; from then on 0.2 to 0.3 s later than without rays (RTX 4080, 2026-12-24). It loads beside the loop, frames go on. `SceneRays` itself takes 3 to 5 ms.
A program without `hasRays` takes no longer than before: `street`, `cabin-three`, `mirrors`, `mirrors-night` of `tools/bench times`.

## 8. Tests
- **Structures of `vulkan`**, `VulkanStructureSuite` of `prostor-glsl`: a ray query in a compute shader hits a triangle at its distance; a compacted structure gives the same hits, and on the 4080 is under half as large. On a card without the features the suite is cancelled, and what is made
  for rays is refused by the name of what is missing (`RayRefusalSuite`). llvmpipe has ray queries too (Mesa 25.2.8), so the suites run on two devices.
- **Bottom ones**, `RayBottomsSuite`: no frame builds over the budget; every version that is asked for is there after as many frames as the budget says; what is not asked for is freed; the bytes are those of `bytes`. Live meshes and those with bones are met where they are now, refitted once
  for a change, in their place, again if the list was given up.
- **The version that is drawn**, `ReadyVersionsSuite`: in every frame of a load, of a drive past cars, of a budget of one structure a frame and of rays that are turned on, the versions of the top structure are those of `chosen`. `PanelledPaintSuite`: a body of panels does not mirror
  itself, in the first frame it is seen in, at a change of version and in the middle of a switch.
- **Maps of shadows**, `PanelledShadowsSuite`: a body put before the eye, or an eye before a body, has in each frame the shadows that maps drawn anew give. `ToldVersionsSuite`: what a map is told of is all that is drawn in another version while the eye stands, and nothing for what is built ahead.
- **The top one**, `SceneRaysSuite`: a thing behind the viewer is in it, in the version of the displays; more things than the frame before are there after three frames; `chosen` of two viewpoints give two lists.
- **The light at a hit**, `RayMirrorSuite`: a flat `MirrorMaterial` by 16 rays is within 3 of 255 of the world drawn from behind the glass, in the median pixel, by day with shadows, at night with lamps and in fog, a tree with holes in it; a lens in a mirror gives the light of its lamp within a tenth, by 1 ray and by 16.
- **Switched off**, `RayReflectionsSuite`: the picture is the same bits. There too: a flat side whose picture moves by a tenth of a pixel a frame changes along the mirrored edge alone. `SceneReflectionsSuite` of `prostor-scene`: the back of a pane is drawn by a pipeline that cannot trace; a mirror
  does not go to and fro within the band of `MirrorsByPixels`.
- **`ProstorApp`**, `AppRaysSuite` of `prostor-engine`: `perPixel` from 0 to 1 is there in the next frame, with the same programs, pipelines and structures; a mirror by rays and by a camera shows the same.
- **Rays as a view**, `RayViewsSuite`: `SceneView.Rays` counts what a pixel has traced, `RayLight` shows what that brings, by `raysMet`, which `mirroredLight` mixes with the sky (`scene/DESIGN.md`, "Numbers in place of light"). Between two mirrors as many are counted as there are `turns`;
  in the dark the light of rays is all the light of a mirror.

## 9. Tried or weighed, and left
- More rays only where neighbours in a quad see different light: 0.93 of the price of 4 rays for all, and 1.7 times their error; half of a reflected street is edges, and those between quads are missed.
- A ray for each sample at edges of the body: those edges have MSAA already, for the body behind another is shaded by itself; the stairs are inside.
- Half the resolution, checkerboards, history, a denoiser: noise or trails in motion, and not the same on two displays (decision 22).
- One pipeline for both sides of a pane: 0.5 to 1.5 ms from the seat for rays that are not sent.
- Leaving out instances by the angle they are seen at, 0.01 rad: 0.012 ms.
- `PREFER_FAST_BUILD` for the top structure: 0.007 ms faster to build, 0.4 slower to trace in the wood.
- A structure of all LODs of a mesh, or of all meshes at the start: 402 MB and a frame of 170 ms in a car simulator.
- `surface` functions of all types at a hit: section 2.
- An instance that stands in another version than the one drawn, until that is built: for 10 frames paint mirrored the thing it lies on, 89 204 torn pixels of a panelled body that went coarser, 34 252 of a helmet that came. The sky in place of one's own surface, or a ray that leaves out
  its own instance: the shadows and the mirrors would still be of another version, and one's own mirror on the door is lost.
- The coarsest versions of a model at once, in the frame it comes: 3 to 8 ms of the CPU for 200 meshes.
- A ray tracing pipeline with its table of shaders, a pass of reflections after the opaque one: a second way for pixels to be shaded, and MSAA would have to be put together by hand.

## 10. Sources
Ray queries in fragment shaders, with few rays, coherent, one traversal for cut-outs: the Vulkan tutorial (docs.vulkan.org, "Ray Query Reflections"), Arm's learning path on ray tracing (learn.arm.com, `rt03`, `rt06`), NVIDIA's sample 16 of `vk_raytracing_tutorial_KHR`, which warns of overdraw: the
pass of depth before colour takes it away. Building anew instead of refitting, compaction without a loss, a budget of 2 ms: NVIDIA, "Best practices for using RTX ray tracing" and "Tips: acceleration structure compaction". Mirror-like reflections on cars as a cheap tier of its own at 60 frames a second:
Forza Motorsport's render modes (support.forza.net). For ray reflections under MSAA without history nothing was found.
