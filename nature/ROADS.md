# Roads

Of `prostor-nature`, whose `README.md` tells of the land they lie on; how they are made is in `DESIGN.md`, 12.

## 1. A road
```scala signatures
Road.dirt(points: Array[Pga3dPoint], width = 4.4, autoHeight = true, isClosed = false, bank = 25, bridges = ArraySeq.empty, tilt = RoadTilt.Level)      // ruts, grass between them
Road.asphalt(points: Array[Pga3dPoint], width = 7, autoHeight = true, lines = true, isClosed = false, bank = 25, bridges = ArraySeq.empty, tilt = RoadTilt.Level)
Road.path(points: Array[Pga3dPoint], width = 1.4, autoHeight = true, isClosed = false, bank = 3, bridges = ArraySeq.empty, tilt = RoadTilt.Level)       // for feet
```
```scala
val track = Land(Lands.hills(high = 40, seed = 5)).withRoads(Road.asphalt(bends, width = 12, tilt = RoadTilt.forSpeed(45, most = 0.2)))
```
- **A smooth line through two points or more**, whose curvature has no steps, so a wheel is never turned at once. Three points in one line give a straight piece, two that are near each other a corner between straighter pieces: a street is laid by two points at each corner, a serpentine by two at each turn.
  A point that is moved moves two pieces to each side of it and no more.
- **Physics has it by itself**: the land is levelled to it, with a camber or ruts of 5 cm, and comes back to its own within `bank` metres, 3 for each metre that the road is over the land or under it if that is more: no steeper than earth lies. Where two turns are so near that their banks
  meet, the land goes over from one to the other.
- **As high as the land along it**, evened over twice the `bank`, whatever `y` of the points is. With `autoHeight = false` **through the points as they are**, a crest, a dam, a cutting: `Road.asphalt(Array(Pga3dPoint(0, 12, 0), Pga3dPoint(90, 17, 20), Pga3dPoint(180, 12, 0)), autoHeight = false)`, over water
  and across an earlier road too: straight climbs, rounded at each point, never higher or lower than the two points around. For one on the land give `land.height(x, z)`. Name such a road before those that are to meet it.
- **Where two meet**, the later one takes the height and the plane of the earlier and lies on top of it. Lines are painted through a crossing.
- **Up to 60 m wide.** A runway: `Road.asphalt(Array(Pga3dPoint(0, 0, -600), Pga3dPoint(0, 0, 600)), width = 45, lines = false)` on a `Lands.level`.

**Tilt** in bends, around the middle, for wheels and the picture alike; over it the camber goes.
```scala signatures
RoadTilt.forSpeed(speed, most = 0.07)     // by itself, so that nothing is pushed aside at so many m/s; radians: 0.02 to 0.07 on a public road, 0.1 on few, up to 0.8 on a track
RoadTilt.ofPoints(angles: Double*)        // of your own, one for each point; positive where the left edge is the higher one
```

## 2. A road as it lies
```scala signatures
land.roadLines: ArraySeq[RoadLine]              // in the order in which they were given
line.length: Double                             // metres along it; closed: all round
line.point(along: Double): Pga3dPoint           // of its middle
line.grade(along: Double): Double               // 0.05: a climb of 5 %
line.radius(along: Double): Double              // of the bend, positive to the left, infinity where it is straight
line.tilt(along: Double): Double
line.nearest(x: Double, z: Double): Double      // -1 far away, else for the two below
line.metresTo(place: Double): Double
line.aside(x: Double, z: Double, place: Double): Double   // from the middle, positive to the left
```
For signs, a driver of the computer, an editor: they tell of the road, not of the land under it. A question makes no garbage but for `point`, and any thread may ask.

## 3. Things beside a road
```scala
val road = track.roadLines(0)
app.build("lantern", road.places(every = 30, aside = 7))(lantern)                                                  // each looks ahead along the road
app.build("lantern", road.places(every = 30, aside = -7, yaw = Math.PI))(lantern)                                  // of the other side: turned about
app.build("rail")(road.swept("rail", steel, from = 120, to = 260, aside = 6.9)(RoadOutline.rail*))                 // in the bend alone
app.build("post", road.places(every = 4, from = 120, to = 260, aside = 6.9))(post)
app.build("kerb")(road.swept("kerb", redAndWhite, from = 120, to = 260, aside = -6)(RoadOutline.kerb*))
app.scene.move(car.root, road.place(along = 20, aside = 2))                                                        // on the road, ahead along it, leaning with it
```
```scala signatures
line.place(along: Double, aside = 0): Placement
line.places(every: Double, aside = 0, from = 0, to = length, yaw = 0): FlatArray[Placement]     // upright
line.swept(name, material, from = 0, to = length, aside = 0)(outline: (Double, Double)*)(using Arena): Model
land.line(points: Array[Pga3dPoint], isClosed = false): RoadLine                                 // on the land, which stays as it is: a fence over a meadow, a hedge, a pipe
```
- `aside` is from the middle of the road, positive to the left; from `to < from` a closed road goes on over its beginning. Around a whole closed road the last gap is as long as the others: `every` gives way a little.
- **`RoadOutline.rail`, `kerb` and `wall` are plain numbers**, metres to the left and up from the land; write your own, `RoadOutline.sharp(…)` with edges, without it round as a pipe. A fence is posts and an outline for each wire.
- **`uv` are metres**, `v` along the road and `u` around the outline: red and white of a kerb is a picture that repeats. It is in pieces of 100 m, each with its versions by distance: a rail of 1 km is 8 000 triangles near the eye.
- They stand by the land as it is, not as it is drawn: far off, where the ground is coarse, a rail may hang by decimetres.
- **Wheels do not feel them.** `line.aside(x, z, line.nearest(x, z))` says how far a car is from the rail.

## 4. A bridge
```scala
val road = Road.asphalt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(270, 0, 0)), bridges = ArraySeq(Bridge(Pga3dPoint(115, 0, 0), Pga3dPoint(155, 0, 0))))
val stream = Land((x, _) => -8 * Math.exp(-(x - 135) * (x - 135) / 60)).withRoads(road)
val ground = new Ground(app, stream)
new Roads(app, ground)                                            // draws them, and a `Nature` does so by itself; types = Ground.types ++ Roads.types; nothing to call in a frame

val under = stream.floor(wheel.x, wheel.y, wheel.z)               // the deck for who is on it, the bed of the stream for who is below
val place = stream.push(walker, radius = 0.3)                     // out of rails and piers
```
```scala signatures
Bridge(from: Pga3dPoint, to: Pga3dPoint, piers = 20, deck = 0.8, rail = 1, isDrawn = true)
Bridge.over(land: Land, road: Road, deeper = 4): ArraySeq[Bridge]        // where the road is more than 4 m over the land: look at them and keep them
land.floor(x, y, z): Double                                             // the highest of ground and decks that is not over y + 0.5
land.floorAt(x, y, z, to: LandPoint)                                    // the same with the normal and the kind
land.push(place, radius = 0.3): Pga3dPoint
land.bridges: ArraySeq[RoadBridge]                                      // `line`, `from`, `to` and `length` along it, `halfWidth`, `railAt`, `piers`
line.nearest(at: Pga3dPoint): Double                                    // of a road over itself the turn that is as high as the point
```
- **`from` and `to` are places in the world**, on the two banks: the road leaves the ground where it is nearest to one and comes back where it is nearest to the other. So a bridge stays over its river when the road is changed elsewhere. It is told, and never comes by itself.
- **`height` stays the ground.** Whoever may be on a bridge or under it asks for `floor` with the height of the wheel or the foot; `hit` meets decks from all sides, not rails and piers. Neither makes garbage.
- **How high it is, the points of the road say.** Over a valley that is nothing to think of. Over another road give it heights of its own, `autoHeight = false`: 5 m free and the deck are 120 m of way on each side at 5 %. A road below stays a road, and no pier stands on it.
- **Leave it room for its banks**: from each end the ground falls away under the deck by 34°, so a bridge 5 m high takes 11 m of its length at each end. One that is too short has steeper ones.
- **Asphalt goes over as asphalt, earth as boards.** An arch, cables, a model from a file: `isDrawn = false`, and draw yours; wheels have the deck all the same, and `push` its rails and piers, so give `rail = 0` and `piers = 0` if yours has none.
- **`places` stands lanterns on it** at `aside` up to `land.bridges(i).railAt`; farther out they stand on the ground below.
- `Roads` takes the `look` that the ground has then: make it again after another one, as `Nature` does. No tree grows through a deck, and the ground below is darker; a car there is not, the sky shines on it as anywhere.
- **Water under it** mirrors it and has its shadow; foam is at the shore alone, not around piers.
- It costs the pixels it covers, no more than ground would there: a frame with nothing but one takes 0.6 to 0.7 ms on an RTX 4080 and 9 to 10 on a Steam Deck at 1280 × 720, sky and all. **Farther than a kilometre** the ground may stand out of its ends, by a pixel or two.

**Not built**: tunnels; round corners and lines that stop where two roads meet. Lanes, lights and right of way are a game's.
