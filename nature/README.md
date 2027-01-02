# prostor-nature

Land as a function of a place, with roads, grass, woods, stones and water, drawn from under the eye to mountains ten kilometres away and asked by whatever drives, flies or walks there. A library beside `prostor-engine`.
How it is made: `DESIGN.md`, for who changes this module.

## 1. An island
```scala
val land: Land = Land(Lands.island(half = 2500, high = 300, seed = 7), water = 0)
  .withRoads(Road.dirt(Array(Pga3dPoint(230, 0, 268), Pga3dPoint(0, 0, 262), Pga3dPoint(-250, 0, 600), Pga3dPoint(-745, 0, 160), Pga3dPoint(60, 0, -430), Pga3dPoint(730, 0, 20)), isClosed = true))

@main def island(options: String*): Unit =
  Using.resource(new ProstorApp("Island", 1280, 720, HeadlessRun.of(options), types = Nature.types))(playIsland)

def playIsland(app: ProstorApp): Unit = {
  val eye = new AppEye(app)
  val nature = new Nature(app, land)
  val camera = new FlyingCamera(Pga3dPoint(205, land.height(205, 300) + 2, 300), yaw = -1.6)
  while (app.nextFrame()) {
    eye.follow()
    camera.fly(app.input, app.dt)
    val view = app.look(camera.pose)
    nature.follow(view)      // once a frame, before the draw
    app.draw(view)
  }
}
```
- `types = Nature.types`, beside your own; without them the first frame says so.
- `new Nature` returns at once: the ground is there after a second, coarse first, trees soon after, the nearest first, all of it by `nature.isReady`. Land and woods answer from the start.
- `sbt landscape/run` is such a program with a sky.

```scala signatures
new Nature(app: ProstorApp, land: Land, startLook: NatureLook = NatureLook(), startWind: Wind | Null = null, pictures: Arena ?=> GroundPictures = Ground.pictures)
NatureLook(ground = GroundLook(), grass = GrassLook(), woods = WoodsLook(), stones = StonesLook(), water = WaterLook())
```
```scala
nature.wind.x = 8                               // metres a second
nature.look = nature.look.copy(grass = GrassLook.none, water = WaterLook(foam = 0.5))   // the settings of a player, between two frames
nature.woods.look = WoodsLook(end = 2000)       // the same for one part
```
**Its parts are `ground`, `roads` for the bridges, `grass`, `woods`, `stones`, `water` and `wind`**, each as in the sections below. One can be made without the others: `new Ground(app, land)` with `types = Ground.types`, then what stands on it with `ground.windows` and one `Wind`, each followed by its own `follow(view)`, the ground first.
To put your own in the place of one give it the look `none`, which costs nothing.

**A walk in a birch wood**, and **a flight over ten kilometres**, are the same loop with other rules:
```scala
val birches = Land(Lands.hills(high = 30, seed = 3), cover = (x, z) => if (Math.hypot(x, z) < 15) 0 else 0.9)   // a clearing
  .withRoads(Road.path(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(40, 0, 60), Pga3dPoint(30, 0, 160))))
val nature = new Nature(app, birches, NatureLook(grass = GrassLook(tall = 0.3), woods = WoodsLook(kinds = ArraySeq(PlantKind.birch -> 3.0, PlantKind.bush -> 1.0))))
walker = nature.woods.push(walker, radius = 0.3)                                                               // out of the trunks

val range = Land(Lands.level(Lands.island(half = 5000, high = 550, seed = 1), x = 0, z = 0, radius = 700, height = 40), water = 0)
  .withRoads(Road.asphalt(Array(Pga3dPoint(0, 0, -600), Pga3dPoint(0, 0, 600)), width = 30, lines = false))    // a strip
val nature = new Nature(app, range, NatureLook(grass = GrassLook.none), new Wind(app, x = 6))
val isCrash = plane.y < range.surface(plane.x, plane.z)                                                        // the ground or the water
```

## 2. Asking the land
```scala signatures
new Land(wild: (Double, Double) => Double, water: Double = Double.NegativeInfinity, cover: (Double, Double) => Double = Lands.groves(seed = 5), limits: GroundLimits = GroundLimits(), roads: ArraySeq[Road] = ArraySeq.empty, plots: ArraySeq[Plot] = ArraySeq.empty)
Land.of(hills: HeightMap, water = Double.NegativeInfinity, cover = Lands.groves(seed = 5), limits = GroundLimits(), roads = ArraySeq.empty, plots = ArraySeq.empty)   // a grid of a file or an editor; beyond its edge it goes on level
land.withRoads(more: Road*): Land
land.withPlots(more: Plot*): Land               // section 10
land.height(x, z): Double                       // metres
land.surface(x, z): Double                      // of the ground or the water, whichever is higher
land.at(x, z, to: LandPoint)                    // all there is to know of a place
land.hit(from: Pga3dPoint, way: Pga3dVector, within): Double   // metres along a unit vector, infinity for none, 0 from under the ground

Lands.island(half, high, seed)                  // around zero, the bed of the sea below 0
Lands.hills(high, seed)                         // without an end, from 0 to `high`
Lands.level(wild, x, z, radius, height)         // the same with a level place in it: a town, an airfield, a start
Lands.groves(seed)                              // woods and clearings, for `cover`
```
```scala
val point = new LandPoint                       // one for who asks, used again
land.at(wheel.x, wheel.z, point)
val grip = point.kind match {
  case GroundKind.Asphalt => 1.0
  case GroundKind.Sand | GroundKind.Snow => 0.4
  case _ => 0.7
}
val isSteep = point.normal.y < 0.8              // `height`, `fromRoad` and `cover` are there too
val far = land.hit(camera.position, camera.forward, within = 500)
```
- **A land is a pure function**, asked by several threads at once, physics too, and without garbage. Yours has to be so as well: `Land((x, z) => 10 * Math.sin(x / 50))`. `at` costs five times `height`, `hit` 20 to 100 times.
- **`cover`**, 0 to 1, is how much of the ground crowns are to hide: trees stand by it, and litter lies there in place of grass. It is kept off roads, water, cliffs and heights by itself.
- **`GroundLimits`** says where kinds begin: `heathFrom` and `snowFrom` in metres of height, `rockFrom` as a slope, `sandTo` over the water. **Crowns that close over a road** or a plot: trunks stand from `crownsFrom` metres beside its edge, all of the wood from `crownsWhole`; `GroundLimits(crownsFrom = 0.7, crownsWhole = 2)` in place of 2.5 and 9, and tall kinds with wide crowns, as `oak`. The picture differs from `kind` by some metres at a border.
- `hit` may pass a crest thinner than 0.2 % of the way to it. A click finds the drawn ground too, by `app.pick`; rays of reflections only if they are to (4).
- `Noise.octaves`, `Noise.ridges` and `Noise.value` are for a land of your own.

## 3. Roads
```scala
val valley = Land(Lands.hills(high = 40, seed = 5)).withRoads(Road.dirt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(90, 0, 40), Pga3dPoint(200, 0, 0))))
```
A smooth line through two points or more, that the land is levelled to: wheels, trees and the picture have it with nothing more. Asphalt, dirt and paths, tilt in bends, dams and cuttings at heights of your own, runways, rails and lanterns along it, what a road tells of itself: [`ROADS.md`](ROADS.md).

**A bridge**, `bridges` of a road, drawn by `Nature`, or by `new Roads(app, ground)`: `land.height` is the ground under it, `land.floor(x, y, z)` what is under a wheel at `y`: [`ROADS.md`, 4](ROADS.md#4-a-bridge).

## 4. Its look
```scala
ground.look = GroundLook(grass = LinearColor(0.09, 0.08, 0.03), snow = LinearColor(0.7, 0.75, 0.8))   // autumn, between two frames
val stony = new Ground(app, land, pictures = Ground.pictures.copy(rock = granite))                     // your own, near the eye
```
`GroundLook` has a colour for each kind, the mean of it; pictures make it lighter and darker. With `isPlain = true` fewer of them are read, up to 0.7 ms less on a weak card, and turf is seen to repeat.
**Polished things mirror the land with `GroundLook(isSeenByRays = true)`**, in an app with `hasRays = true`; else they show an even grey ground there. Rays then meet a coarse mesh of it: cells of 1 m around the eye to 16 m at 250 m, a little under the land, in its mean colours, with its shadows and the dark under crowns.
It costs a strong card 0.1 ms and the loop 0.1 ms while you drive, and nothing when it is off or there are no rays. It has neither pictures nor relief nor blades, so it is for paint and glass: in a large flat mirror by rays the meadow is bare. In a plot it follows `plot.height`: give one if your ground lies lower than the land would.

A `GroundPictures` has a normal in red and green, height in blue, by which kinds reach into each other, and lightness in alpha; each repeats without a seam.

**A material of yours that lies or grows on it** has the functions of the ground, `heightAt`, `normalAt`, `fromRoad` and `coverAt` at x and z, as it is drawn in this frame:
```scala
final case class CarpetOwn(view: GpuAddress[GroundView], pad: Pad[8] = Pad()) derives GpuStruct

val carpet: MaterialType[CarpetOwn] = MaterialType("carpet", "Surface surface(SurfacePoint at, MaterialRow row, CarpetOwn own) { return standardSurface(at, row); }",
  VertexMovement("""
    vec3 moved(VertexPoint at, CarpetOwn own) {
      vec2 p = vec2(at.origin.xz) + at.place.xz;
      return vec3(at.place.x, heightAt(own.view, p) + 1.0 - float(at.origin.y), at.place.z);
    }""", reach = 40), uses = ArraySeq(NatureGlsl.ground))((_, _) => CarpetOwn(GpuAddress(0)))
```
```scala
val parameters = model.parameters("carpet", carpet)
app.scene.change(parameters, CarpetOwn(ground.windows.address))   // before it is drawn for the first time
```
Its mesh is level and close enough, with `limits = LodLimits(most = 1)` in its `MeshPart`. Without a drawn ground: `new GroundWindows(app, land)` and its `follow(view)`.

**What sways** asks one wind: `new Wind(app, x = 6)`, metres a second to where it blows, `x`, `z` and `pace`, 0 for a pause, to be changed at any time, and `wind.follow()` in each turn, by each that it moves. In a shader with `NatureGlsl.wind` among its `uses` and
`wind.address` in its parameters `windAt(own.wind, p)` is the wind there now, with gusts that go by; `own.wind.at[0].seconds` is the time for what goes to and fro.

## 5. Grass
```scala signatures
new Grass(app: ProstorApp, windows: GroundWindows, wind: Wind, startLook: GrassLook = GrassLook())
GrassLook(tall = 0.5, end = 90, density = 1, flowers = 1, isCards = false, green = null, dry = null, heath = null)   // `grass.look = …` between two frames; GrassLook.none costs nothing
```
- **Blades with flowers among them**, on turf and heath by themselves: none on a road, sand, rock, snow or a steep slope, few under `cover`, a strip between the ruts of a dirt road.
- **There is no border where it ends**: from half of `end` on blades go over into the ground, which has their colour, unless you give them another `green`, `dry` or `heath`.
- **Cheaper**: `density = 0.5`, `end = 45`, which is what `NatureLook.plain` has. `isCards = true`, pictures of tufts, costs as much as those and is coarser near the eye, without flowers: for grass that is seen from afar.
- `grass.press(wheels, radius = 0.4)` before `follow`: it lies there in this frame, under feet too, or a fallen log. `wheels` are a `FlatArray[Pga3dPoint]`, of which the 8 nearest to the eye count. 
- It throws no shadow, and rays do not see it. Light goes through it: against a low sun it shines.

## 6. Woods and stones
```scala signatures
new Woods(app, land, startLook = WoodsLook(), startWind = null, ground = null)   // types = Woods.types; give it ground.windows, or a wood is not dark inside and is brown beyond `end`
WoodsLook(kinds = WoodsLook.mixed, spacing = 6.5, end = 5000, seed = 5, shareAt = KindByPlace.needlesAbove, tallAt = KindByPlace.one, detail = 1)   // kind -> share; WoodsLook.none
WoodsLook.belts(foot, top, water = Double.NegativeInfinity)   // the woods of a mountain between two heights
woods.near(x, z, radius)(take)                  // each Plant whose foot is there: kind, place, height, trunkRadius, crownRadius
woods.push(place, radius = 0.3)                 // out of the trunks, for who walks
new WoodsPlan(land, look = WoodsLook())         // the same `near` and `push` without an app: for a server, a test, physics; `woods.plan` is that of the drawn ones
new Stones(app, land, startLook = StonesLook(), ground = null)   // types = Stones.types; StonesLook(density = 1, spacing = 5, end = 1200, seed = 5); StonesLook.none
stones.near(x, z, radius)(take)                 // each Stone: place, radius
Plants.model(kind, shape = 1)                   // one tree for places of your own, or Scatter(land, spacing, seed)(box)(chance)
Plants.source(kind, shape = 1)                  // the same for a loader that reads models by their source: many cells share one
Plants.blow(scene, plant, wind, eye = null)      // once for each model of a plant that is in the scene, or it stands still
new PlantsEye(app, detail = 1)                  // one for all of those, with `follow(view)` in each frame: without it their versions change by a leap
```
```scala
val birches = Land(Lands.hills(high = 30, seed = 3), cover = (x, z) => if (Math.hypot(x, z) < 15) 0 else 0.9)   // a clearing in a wood
val woods = new Woods(app, birches, WoodsLook(kinds = ArraySeq(PlantKind.birch -> 3.0, PlantKind.bush -> 1.0)))
walker = woods.push(walker)
var isCrash = false
woods.near(plane.x, plane.z, radius = 8)(tree => if (plane.y < tree.place.y + tree.height) isCrash = true)
val onServer = new WoodsPlan(birches, woods.look)   // the same trunks where there is no card
woods.look = woods.look.copy(spacing = 9)       // at any time: the old wood is seen until the new one is there
val camp = Scatter(birches, spacing = 6, seed = 4)(box)(point => if (point.cover == 0) 0.5 else 0)
app.build("tents", camp)(Model(SolidMesh.box("tent", -1, 0, -1, 1, 1.5, 1), Material("canvas")))
```
**Which kinds grow where, and how tall**: `shareAt` is times the share of a kind at a place, `tallAt` times its size, 0.25 to 2.
```scala
val beech = PlantKind.oak.copy(name = "beech", height = 20, leafColor = LinearColor(0.060, 0.102, 0.028), barkColor = LinearColor(0.16, 0.15, 0.14))
val hill = WoodsLook(kinds = ArraySeq(beech -> 3.0, PlantKind.oak -> 1.0, PlantKind.pine -> 1.0, PlantKind.spruce -> 2.0),
  shareAt = (kind, x, z, at) =>                        // `at` is the LandPoint there; smoothStep is of MathUtil
    if (kind == PlantKind.pine) smoothStep(150, 50, Math.hypot(x - 400, z))      // on one stretch
    else if (kind == PlantKind.spruce) smoothStep(100, 160, at.height)           // above
    else smoothStep(160, 100, at.height),                                        // below
  tallAt = (kind, x, z, at) => 1.1 - 0.5 * smoothStep(150, 250, at.height))
woods.look = WoodsLook.belts(foot = 0, top = 285, water = 0)   // by one word: birches by the water, oaks below, pines on steep slopes, spruces above, low ones at the edge
```
- No trunk moves by either, nor by other shares of trees: kinds make up for each other, and only where each has 0 stands none. Borders are as soft as your function. The ground beyond the end, litter and the dark under crowns go by the kinds of the place, within 48 m.
- Both are asked by several threads at once, some times for each tree, and have to be quick and without garbage. Two looks with two functions are two woods, so make a look once and not in each frame. Low trees stand as far apart as tall ones.

- Where trees stand is the `cover` of the land, which kinds and how close is the look: `oak`, `birch`, `spruce`, `pine`, `dead`, `bush` of `PlantKind`, or yours, `PlantKind.oak.copy(name = "red oak", leafColor = …)`. Kinds keep together, by default those with needles higher up; what is lower than
  4 m stands at the edges. A kind is grown once, some seconds of a core, and then found in the cache.
- **`near` is for any thread, without garbage and without a card**, and tells of trees that are not drawn yet or never will be: the same land and look are the same wood, in a `WoodsPlan` on a server too. A new place costs a tenth of a millisecond.
- Far plants are pictures from all around, with light and shadow of their own; from a fifth of `end` on small ones are left out, bushes end at a seventh of it; beyond `end` the ground has the colour of their crowns. **Rays** see leaves without wind, and far plants as two crossed pictures.
- **Plants go over from version to version as the eye comes nearer**, by themselves in `Woods`. `detail` of the look shows each version to so many times its distance, 2 for finer plants while the rest of the scene stays as it is; for plants of your own it is `app.scene.lod(node, NodeLod(detail = 2))` and the same `detail` of their `PlantsEye`.
  Finer plants cost by night most: they are drawn again for the maps of each lamp that moves. Keep `AppSettings.lodBand` at 0.1 or less.
- A plant from a file: `app.load(file, Scatter(…)(…)(…))`.

## 7. Water
```scala signatures
new Water(app: ProstorApp, windows: GroundWindows, wind: Wind, startLook: WaterLook = WaterLook())   // types = Water.types
WaterLook(deep = LinearColor(0.004, 0.022, 0.036), shallow = LinearColor(0.045, 0.205, 0.190), clear = 1.0, longest = 45, foam = 1, sand = null, mirror = 0.5, isShown = true)   // `water.look = …` between two frames; WaterLook.pond, WaterLook.none
```
- At `land.water` to the horizon: a sea, and a pond wherever the land goes under it; no rivers. From below it is not seen. Its bottom is the `sand` of the ground.
- **It is level and still for who swims**, `land.surface`: waves are in its light alone. The wind raises them, `longest` metres long at most, and none blows none.
- **All that stands is seen in it**: drawn once more where water is in sight, with `mirror` pixels for one of the display each way. 0 mirrors the sky alone and costs nothing. What is not `seenIn` `ViewKind.Mirror` is not there; nor is what your own passes draw, unless you give them to `mirrors.draw`.

## 8. What it costs
**60 frames a second on a weak card**, a Steam Deck with a wood and a meadow in view, are three words, one of each layer:
```scala
val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = 10), clouds = Clouds(cover = 0.25), detail = CloudsDetail.light)
val app = new ProstorApp("Island", 1280, 800, environment = sky, types = Nature.types, startWith = _.nearest(AppQuality.Light.of(AppSettings()).copy(scale = 1)))
val nature = new Nature(app, land, NatureLook.plain)      // thin grass to 45 m, a sea that mirrors the sky alone, a ground that reads less
```
| ms of the card, 1280 × 800, on the Deck | as it is | with these |
|---|---|---|
| the edge of a wood behind a meadow | 22.2 | 11.4 |
| a meadow, mountains behind | 20.1 | 10.5 |
| a wood on a rocky slope | 18.3 | 9.6 |
| through a wood at 5 m/s; over a meadow at 20 m/s | 20.6; 23.6 | 10.9; 15.5 |
| over it all at 50 m/s, 60 m up | 19.7 | 13.7 |

Look at it by `sbt "landscape/run plain"`. The rest of 16.7 ms is for what is yours. With more to spare give back the grass first, `GrassLook()` for 1.9 ms; with less take `scale = 0.85`, 2 to 3 ms less, or 0.7, 4 to 6 less. **Clouds are the first to look at**: as they are they take 3.9 ms there, with `CloudsDetail.light` 0.9.

- **The loop**: 0.1 to 0.4 ms a frame, at rest and at 100 m/s alike. Heights are counted beside it, by the `executor` of the app: flying low at 100 m/s keeps most of one core busy.
  Without such a core the ground near the eye gets coarser while you fly, without a hole.
- **The card**: 40 MB, and the pixels it covers, near and far alike. A third of their price is the ground's own, the rest the light on it: less light or a smaller picture helps more than a plainer land.
- **What grows**, ms from a man's height, over a land and a sky alone; `none` of either costs nothing:

| | a weak card, 1280 × 800 | a strong one, 2560 × 1440 |
|---|---|---|
| land and sky | 11 to 14 | 1.7 |
| grass: blades, `density = 0.5`, `end = 45`, cards | 4.1, 2.1, 3.6, 1.7 | 0.7, cards 0.2 |
| a wood: inside, its edge, 300 m up | 3.3, –, 2 | 2, 1, 0.4 |
| water, with the shore in it | –, 2 more | 0, 0.6 |

  Half of what a wood costs inside are its shadows while the eye or the sun moves; a larger `spacing` lowers it.

## 9. What to know
- **Cells are 0.5 m to 40 m from the eye**, twice as large each time the distance doubles, to 10 km: a rut is there near the eye and only painted far off. What is finer than a cell is not drawn, but `height` has it: keep what a wheel should feel over a metre wide.
- **One eye**: all follow one viewpoint. Two players in one picture need two of each.
- **The ground or a wood is missing**: its `follow(view)` is not called, or `cover` is 0. **A line or a step around a plot**: its mesh has other corners than `plot.border`. **A thing hangs over it or sinks far away**: the drawn ground is coarser there; `heightAt` in a shader stands on what is drawn.
- **A wheel falls through a bridge**: it asks `height`, not `floor`, or its `y` is more than half a metre under the deck. **A bridge is not there to be seen**: neither a `Nature` nor `new Roads(app, ground)`.
- Places are exact on the card within 100 km from zero; the land itself has no end.
- `close()` takes any of them away before the app closes.

## 10. A ground of your own in it
A town, an airfield, a quarry, a race track of a file, a house with a cellar: a **`Plot`** is a piece of the land that you draw. Inside of it the ground is not drawn and nothing grows; a road may run in.
```scala
val apron = Plot.rectangle(-60, 200, 60, 320)                                                // as high as the land is there
val quarry = new Plot(outline, height = (x, z) => 20 - 0.3 * Math.max(0, 80 - Math.hypot(x - 300, z)))   // of a height of its own, for all who ask
val site = hills.withPlots(apron, quarry)
```
```scala signatures
new Plot(outline: Array[Pga3dPoint], holes: ArraySeq[Array[Pga3dPoint]] = ArraySeq.empty, height: ((Double, Double) => Double) | Null = null, step: Double = 1)   // holes: land again, as in a race track
Plot.rectangle(x, z, toX, toZ, height = null, step = 1): Plot
plot.border: ArraySeq[Array[Pga3dPoint]]        // the corners of your mesh along it: x and z, `step` metres apart at most
plot.fromBorder(x, z, within = Double.PositiveInfinity): Double   // metres, below zero inside; with `within` quick for a border of any length
land.heightAround(x, z): Double                 // as if there were no plot
```
- **Your mesh begins at `land.heightAround` in each corner of `plot.border`**, straight between them, and has a side that goes 0.5 m down. Then nothing is seen between it and the land, from 2 m to 5 km. With other corners there is a step as high as the two chords are apart, some centimetres at 5 m. Kerbs and walls stand on that as you like.
- `step` is to be that of your cells. With cells coarser than 5 m or on sharp hills take the heights inside a bit from the land, or a wheel by `land.height` is not where your mesh is.
- `land.height`, `surface`, `floor`, `at` and `hit` give the `height` of the plot inside of it, the land's without one. Give it the same function that your mesh is made of. `at` says `fromPlot`, metres to the border up to 12, for things that you scatter.
- **A long road of your own** is one plot with one hole: its outer side is the `outline`, the inner one stands in `holes`. 8 km of it are asked about as quickly as a town, and hairpins are seen without a break from 5 km.
- **Meshes that touch are of one plot.** The land's look is asked for up to the border of each.
- Until your mesh is loaded there is a hole. The sea lies over a plot that is lower than it.

**A soft border**: a material of yours has the look of the land at a place, and goes over from it to its own. `at.uv.x` is here metres from the border, baked into the mesh by `fromBorder`:
```scala
final case class YardOwn(ground: GpuAddress[GroundPaint], pad: Pad[8] = Pad()) derives GpuStruct

val yard: MaterialType[YardOwn] = MaterialType("yard", """
  Surface surface(SurfacePoint at, MaterialRow row, YardOwn own) {
    Surface land = groundSurface(at, row, own.ground.at[0]);
    return groundMixed(land, standardSurface(at, row), smoothstep(0.0, 6.0, at.uv.x));
  }""", surfaceUses = ArraySeq(NatureGlsl.paint))((_, _) => YardOwn(GpuAddress(0)))
```
```scala
app.scene.change(model.parameters("yard", yard), YardOwn(ground.paint))   // once, `nature.ground`
```
- It works on any mesh, a lawn or a verge far inside too: `groundSurface` goes by x and z alone, so kind, colour and slope are those that the land would have there, whatever the mesh is. It costs what the ground does, on every pixel of that material; it is not in a branch, for it needs derivatives.
- Grass ends at the border, at its full height within 20 cm.

**The price** on a strong card, 2560 × 1440, a plot of 500 m and one of 250 m with their streets, houses and soft borders: 0.1 ms more than the land alone where all of them are seen from above, 0.1 ms less from the ground, for what is left out is not painted. A land without a plot costs what it did.
