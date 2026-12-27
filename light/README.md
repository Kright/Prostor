# prostor-light

The light of lamps and shadows, of the sun as well: lanterns, headlights, points of lamps far away, finer shadows in a cabin. Stands on `prostor-scene`; a viewer or a scene indoors does without it.
In a `ProstorApp` it is `app.lights`. How it is made: `DESIGN.md`.

## 1. What a program writes
A lantern over a street, its glowing mesh, its shadows and the point it is from afar:
```scala
val app = new ProstorApp("Street", 1280, 720, environment = night)
app.load(Path.of("street.glb"))
val post = app.load(Path.of("post.glb"), places)                                  // at a thousand places, say
val lantern = Lamp(Beam.cone(candela = 4000, inner = 1.1, outer = 1.3), LampColor.ofKelvin(2700), reach = 30)
app.lights.add(lantern, post.root, "lantern")                                     // it shines along +z of the node of that name, at each place
while (app.nextFrame()) app.draw(app.look(head))
```
A car that is driven by day and by night:
```scala
val low = Lamp(Beam.picture(lowBeam, width = 1.4, height = 0.5), LampColor.ofKelvin(4300), reach = 120)      // cd by direction; or Beam.ofIes(file)
val car = app.load(Path.of("car.glb"))
val headlamps = ArraySeq("lamp_left", "lamp_right").map(app.lights.add(low, car.root, _, shinesThrough = car.root))
app.lights.addPreciseBox(car.root, cabin)                                       // finer shadows in this box, in the axes of the car

while (app.nextFrame()) {
  headlamps.foreach(_.factor = if (isDark) 1 else 0)
  app.scene.move(car.root, pose)
  app.draw(app.look(head))
}
```
Both are in `ReadmeSuite`; `drift 23` has them: `RoadsterLamps`, `Street.lamps` of `examples/street`. `PlaneLamps` of `islands` has lamps that are seen from one side alone.
- **The sun needs no line**: the brightest directional light of the `Environment` casts shadows, the moon by night. Nor do mirrors, or the light in smoke.
  It may turn: among hills 0.02 ms by a real clock on the RTX 4080, 0.06 by one 36 times as fast; one that stands costs nothing.
- **What is not there costs nothing**: without a lamp, a light in the sky or a box nothing is made and nothing drawn.
- **Trap: where most of the view is black**, a lamp or two in an open field, an `AppEye` gets used to the black and burns what is lit to white. Tell it the darkest, a quarter of what the lit ground shines:
  `EyeSettings(leastNits = 1)` for a lantern of 4000 cd 5 m up. By the place: `engine/DESIGN.md`, 5.

## 2. Lamps
```scala signatures
lights.add(lamp, node, name = null, shinesThrough = null, lens = null): PlacedLamp   // name: of a node below, or the end of its path, "left/lamp"
lights.add(lamp, place): PlacedLamp            // without a node and without a source to see
Lamp(beam, color, reach)                       // metres to where its light has come smoothly to nothing
Beam.point(candela)
Beam.cone(candela, inner, outer)               // radians from the axis: all of the light, none
Beam.picture(candela, width, height, columns = 256, color = null)   // cd by a unit vector, +z ahead, y up, +x to the left; a window of so many radians
Beam.window(candela, left, right, bottom, top, columns = 256, color = null)   // the same by radians from the axis to each side: a low beam has most of it below
Beam.around(candela, side = 65, color = null)  // the same, all around. `color`: LampColor by a unit vector, for a slide, a stained glass, a disco ball
ProjectorLens(plain, bend = 0.35)              // the rainbow at the edge of a low beam: give its `candela` and `color` to a Beam
Beam.ofIes(file)                               // IES LM-63, as the maker has measured it
LampColor.ofKelvin(kelvin); LampColor.like(r, g, b)   // how bright is told by the candela alone
lamp.factor: Double                            // 1 at first, 0: out
lamp.dim(stand, factor)                        // one of the places of its node
lamp.castsShadow = true                        // false: it shines through all and has no map, for the rear lamps of a pack
lamp.mapScale: Double                          // 1 at first, by powers of two; 2: a map twice as wide, for the headlamps of the player
lamp.lamp; lamp.place; lamp.isThere; lamp.close()    // another beam or colour, another place: `lamp.lamp = …`
```
- **A lamp goes with its node**, at each of its places, is out while that is hidden and gone when it leaves the scene. A model that is still read is waited for; one without such a node is told by the names it has.
- **The meshes of that very node that emit are its lens**: they glow as much as the lamp shines towards the eye, fade into a point far away and cast no shadow in any lamp. `lens = "bulb"`: those of this material alone.
  Nothing emits: a light without a source to see. The colour of emission matters only where it is 0: a red lens lets no green out.
- **Trap: a lens inside a body is not seen**, though the ground is lit.
- **Trap: a beam in the lens dazzles.** One that is right for the ground, 100 000 cd, hides by its glare what it stands on. Two lamps, one with the beam at a node without a lens, one with what the eye is to see: `PlaneLamps`.
- **Two lamps at one node**, low and high beam: the lens glows by the sum.
- **A narrow window has fine shadows**: the map of the lamp is just as wide and as high as that of its beam, and leans with it. 80 × 39 degrees have texels of 4 cm by 2 at 25 m, 40 × 10 of 2 cm by 4 mm.
- **A beam in colour** has its hue by direction and its candela apart, and the colour of the lamp is a factor over it: `Beam.around(spots, side = 513, color = way => …)`. The lens and the far point have the colour that goes to the eye.
- **`new ProjectorLens(lowBeam)`** makes the rainbow at a sharp cutoff: 0.6 degrees of blue and violet over it, yellow under it. The cutoff must be sharp, 0.2 degrees or less, and the picture fine: `columns = 1024` for 70 degrees.
- **A lamp that turns**: one of `Beam.point` or `Beam.around` that shines to over 150 degrees from its axis draws no map anew as it turns about its own middle; a cone or a window draws its own in each frame.
- **`shinesThrough = car.root`**: it and all below cast no shadow in this lamp; with as many places as the lamp has, each in its own.
- **Say `reach` for lamps that are many**: without it it is where the brightest direction gives 1 lx, 63 m for this lantern. A pixel pays for each lamp that reaches it. The lamp itself is seen from any distance.
- Make a beam once: it is a picture on the card. Colour and brightness may change in every frame, some hundred may come in one. The first frame that has any takes 0.12 to 0.16 s.
- **Glass casts no shadow** and lets all light through; cut-outs cast by their alpha.

**Finer shadows in a box**, a cabin seen from its seat, in the axes of a node, texels from 1.5 mm in place of 1.2 cm:
```scala signatures
lights.addPreciseBox(node, box, priority = 0): PlacedBox   // four at once, by priority, then by size on the screen
box.isOn = true                                // false: it sleeps, for a cabin nobody looks into
box.close()
```

## 3. A second picture from about the same place
A camera at the back of the car reads the light and the shadows of the first picture, in its list and after it, and pays for its scene and pixels alone. In the body of `app.draw(viewpoint)`:
```scala
val seen = scene.select(list, Viewpoint(rear, small).withOriginOf(viewpoint))   // with an origin of its own it is refused
val draws = scene.prepass(list, seen, small)
scene.opaque(list, draws, lights.drawn)
small.resolve(list)
```
Shadows are as fine as they are there for the first viewpoint. A view from far away has `LightMaps` of its own: `DESIGN.md`, 1.

## 4. Settings
`app.settings.light`, saved with the others, `light.sun = none`, and in the panel of F1; another one between two frames is a change. No pipeline is compiled for it, but for the penumbra below.
```scala signatures
LightSettings(sun = SunShadows(), lamps = LampShadows(), precise = PreciseShadows(), lampPixels = 4)
SunShadows(side = 2048, levels = 7, nearest = 12, ratio = 3, band = 0.1, filter = ShadowFilter.Tent7, bias = ShadowBias(), leastLux = 0)
LampShadows(megabytes = 128, texelsAFrame = 16 << 20, side = 2048, filter = ShadowFilter.Tent7, bias = ShadowBias())
PreciseShadows(megabytes = 24, boxes = 4, side = 2048, lamps = 4, lampSide = 1024, finestTexel = 0.0015, …)
ShadowBias(steps = 1, texels = 1, slope = 1)
lightSettings.withFilter(filter): LightSettings        // for all three; with `Penumbra` for the sun the others have `Tent7`
```

| Field | What it does, what it costs |
|---|---|
| `sun` | null: none. Seven squares that reach 12 m, 36 m and so on to 8.7 km from the viewer; `levels = 3, nearest = 20, ratio = 5` are 20, 100 and 500 m. 96 MB, 24 with a side of 1024 and texels twice as large |
| `lamps` | null: lamps without shadows. Shadows cost as much again as the light; 8 MB at a time, as needed. For the Steam Deck 80 and 6 << 20 |
| `precise` | null: the common maps. A box takes some 0.1 ms on the RTX 4080 and 1.3 on the Deck if all in it moves; `side = 1024` is a quarter of the texels, `lamps = 0` the sun alone |
| `filter` | `Tent7` is the softest and steadiest; `Tent5` a sixth cheaper on the RTX 4080 and a quarter on the Deck, `Hardware` cheaper yet, with teeth; `Penumbra`, of the sun alone, below |
| `bias` | more: light leaks in at the foot of a wall; less: stripes on what is lit. For models with thin or one-sided walls alone |
| `band` | the share of a level at whose edge the next one is mixed in |
| `leastLux` | a weaker light of the sky casts none, no pixel asks: 1 is a night without shadows of the moon, 0.3 lx: 0.5 ms less on three displays of the RTX 4080. The maps stay |
| `lampPixels` | a lens of so many pixels or fewer is a point; 0: none |

- **Trap: thin things pale.** What is thinner than 4 texels never gets to full shadow: a post of 8 cm is dark within 12 m and half dark to 36 m. A larger `side` or a box helps.
- **An edge is 3 texels soft, whatever casts it**: too sharp for a tower. That of the sun can be as in life, 0.9 cm for each metre to what casts, below.

### A penumbra as wide as the sun makes it
```scala
app.settings = app.settings.copy(light = app.settings.light.withFilter(ShadowFilter.Penumbra))
```
- Of the sun and the moon alone, in the boxes too, and off by default. On the RTX 4080 a street by day takes 0.90 ms in place of 0.82 at 1280×800, 3.4 in place of 2.6 on three displays of 2560×1440.
  Not for the Deck: 11.6 ms in place of 8.4.
- When it is chosen its shaders are compiled beside the frames, which have `Tent7` until then. A program without a `ProstorApp` gives `LightGlsl.penumbra` to its `ReplacingCompiler`, else the filter is `Tent7`.
- An edge is 4 to 30 texels wide, 35 cm in the nearest level, that of a thing 40 m away, in a box of one 5 m away: what is farther is too sharp.
- **Trap: a spot of light smaller than its penumbra has dots**, sun through leaves on a car near by. A thin bright rim stands where the shadow of a post crosses that of a far tree.

## 5. When a budget is short
What came of your numbers is in `app.shadows`: `bytes`, `lamps.report`, `precise`.

| Short of | What happens | Told by |
|---|---|---|
| `lamps.megabytes` | maps are halved, the largest first. If even 64² for each is too much, the farthest lamps shine through walls | `smaller`, `withoutMap`; `wanted`: MB for all |
| `texelsAFrame` | maps come some frames later. A lamp whose map was never drawn is dark until its turn: 4 frames for a town after a jump | `waiting`, `latest` in frames |
| `precise.megabytes` | a half of the side, then the common maps | `smaller`, `withoutMap` of `app.shadows.precise` |
| memory of the card | fewer maps of lamps, or none of the sun; it is tried again | a line |

What is missing is told once by `app.tell`, with the setting to change:
`light.lamps.megabytes = 128: 12 of 1040 lamps have no shadows, the farthest is street/lantern, place 870; 190 MB would do for all`.

**Where the maps look, over the picture**: `app.marks.lamps = true`, `sun`, `boxes`, or their switches in the panel of the scene under F1. A lamp has a small pyramid or cube, yellow with the side of its map in texels, red without a map.
By hand: `app.shadows.lampFrusta`, `boxFrusta` and `sunFrusta(eye)` give each a `ShadowFrustum`: `name`, `place`, `side`, eight `corners`; `addTo(app.lines, LineColor.red)` draws it. They make objects: not for each frame.

## 6. What it costs
| ms, a night street of 1000 lamps | Steam Deck, 1280×800 | RTX 4080, 2560×1440 |
|---|---|---|
| light of lamps, reach 30 m | 0.6 to 0.9 | 0.05 to 0.08 |
| their shadows, `Tent7` (`Tent5`) | 1.4 to 2.2 (1.0 to 1.6) | 0.07 to 0.12 (0.06 to 0.10) |
| the shadow of the moon or the sun | 0.55 to 0.7 (0.41) | 0.06 to 0.08 |
| maps of lamps on a drive | 0.45 | 0.13 |
| a box: the sun and four lamps | 1.3 | 0.1 |
| far lamps | 0.025 | 0.005 |

- **A pixel should be in the light of few lamps.** Beams that end where they do in life, 75° for a street lamp, and a short `reach` matter more than any filter. One lamp with shadows over the whole screen is 0.39 ms on the Deck.
- **To give up first on the Deck**: `Tent7` (0.9 ms), a box (1.3), texels a frame. Memory is up to 255 MB by default, up to 183 with `sun.side = 1024`.

## 7. Of one's own
- **The look**: the pieces `shadow_filter`, `sun_shadow`, `lamp_light`, `candela` of `LightGlsl`, `point_light` of `ViewGlsl` are replaced by name (`glsl/README.md`); the head of each text says what it gives.
- **Light in the air**, of smoke or haze, for a pass of yours: the piece `LightGlsl.airLight`, `DESIGN.md`, 7.
- **Another way of shadows** is another `SceneLighting`, given to the scene; its `viewGlsl` tells the views what it reads. `ShadowCuller` of `scene` finds what each map sees.
- **Without a `ProstorApp`**: `Lighting`, `LightMaps` and the order of their calls are in `DESIGN.md`, 1. `lights.prepare()`, on any thread, compiles the shaders beforehand; an app does it by itself.
