# prostor-raytracing

Mirror-like reflections by rays on what a program marks: bodies of cars, their glass from outside, small mirrors. Optional: without the module, on a card without ray queries or switched off nothing is paid, and the
marked reflect the sky. For a card like the RTX 4080, **not for the Steam Deck**. How it is made, measured and what was tried: `DESIGN.md`, for who changes this module.

## In an app
`new ProstorApp(…, hasRays = true)`, the materials marked, and that is all. `sbt "drift/run 23"` shows it, `23 norays` is without.
```scala signatures
RayMaterial(material): Material                                // the standard material with one word more: this surface mirrors the world, not only the sky
app.rays: SceneRays | Null                                     // refusal, things, pending, bytes: what there is, to show and to test
RaySettings(perPixel = 1, turns = 3, hasGlass = true, metres = 300, mostRoughness = 0.4, leastShare = 0.004, trianglesAFrame = 130_000)     // app.settings.rays
```
A type of your own says it itself, `MaterialType(…, isTraced = true)`. A `MirrorMaterial` needs no word: a mirror of few pixels goes by rays, a large one by its camera, `scene.mirrors.choice` = `MirrorsByPixels`.

| `RaySettings`, at any time between two frames; `perPixel` from or to 0 may compile | What it does |
|---|---|
| `perPixel` | 1, 2, 4 rays, up to 64 for a still picture; 0 is off, as `limits.withRaysIfDiscrete(settings)` starts it on a card that is weak. One is stable, nothing random is in it: edges inside a reflection are stairs |
| `turns` | how many things a ray may meet one after another: a mirror in a mirror |
| `hasGlass` | whether rays meet panes; without it a car in a mirror has no windows |
| `metres` | of the world around the viewpoint that is reflected; farther is the sky. For memory, not for speed |
| `mostRoughness`, `leastShare` | rougher than this, or adding less than this share of what is mirrored: the sky |
| `trianglesAFrame` | triangles of structures built in one frame: until its next version has one a thing is drawn in that it has |

## Without an app
```scala
val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new LodByError(pixels = 1), reflections = RayReflections))
val rays = scope(new SceneRays(glsl, scene))
scene.add(scene.load(Model(TestShapes.sphere(rings = 32), RayMaterial(Material("paint", roughness = 0.1)))), at(0, 0, 5))
frames.frame { list =>
  val seen = scene.select(list, viewpoint)             // reads `rays.settings`
  rays.follow(list, seen)                              // not called: this frame has none
  scene.mirrors.draw(list, seen, picture)()
  val draws = scene.prepass(list, seen, picture)
  scene.opaque(list, draws)
  scene.blended(list, draws)
}
```
`RayReadmeSuite` compiles and runs it. One call of `follow` after `select`, and all later draws of this selection have rays, the pictures of mirrors too.

`follow` gives the structure to any shader of yours that asks for `GL_EXT_ray_query`:
```scala
frames.frame { list =>
  val seen = scene.select(list, viewpoint)
  val through = rays.follow(list, seen)
  if (through.bits != 0) list.writes(met).compute("whiskers") { compute =>
    compute.bind(program)
    compute.push(WhiskersPush(met.output, through, eye = viewpoint.position - viewpoint.origin))
    compute.dispatch(1, 1, 1)
  }
}
```
Places in the structure are from `viewpoint.origin`. An instance gives the number of the object as its custom index and, as its offset, what `RayThing.glsl` takes apart: the version that was met, its indices, whether
it is a cut-out or glass. **Ask with the mask 1**: in the middle of a switch both versions of a thing are there, and bit 1 is of one of them. **Cut-outs are not opaque**: a query that does not look at candidates goes through them, or takes them whole with `gl_RayFlagsOpaqueEXT`.
At the start `follow` gives 0 until the first structures are there; on a device without ray queries always, and then `refusal` says why, and nothing is made or recorded.

## What it costs
RTX 4080, three displays of 2560×1440, 4 samples; added to the frame, ms, one ray:

| | by day | at night, 40 lanterns |
|---|---|---|
| from the seat of a car, 4 % of the pixels | 1.1 | 1.5 |
| before a car, 12 % | 2.1 | 2.8 |
| 2 rays; 4 rays | ×1.8; ×3.2 | |

It is by pixels, some 1.4 to 2 ns each, and 0.15 ms for the structure: a wet road over a third of three displays would be 5 ms. **Faster**: fewer marked surfaces, `turns = 1`, a fifth to a quarter less. Memory: 32 bytes a triangle, 13 MB for a street.
**The first start takes longer**: shaders of a traced type take the driver 1.5 to 1.9 s each, plain ones 0.4 to 0.5; made once, when a model or a switch of `rays` needs them (`compiling`, `engine/README.md`, 3).

## What to know
- **A ray meets each thing in the version that is drawn**: while rays run, `select` takes only versions that have a structure, for displays and shadows too. A new version is thus drawn some frames later than without rays; within `metres` alone.
- **When all is there**: `rays.pending == 0`, for a picture that is kept or measured: shadows and reflections are then those of the versions that stay. The card tells of what it lacks two or three frames later, so ask that long after the start, a jump of the eye or an `add`. After a start marked surfaces mirror the sky for some frames, until all around is built.
  What `app.load` brings is seen, and `isLoaded`, once rays can meet it, for a car of 200 meshes 12 frames later. What `scene.add` brings is seen at once, and in reflections some frames later.
- `app.view = SceneView.Rays` shows where they go and how many, `RayLight` what they bring: a surface that is large in the first and black in the second is not worth its mark.
- Mark what is polished: rougher than 0.4 the sky is shown, for a ray is sharp and a dull surface is not.
- **A ray sees the standard `Material` that stands beside a `MaterialType` of yours, not its GLSL**: give it colour, maps and roughness that are near, for a detail that only your GLSL lays over it the mean of its colour in `baseColor`.
  A red that only the GLSL knows is white in every reflection by rays, in a small mirror too, and red in the same mirror when it is large enough for its camera. `notes` of the model tell of a material whose slot has a map of colour while it has a grey `baseColor` and no `baseColorMap`.
- **For what your GLSL moves, a mesh that rays alone meet**: `scene.seenIn(live.node, ViewKind.Ray)` with `RayStandIn.material(name)`, its vertices written by `RayStandIn.write(surface, colors, vertex, color, up, sky)`, `up` being the metres to the thing it lies under. The ground of `prostor-nature` has one.
- A `LiveMesh` and a mesh with bones are met where they are now, for a refit each frame they change, all of them, not by a budget. **To leave one out**: `scene.seenIn(node, …)` without `ViewKind.Ray`.
- Far lamps as points are in no reflection; the highlights of the sun and lamps on paint are as without rays.
- A pane mirrors from outside only: from the cabin it has no rays.
- What a camera shows of a mirror is smoother in crowns and far cars, for a ray has no samples; a mirror that goes over from one to the other is seen as grain that comes, not as a shift.
