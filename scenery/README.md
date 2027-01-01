# prostor-scenery

Draws a piece of land with all that stands and moves on it: streets with their kerbs and paint, bridges, water, houses with roofs and windows, trees, lamps, cars, trams, boats and people, by day and by night, and the land around it to the horizon.
What is drawn is a `Region` of [`prostor-region`](../region/README.md), plain values, from a yard to an island of 220 × 130 km; [`prostor-osm`](../osm/README.md) makes one of any place of the Earth. Hills, grass and woods without a town are [`prostor-nature`](../nature/README.md). How it is made: `DESIGN.md`. **Experimental**: its calls may still change. Not right yet: a ring of a large town may jam for good, and a car waits for ever behind what stands in its lane when none beside is free.

```scala
@main def fly(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val region = OsmRegion.open(Place.read(own.headOption.getOrElse("prague")), UserFolders.ofEngine.cache.resolve("osm"), told = println(_))
  Using.resource(Scenery.app("Fly", 1280, 720, run))(app => playRegion(app, region, SceneryLayer.usual(region)))
}

def playRegion(app: ProstorApp, region: Region, layers: ArraySeq[SceneryLayer], sight: GroundPoint = GroundPoint(0, 0)): Unit = {
  val scenery = new Scenery(app, region, layers)
  val ground = scenery.land.height(sight.x, sight.z)
  val camera = new FlyingCamera(Pga3dPoint(sight.x, ground + 150, sight.z + 600), speed = 60)      // south of what is to be seen
  camera.lookAt(Pga3dPoint(sight.x, ground, sight.z))
  val eye = new AppEye(app)
  while (app.nextFrame()) {
    eye.follow()
    camera.fly(app.input, app.dt)
    val view = app.look(camera.pose)
    scenery.follow(view)
    if (!scenery.isReady) app.text.line(f"${100 * scenery.share}%.0f %%", y = 0.93)
    app.draw(view)
  }
}
```
All of it is [`Fly.scala`](../examples/small/src/main/scala/me/kright/prostor/examples/Fly.scala), `sbt "fly 50.0865,14.4114"`. x is east, z is south, y is up over the sea, metres from the middle of the region.

## Calls
```scala signatures
Scenery.app(title, width, height, run = null, environment = ClearNoon(), panels = false, inspector = false, types = Scenery.types)
new Scenery(app, region)                                  // with the usual layers
new Scenery(app, region, layers)
scenery.follow(viewpoint)                                 // once a frame, before the draw
scenery.hour = 12.0                                       // of the sun, 0 to 24: by it people go to bed and their windows go out. That it is dark the sky of the app tells; lamps know the sun of an `EarthSky`, and go by this hour under another
scenery.isReady; scenery.share                            // whether all was there once, and how much is, 0 to 1: for a loading screen
scenery.isSettled                                         // nothing more is to come for where the eye is now
scenery.madeTo                                            // metres to which it is there: 0 until all to the horizon is, coarse as it may be, then infinite
scenery.land                                              // `land.height(x, z)`: the ground, or the water over it, to the horizon; without bridges and kerbs
scenery.reach                                             // how far cells are in their finer forms; another may be put there between two frames
SceneryReach(near = 500, middle = 2500, far = 7000)       // metres to which cells of 500 m are in each form; beyond that they are drawn by squares of 2, 4 … 32 km
scenery.ground                                            // the `RegionGround` of it, for physics: floors, walls, trunks, posts and parked cars; any thread
scenery.traffic                                           // null without its layer; `isBusy` = false stops it
scenery.homes                                             // how much of a town it is, for the light over it by night
scenery.onFailure(take)                                   // gets a `ModelException`, else `follow` throws it
scenery.isAttributionDrawn = true                         // false: the program shows `region.attribution`
scenery.close()                                           // before the app; else it is closed with it
```
- **The app** knows the materials, gives the scenery six tenths of the card and begins with less on a weak one. Who wants more of a `ProstorApp` makes it with `types = Scenery.types, sceneLimits = Scenery.limits, startWith = Scenery.settings`.
- **One flies at once**: first all comes to the horizon in squares of 32 km, then each square gives way to its four quarters, the nearest first, down to the cells around the eye. So the size of the region does not count, only what is seen. The first look at a place takes half a minute and more, later ones some seconds, for what is seen from afar is kept in the cache of the app.
- **`scenery.isReady`** is all in some form and all around the eye in its finest. Who does not wait for that begins at `scenery.madeTo > 0`.
- **`viewpoint.copy(forecast = velocity)`** makes what lies ahead come first.
- **The line of who made the map** is drawn in the corner by itself. The licence of OpenStreetMap asks for it: who turns it off shows it elsewhere.
- **It stands in `app.world`** ([`docs/worlds.md`](../docs/worlds.md)) beside the parts of the program, and `scenery.follow` is `app.world.follow` too. Two regions may be drawn at once.
- **What fails** is told once to `onFailure`, and the cell is drawn without that layer; take it before the first `follow`. Another region or another list of layers is another `Scenery`: make it, then close the old one, and there is no gap.
- **A place that no map has** is `Region.of` with lists of streets, houses and water, `sbt harbour`; a map with houses of the program's own in a part of it is `region.withBuildings`, `sbt quarter`: [`region/README.md`](../region/README.md#a-region-out-of-lists).
- **Not built**: a region in a hole of a land of `prostor-nature`. **The Earth does not bend**: a mountain 100 km off is seen to its foot, though 800 m of it should be hidden.

## A game in it
```scala
val ground = scenery.ground
ground.floorAt(wheel.x, wheel.y, wheel.z, under)                            // the street, the kerb or the bridge under it
val free = ground.push(car.pose.origin, radius = 0.95)                      // out of houses, rails, posts and trunks

val traffic = scenery.traffic
if (traffic != null) {
  traffic.obstacle(car, velocity, length = 4.2, width = 1.8)                // the others brake for it, in each frame
  for (other <- traffic.near(car.pose.origin, radius = 3) if touches(other) && traffic.take(other)) wrecks += app.load(other.model, other.place)
}
```
```scala signatures
traffic.near(place, radius): ArraySeq[TrafficCar]         // number, life, place, velocity, length, width, model
traffic.obstacle(place, velocity, length = 4.5, width = 1.8): Unit
traffic.take(car): Boolean                                // it is yours from now on, and another one comes elsewhere; false if it has gone already
```
- **The ground** is told in [`region/README.md`](../region/README.md#the-ground-for-physics): `ground.await(x, z, radius)` before anybody stands on it, `isKnown` before he comes into another cell.
- **Who is taken is drawn no more**: load its `model` at its `place`, whose scale is its colour. Two that have the same `number` and `life` are the same car.
- **An obstacle holds for one frame**: tell it before each `scenery.follow`, those that stand too. Cars brake for it as for one another, and go round one that stands or is slow, if a lane is beside theirs and free; where none is they wait behind it for ever. Trams brake, people stop, trains and boats do not.
- **`near` has cars alone**, with buses and lorries, as they are shown in this frame, those that reach into the radius; no trams, no trains, nobody on foot, nor parked cars, which are solids of the ground.
- **The program that does all this**: [`Drive.scala`](../examples/small/src/main/scala/me/kright/prostor/examples/Drive.scala), `sbt "drive prague"`, a box on four springs in the streets.
- **A house chosen with the mouse** is `ground.buildingAt(hit.place)` of what `app.pick` gives; `region.stand(house)` is where a `HouseBody.of(house).model(…)` of it stands, to mark it.

## A sky for it
Any sky goes with it. `ScenerySky` is that of the place by its hour, with the light of the town in its haze at night, a haze that hides what is not there yet, and clouds:
```scala
val sky = new ScenerySky(region.middle, startHour = 21.5)
Using.resource(Scenery.app("Night", 1280, 720, environment = sky.environment)) { app =>
  val scenery = new Scenery(app, region)
  val eye = new AppEye(app)
  while (app.nextFrame()) {
    sky.follow(eye, scenery)                                              // in place of `eye.follow()`: by night lamps stay orange; before the scenery, which gets the hour from it
    val view = app.look(Placement.looking(Pga3dPoint(0, 60, 200), Pga3dPoint(0, 20, 0)).pose)
    scenery.follow(view)
    app.draw(view)
  }
}
```
```scala signatures
new ScenerySky(startPlace, startHour = 12, dayOfYear = 172, cloudCover = 0.12, startVisibility = 50_000)
sky.hour; sky.day; sky.place; sky.cover; sky.visibility   // all may be put between two frames
sky.night; sky.earth; sky.clock                           // 0 by day, 1 at night; the `EarthSky` under it; `clock.pace` lets the hours go
sky.follow(scenery, dt)                                   // for who sets the eye by himself, by `sky.light` and `sky.eye(usual)`
```

## Layers
What is drawn is a list of layers. What is not in the list is neither made nor paid for.
```scala signatures
SceneryLayer.usual(region)
new GroundLayer(region)                                   // ground, streets, bridges, water
new HouseLayer
new HouseLayer(name)(look)                                // `look(house, usual)`: a `HouseLook` for each house; another name for another look
new GreenLayer(region)                                    // trees, lamps, benches, cars and trains that stand
new TrafficLayer(region)                                  // who drives, sails and walks, around the eye
```
**Another look of the houses**, `sbt "looks prague brick"` and `sbt "looks prague heights"`, [`Looks.scala`](../examples/small/src/main/scala/me/kright/prostor/examples/Looks.scala):
```scala
def ofBrick(region: Region): ArraySeq[SceneryLayer] =
  ArraySeq(new GroundLayer(region), new HouseLayer("brick 1")((house, usual) => usual.copy(style = HouseStyle.Brick, wall = LinearColor(0.3, 0.09, 0.05))), new GreenLayer(region))

def byHeight(region: Region): ArraySeq[SceneryLayer] =
  ArraySeq(new GroundLayer(region), new HouseLayer("heights 1")((house, _) => HouseLook.plain(colorOf(house))))      // another name for other colours: far houses are kept on the disk by it
```
The look is asked on many threads and has to be the same each time: by `house.id`, by its `tags`, by a table of the program that does not change. A house that is a part of another has the id of that one in `whole`.

**A layer of one's own** tells what stands in a cell of 500 m, in three forms, and what of it is seen beyond 7 km, if anything is:
```scala signatures
layer.key                                                 // its name, settings and version: raise it when `things` makes others, or the old ones go on being seen from afar
layer.materials                                           // types of its own: the app gets `types = Scenery.types ++ …`, else a `Scenery` refuses it
layer.things(cell, detail): ArraySeq[PartThing]           // `CellDetail`: Near, Middle, Far; a pure function, on many threads
layer.life(app, region): SceneryLife | Null               // what of it moves or shines
layer.wide(square): ArraySeq[PartThing]                   // a `WideSquare` of 2 to 32 km, or one beside the region; nothing if it is not written
square.map; square.height(x, z); square.cells             // what is there by points, how high it is, and the cells of the region in it
layer.solids(cell): ArraySeq[RegionSolid]                 // what nobody goes through, for `scenery.ground`; a pure function too
life.arrived(cell, nodes)                                 // a form of a cell stands in the scene
life.left(cell)
life.follow(view, dt, hour)                               // once a frame
```
- **To copy**: [`WindTurbineLayer`](../examples/small/src/main/scala/me/kright/prostor/examples/WindTurbineLayer.scala), `sbt "turbines rothenburg"`: a mast in each large field, whose rotor turns, 70 lines. Then `SceneryLayer.usual(region) :+ new WindTurbineLayer`.
- **What is made for one cell** is a `PartModel` placed at the middle of the cell at height 0; **what repeats** is a `PartFile` of one `ModelSource`, on the card once.
- **Beyond `reach.far` a cell is not asked**: its square is told once, `layer.wide(square)`. Do not go over `square.cells` of a wide one to read each, 32 km have 4096: only what a wide square needs, by `region.groundMap` or a table of one's own.
- **From afar all is `PartModel`**, for all layers of a cell are joined into one and kept on the disk; a `PartFile` is refused. An address on the card is told to the nodes by the life, never put into a model.
- **Heights** are `cell.heights.land(x, z)` for what stands, `bed` for what lies under water.

## One house
With its windows, roof and chimneys, in any scene and on any ground, a land of `nature` too. The app needs `types = HouseLayer.types` and nothing else of this module.
```scala
val lamps = new HouseLamps(app)
val house = Building.of(GroundShape.rectangle(0, 0, 14, 9), levels = 2, roof = RoofShape.Gabled)
val built = app.build("house", Placement.at(x, land.height(x, z), z, yaw))(HouseModel.of(house, below = 3))
lamps.light(built)
while (app.nextFrame()) {
  val view = app.look(Placement.looking(Pga3dPoint(x, 40, z + 60), Pga3dPoint(x, 5, z)).pose)
  lamps.follow(view, app.dt, hour = 22)
  app.draw(view)
}
```
```scala signatures
HouseModel.of(house, below = 0.5, street = null, place = null, detail = CellDetail.Near, look = (_, usual) => usual): Model
HouseLook.plain(color)                                    // walls and roof of one colour, no windows
new HouseLamps(app)                                       // one for all houses; without it windows are dark by night
lamps.light(house)                                        // what `app.build` gave, loaded or not
lamps.follow(view, dt, hour)                              // once a frame
```
- **Counted from its foot**, the middle of its outline if `foot` is not told: the numbers of the outline may be those of a map or around 0.
- **Turn it about y as you like, but do not lean it**: windows stay upright. `below` is how far its walls go into a slope.
- **`street`** is the way to its street, as `GroundPoint(0, 1)` for the south, before it is turned: doors are there. If it is not told, doors are where the roof falls to.
- Each is a model with two materials. For hundreds make a region of them, whose cells are one mesh each.

## What it costs
It does not grow with the place: what is held goes by the reach of the eye. On a card of 16 GB at 1280 × 720, while other programs wanted the cores too:
| | a town of 2 km | 20 km | 35 km | 100 km | an island of 230 × 140 km |
|---|---|---|---|---|---|
| later starts: a tenth of all is there after | 8 s | 3 s | 6 s | 4 s | 6 s |
| all that is seen, in its form | 19 to 32 s | 8 s | 12 s | 8 s | 7 s from high up, 7 more over a town |
| first start, without fetching the map | 31 to 86 s | 63 s | 39 s | 37 s | 15 s from high up, 20 more over a town; before that up to 4 minutes to take the map apart, once |
| the card, from 1 to 90 km up | 1 to 4 ms | 1.3 to 5 ms | 1.2 to 2.5 ms | 2.4 to 5 ms | 1.4 to 5 ms |
| the card, before houses | 0.9 to 2 ms | 1.6 to 2.8 ms | 1.9 to 2.9 ms | 2.9 to 4 ms | 1 to 2.7 ms |
| memory of the card, all of the app | 2.6 to 3.3 GB | 3.1 GB | 3.1 GB | 3.2 GB | 2.8 to 3.2 GB |
| heap after a collection | 0.4 to 0.9 GB | 1 GB | 1.2 GB | 1.3 GB | 0.4 GB |

A city of 35 km that is all houses takes most: 71 s at its first start, a heap of 1.6 GB. Flights over the island at 100, 250 and 1500 m/s had 94 % and more of the finer squares at each moment, frames of 1.2 to 2.6 ms, one in 140 to 560 longer than 25 ms, the longest 0.23 s.

- **To lower it**: `scenery.reach`, a layer less, `app.scene.mirrors.level.height = Double.NaN` after `follow` for no mirror in the water, `AppSettings`. Half of the triangles from afar are crowns of trees.
- **Memory**: `Scenery.limits` takes six tenths of the card, more of it for geometry than `SceneLimits.ofCard`. When it is short each form ends nearer to the eye; that is told once.
- **While much comes** frames of 0.1 s may be seen, most where other programs want the cores too. At most ten tasks at once, two cores left free, a quarter of the cores after the start.
