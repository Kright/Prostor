# prostor-region

A piece of land with all that stands on it, as plain values in metres: houses with heights and roofs, streets, water, parks, trees, and the ground under them; and what follows from these without a card: bodies of houses, the ground cut into kinds, bridges, paint, and floors and walls for physics.
It may be invented, a survey, or a real place, which `prostor-osm` reads from a map. No Vulkan, no window: [`prostor-scenery`](../scenery/README.md) draws it. How it is made: `DESIGN.md`, for who changes this module. **Experimental**: its calls may still change.

```scala
def hills(at: GroundPoint): Double = 6 + 0.02 * Math.max(-at.z, 0)
val quay = GroundLine.curved(ArraySeq(GroundPoint(-200, 0), GroundPoint(0, 10), GroundPoint(200, 0)))
val lane = GroundLine.of(GroundPoint(0, 10), GroundPoint(0, -200))
val harbour = Region.of("harbour",
  streets = ArraySeq(Street.of(quay, StreetKind.Secondary), Street.of(lane, width = 5, name = "Mill Lane")),
  buildings = ArraySeq(Building.of(GroundShape.rectangle(10, -40, 24, -30), levels = 2, roof = RoofShape.Gabled), Building.of(GroundShape.rectangle(10, -70, 30, -58), height = 14, kind = BuildingKind.Church)),
  areas = ArraySeq(RegionArea.of(GroundShape.rectangle(-100, -300, -10, -100), AreaKind.Farmland)),
  waters = ArraySeq(RegionWater.of(GroundShape.rectangle(-500, 20, 500, 500), WaterKind.Sea)),
  ground = hills)
```
**x is east, z is south, y is up**, as `prostor-sky` has them, metres from the middle of the region; y is over the sea.

## A region out of lists
All lists have a default, none. `sbt harbour` is a village in 100 lines of them, [`Harbour.scala`](../examples/small/src/main/scala/me/kright/prostor/examples/Harbour.scala); a yard is this with one house.
```scala signatures
Region.of(name, …): Region                                // by name: streets, buildings, areas, waters, rows, rails, spots; ground, heights; middle, on the Earth
Street.of(line, kind = StreetKind.Residential, width = 0, isOneWay = false, bridge = null, name = "", id = -1): Street
Building.of(shape, height = Double.NaN, levels = Double.NaN, kind = BuildingKind.House, roof = null, roofHeight = Double.NaN, …): Building
RegionArea.of(shape, kind, surface = null, id = -1): RegionArea
RegionWater.of(shape, kind = WaterKind.Lake, id = -1): RegionWater
RegionWater.along(line, kind = WaterKind.River, width = 0, id = -1): RegionWater
RegionRow.of(line, kind, height = Double.NaN, material = null, id = -1): RegionRow
RegionSpot.of(place, kind, heading = Double.NaN): RegionSpot
Rail.of(line, kind, bridge = null, id = -1): Rail
GroundLine.of(points); GroundLine.curved(points, step = 6)
GroundShape.of(corners); GroundShape.rectangle(west, north, east, south); GroundShape.along(way, middle, length, width)
```
- **What is not told is as usual**: of a house one of `height` and `levels` is enough, or none; a street has the width, lanes and pavements of its kind. All else is a field: `Building.of(…).copy(colour = red)`.
- **An `id` follows from the place**, so the same list looks the same each time, and a house that is moved gets another face. Give it an `id` of yours to keep that.
- **Streets meet** where they share a point, where they cross, and where one ends within 5 cm of another; over a bridge or in a tunnel they do not. A crossing or a light, a `RegionSpot`, belongs on a line of a street.
- **A `bridge`** is a street of its own between two others that end where it begins; its height is reckoned.
- **`ground`** is your land, asked each 5 m, 10 m from 3 km on. **Waters are let into it**: a sea lies at 0, a lake 1 m under the lowest ground in it, a river 1 m under the ground along it, falling. So let a shore rise over 0 by a metre or two, or there is no quay but a beach. `heights` are for who has all three, bed, land and water; then `ground` is not asked.
- **It is as large as what is in it**, in cells of 500 m: one that goes a metre over a border brings a row of cells more, and a river along a line ends half its width beyond the last point. What is a sea on the border goes on to the horizon in `prostor-scenery`, so draw it to the border.
- **The key** is the name and a hash of all lists and of the ground: nothing old comes out of a cache. A square kilometre takes half a second to two, before the first frame, and all cells are held.
- **In an `object` let it be a `lazy val`**: `ground` is asked on several threads, and these wait for ever for an `object` that waits for them.
- **Mistakes are told by name**, as an `IllegalArgumentException`: an outline that crosses itself, two houses in one place that are not parts of one `whole`, one `id` twice, a street of one point, a place in degrees.

**Another region out of one that is there**, one of a map too. Houses in degrees come to the ground by `new GeoFrame(region.middle)`.
```scala
val district = GroundShape.rectangle(0, -100, 60, 0)
val own = ArraySeq(Building.of(GroundShape.rectangle(12, -50, 40, -20), height = 20, roof = RoofShape.Flat))
val rebuilt = harbour.withBuildings("plan 3", own, within = district)
val white = rebuilt.changed("white 1")(cell => cell.copy(buildings = cell.buildings.map(_.copy(colour = LinearColor.white))))
```
- **`withBuildings`**: houses of the region whose foot is `within` go, and those in the way of a new one, with their trees; cells beside know of the new ones. Without `within` only those in the way go.
- **`changed`** is for what a cell can answer alone. **Its key has to be another when the function is**: nobody can see that, and far forms of the old one come out of the cache.

## A cell alone
Who needs no `Region` makes a `RegionCell` of the full values, and gives what `Region.of` would find: nodes, footprints.
```scala
val heights = RegionHeights.level(0)
val quay = new GroundLine(FlatArray(GroundPoint(-100, 50), GroundPoint(600, 50)))
val house = Building(id = 1, whole = 1, GroundShape.rectangle(20, 70, 40, 82), foot = GroundPoint(30, 76), BuildingKind.House, height = 9, levels = 2, roof = RoofShape.Gabled, roofHeight = 3)
val cell = RegionCell(
  square = RegionCell.at(GroundPoint(0, 0)),                                // that from 0, 0 to 500, 500
  heights,
  buildings = ArraySeq(house),
  streets = ArraySeq(Street(id = 2, quay, nodes = Array(1, 2), StreetKind.Secondary, width = 8, lanes = 2)),
  footprints = ArraySeq(house.shape))
```

## Cells
```scala signatures
region.cells: CellRange                                   // cells.cells: the nearest to the middle first
region.cell(at): RegionCell                               // on any thread; slow, so hold it
region.hasCells(within): Boolean                          // whether any lies in a square of any side
region.isOpenSea(within): Boolean                         // nothing else is in a square of any side: no need to ask for it
region.groundMap(square, along): GroundMap                // 4 km from above, by up to 1024 points along a side: for who sees so many cells that he cannot read them
region.overview(of): RegionOverview | Null                // what lies around the region; null where nothing is known
region.heights: RegionHeights
region.middle: GeoPoint | Null                            // on the Earth, for the customs of lands and the sun
region.key: String                                        // for a cache of what is made of it
region.stand(house): Placement                            // brings what is counted from the foot of a house to its place
region.changed(key)(change): Region
region.withBuildings(key, buildings, within = null): Region
region.attribution: String                                // to stand in the picture, if there is one
RegionCell.at(place): WorldCell
cell.contains(place): Boolean
```
- **A `Region` is cells of 500 m**, the unit of all work, each with its own `heights` and `decks`, so whoever has a cell needs nothing else. Over your own data implement `key`, `cells`, `cell`, `heights`, `middle` and `attribution`; for one cell or a few you need none.
- **A large region seen from afar** is asked by `groundMap`: a point has the number of a `RegionGroundKind`, or `GroundMap.roof` or `wideRoof`, or `unknown` beyond the region. By itself it is made out of 64 cells, a second or so of a core each time, so whoever has many cells keeps it: `OsmRegion` does.
- **What stands somewhere is in one cell**: a house by the middle of all of it, a tree by its place. **What lies wide is cut** at the border: areas, water, walls.
- **Streets and rails go on beyond the border**, by whole pieces, `RegionCell.margin`, 64 m, at least, the same to the bit in both cells. Make their surface with that margin, then cut it at the border: both sides get the same vertices. A thing along a street, a lamp or a car, belongs to the cell that `contains` its place.
- **`footprints`** are outlines of all houses of the cell and in the margin around it: pavements reach up to them, and `housesBeside` are those that stand in other cells. Without them the ground is laid as if no house stood on it.

## What stands and lies there
`buildings`, `streets`, `rails`, `areas`, `waters`, `rows`, `spots`. Each has an `id`, a `Long` of its own, from which follows all that is drawn by lot: keep it, and the town stays the same. **Most fields have a default**: null among them, 0 or an empty name mean that nobody knows, and who draws has a guess. `tags` may hold whatever else the source tells, for a program; nothing here reads them.
- **`Building`**: `shape`, `minHeight`, `eaves`, `height`, over the ground at `foot`, which parts of one house share, as their `whole`; `levels`; `roof`, `roofHeight`, `roofFall`, where its slope goes down; `roofMaterial`; `colour`, `roofColour`, `material`; `role`, a fort, a palace, garages; `yearBuilt`, `name`. `isRoofGuessed` and its like say that a roof may be changed for one that looks better in a row. A `Monument`, an obelisk, a column or a statue on its foot, has no `levels`: draw it of stone, not as a house.
- **`Street`**: `line`, `kind`, `width` from kerb to kerb, `lanes`, `sidewalk`, the sides where pavement belongs to it, `surface`, `layer`; `speedLimit`, `access`, `hasLaneMarks`: where it is null a residential street of one lane each way has no line, and cars stand along it; `parkingLeft` and `parkingRight`, whose cars move the lanes and their lines aside; `isRoundabout`, for a part of a ring, whose lanes are painted past the streets that come to it and where one goes first, `crossing`, `bridge`, how it is built. **Two meet where their `nodes` have one in common**, at the same place, and a `RegionSpot` whose `id` is among them stands there. A pavement or a crossing may be a street of its own, of the kinds `Sidewalk` and `Crossing`.
- **`RegionArea`**: the largest first, each lies on those before it. **`RegionWater`**: its level is `heights.water(x, z)`; `isFountain` for a basin where water leaps.
- **`RegionRow`**: a wall, a hedge, trees along a line, whole as told: where a street goes through is found by who draws it. **`RegionSpot`**: a thing at a point.
- **Customs of lands** give what one does not know: `RoofCustom.at(place)`, usual roofs and storeys, and `PaintCustom.at(place)`, by coarse boxes of degrees: at a border of two lands look twice.

**Shapes**: `GroundShape` and `GroundLine` are flat arrays of `GroundPoint`, x and z. An outline goes counterclockwise as seen from above, holes clockwise, no ring repeats its first point. `toJts` and `GroundShape.of(geometry)` lead to [JTS](https://github.com/locationtech/jts) and back, whose y is our z.

**Degrees** become metres by a frame, one plane for all of a region: 10 km from its middle a place lies 4 mm too near, at 25 km 7 cm.
```scala signatures
GeoPoint.ofDegrees(latitude, longitude): GeoPoint         // in it radians
new GeoFrame(middle)
frame.toGround(point): GroundPoint
frame.toEarth(point): GeoPoint
```

## Heights
```scala signatures
heights.bed(x, z): Double                                 // the ground with the beds of rivers and lakes in it
heights.land(x, z): Double                                // without them: a quay stands on it up to its edge
heights.water(x, z): Double                               // the level of the water nearest to it, never over dry ground
heights.seen(x, z): Double                                // from above: the water where there is some, else `land`
heights.waterLevel: Double                                // one for all, the lowest; minus infinity without water
RegionHeights.level(height, waterLevel = Double.NegativeInfinity): RegionHeights     // a plain
RegionHeights.of(cells, terrain, waters): GridHeights     // from what satellites measured, roofs and trees among it
RegionHeights.bare(cells, ground, waters): GridHeights    // your own ground, exact, with waters let into it
new HeightsMaker(cells, terrain, waters, step, …)            // the same in parts: `part(GridPart)`, for a region too large for one grid
heights.coarser(step): RegionHeights                      // for who looks from afar at a large region: not all of it is read
new GridHeights(beds, waters, waterLevel)                 // two of `HeightMap`
```
**What stands, stands on `land`; `bed` is what one sees through the water.** There is no plain "height", for by a river the two are 4 m apart. Any function may be heights: implement the trait. `RegionHeights.of` takes away what is narrower than a block of houses, cuts beds and finds a level for each water.
For `prostor-nature`: `Land(heights.bed, water = heights.waterLevel)`. By a river that falls one level is not enough: draw `waters` at theirs.

## Bodies of houses
**One house in two materials**, counted from its foot, at any place: `HouseBody.of(house).model(walls, roof)`, 1 m of uv to a metre. In a region `region.stand(house)` is its place. With windows it is `HouseModel` of `prostor-scenery`.
```scala
def body(house: Building): HouseBody = {
  val outline = HouseOutline.simplified(house.shape, tolerance = 0.15)
  HouseBody.of(outline, HouseRoof(house.roof, rise = house.roofHeight, house.roofFall, overhang = 0.4), bottom = house.minHeight, eaves = house.eaves)
}
```
```scala signatures
HouseRoof(shape, rise, fall, overhang = 0, parapet = 0)
HouseBody.of(house, below): HouseBody                     // its walls go so many metres down into a slope, half a metre if not told
HouseBody.of(shape, roof, bottom, eaves, isShared = _ => false, hasFloor = false): HouseBody
body.model(walls, roof)
HouseOutline.simplified(shape, tolerance): GroundShape
HouseOutline.moved(shape, by): GroundShape | Null         // each edge outwards by its own metres
HouseRow.of(shape, front, depth = 24): ArraySeq[GroundShape]
StraightSkeleton.faces(rings, stages = ArraySeq(SkeletonStage.whole)): ArraySeq[SkeletonFace] | Null
```
A roof of any `RoofShape` over any outline, with holes and wings too. `faces` are flat, each with its `side` (`Wall`, `Gable`, `Roof`, `Eaves`, ...), its `edge` of the outline, `corners` counterclockwise from outside, y over the foot of the house, and `triangles`. Colours, windows and a mesh are yours, or those of `prostor-scenery`.
- **Every outline gives a closed body.** A pyramid or a dome whose middle does not see all of the outline is hipped or vaulted instead; what cannot be made is flat, and the `roof` of the body says so.
- **`isShared`** tells the edges where a neighbour stands: no eaves there, and a gable. On a slope begin the walls lower, by `bottom` under 0.
- **Simplify first**: a drawn outline has a corner wherever a neighbour begins, and each makes a face more.
- **`HouseRow`** cuts one outline that is a whole block into houses side by side, each `front(i)` metres wide.

## The ground in pieces
```scala
val decks = BridgeDecks.of(cells, heights)                                  // once, for all cells of a region together
val cell = cells(0).copy(decks = decks)

val bridgesHere = BridgeDeck.of(cell)
val ground = GroundPlan.of(cell, decks = bridgesHere)                       // carriageways, pavements, squares, green, water: each place once
for (t <- 0 until ground.pieces.triangles; region = ground.pieces.regions(t)) draw(t, ground.uses(region), ground.surfaces(region))
for (deck <- bridgesHere; over = GroundPlan.of(deck, isCoarse = false)) drawBridge(over, deck.height, deck.soffit)
for (mark <- RoadMarks.of(cell, cell.streets, PaintCustom(isLeftHand = false, hasYellow = false))) paint(mark.a, mark.b, mark.c, mark.d)
```
```scala signatures
BridgeDecks.of(cells, heights): BridgeDecks
BridgeDeck.of(cell): ArraySeq[BridgeDeck]
GroundPlan.of(cell, isCoarse = false, decks = ArraySeq.empty): GroundPlan
RoadMarks.of(cell, streets, custom): ArraySeq[RoadMark]
GroundPartition.of(square, borders, spots = ArraySeq.empty, isBent = (_, _) => false): GroundPartition
```
- **`GroundPlan`** is the ground of a cell as triangles that cover it once: neighbours share their vertices, `pieces.across` tells who lies beside whom, so a kerb or a quay is an edge between two `uses`. Cells side by side fit to the vertex, if both are coarse or both are not. It is flat: heights are yours to give, `heights.land` for the ground.
- **Price**: a cell of an old town, 25 000 to 50 000 triangles once it has kerbs, takes some tenths of a second of one core, `isCoarse` a tenth of that. `failed` counts steps that JTS could not do; the cell is there all the same, simpler at that place.
- **A pavement** comes from `sidewalk`, or from a street of the kind `Sidewalk`, never from both, and reaches up to houses that stand near.
- **Bridges**: a `Street` or a `Rail` with `isBridge` has no height, for hardly any source tells it. `BridgeDecks` reckons all of them: from the ground at their ends, 5 m free over a street, 6 m over rails and wide water, as far as a slope of 7 % for cars, 4 % for rails allows; where the ground leaves no room they stay lower. A cell without `decks` has no bridges at all: their streets are not on the ground either. **`BridgeDeck`** is what lies side by side on one of them.
- **`RoadMarks`**: lines between lanes where `Street.hasMarkedLanes`, and cars keep to the same lanes; whole for 14 m before a junction and none in it, stop lines, zebras by `crossing`. No arrows, no bus lanes.
- **`GroundPartition`** does the same for any lines of yours, however they cross; what a piece is you ask at its `samples`.

## The ground for physics
```scala
val ground = new RegionGround(region, executor)
ground.await(0, 0, radius = 200)                                            // before anybody stands on it

val under = new RegionPoint                                                 // one for all wheels of a thread
ground.floorAt(wheel.x, wheel.y, wheel.z, under)                            // the street, the kerb, the bridge or the field under it
val gap = wheel.y - under.height
val free = ground.push(car, radius = 0.95)                                  // out of houses, rails of bridges, posts; `car` itself if nothing is there
val far = ground.hit(eye, way, within = 100)                                // a shot, a camera that shall not go through a wall
```
```scala signatures
new RegionGround(region, executor, solids = _ => ArraySeq.empty, beyond = null, mostCells = 64)
ground.floor(x, y, z): Double                             // under somebody at y: the highest that is not over y + 0.5
ground.floorAt(x, y, z, to): Unit                         // height, normal, kind, metres of water, whether it is a bridge
ground.push(place, radius = 0.3): Pga3dPoint
ground.hit(from, way, within): Double                     // metres; infinity for nothing
ground.walls(x, z, radius): ArraySeq[RegionWall]          // upright faces, for the shapes of a physics engine
ground.buildingAt(place): Building | Null                 // on its wall, on its roof or in it: for a click
ground.isKnown(x, z, radius): Boolean
ground.await(x, z, radius): Unit
RegionSolid(foot, radius, height)                         // round and upright: a trunk, a post
```
- **It is what is drawn from near**, from the same triangles: kerbs of 12 cm, quays, ramps, stairs, two storeys of a junction. Only the sleepers of a track, 3 cm, are not in it. Any thread asks, and nothing is allocated but the point that `push` gives back.
- **A cell is read when somebody asks for a place in it**, some tenths of a second to a second of a core on `executor`. Until then the bare land answers, **without bridges, kerbs and walls: who is on a bridge falls**. So `await` at the start and after a jump, and hold a car while `isKnown(x, z, radius)` is false, with as many metres as it goes in some two seconds; that question begins to read, too. Without an executor who asks waits.
- **`y` tells which storey**: that of the feet, or of the lowest point of a wheel. Ask with it from high above and you stand on the bridge.
- **In water** the floor is the bed, and `water` is over it.
- **`push` is level**, for a round thing; for a car ask at its nose and at its tail. What ends below the feet or begins 1 m over them is in nobody's way. A step longer than `radius` may come through a wall: 0.95 m at 240 Hz is 800 km/h.
- **`hit` knows no roofs**, and asks for no cell: where none was read there is bare land.
- **Price**: 0.2 to 0.3 µs a floor, 0.1 to 0.2 a push, 4 a hit within 100 m, 3 for `buildingAt`: four wheels of 36 cars at 1000 Hz are 3 % of a core. 2 MB a cell in a dense town; over `mostCells` those go that nobody has asked for during some seconds.
- **A wall or a fence is open where a street or a path crosses it**, here and in the picture alike. It stays closed at the end of a street that goes no further, before a tunnel and under a bridge that is higher than it. Where a house stands over a street that is not told as a passage, its walls are still across it.

A car that drives on it: [`Drive.scala`](../examples/small/src/main/scala/me/kright/prostor/examples/Drive.scala), `sbt "drive prague"`. In a `Scenery` it is `scenery.ground`, with its trunks and posts.

## The ground as a model
**Streets without our shaders**: a toy town, a file to export, the meshes of a physics engine.
```scala
val surface = RegionSurface.of(harbour.cell(RegionCell.at(GroundPoint(-10, 10))))
val model = surface.model(cover => toy(cover), water = sea)      // counted from `surface.place`
```
```scala signatures
RegionSurface.of(cell): RegionSurface
RegionSurface.of(cell, custom, isNear): RegionSurface     // `isNear` = false: without kerbs and paint
surface.place: Placement
surface.model(cover, water): Model                       // `water` is one material for all of it
surface.ground; surface.water; surface.bridges; surface.paint; surface.rails       // the same as `Sheet`s, for who makes meshes of their own
```
- **Each `GroundCover`**, asphalt, setts, lawn, sand and so on, is a part in the material that `cover` gives it; uv are metres of the world, so a texture goes on from cell to cell.
- **Paint and rails lie on the street, at its height**: give their materials `MaterialState.Marking(2)` and `MaterialState.Marking(3)`, or they flicker.
- A cell takes some tenths of a second, on any thread.

## The land around
`RegionOverview` is what lies around a region, for who sees it from afar: `areas`, the later over the earlier, `waters`, `roads` from motorways to secondary ones, `rivers` too narrow for `waters`, and `heights`, which on the border are those of the region. `homes` says how the built-up ground is built. Scatter plain bodies by it on what `isBuiltUp`; if `isBareTown`, on ground without an area as well.
```scala signatures
homes.perHectare(x, z): Double                            // 1 is a village, 10 a dense quarter of small houses
homes.height(x, z): Double                                // of the most of them, metres
```
