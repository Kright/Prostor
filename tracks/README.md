# prostor-tracks

Tracks of tyres on the ground of a scene: strips that wheels, or anything else, leave behind them. They darken and smooth what is below, are lit and shaded as it is, and are seen on all displays
and in mirrors. How it is made and what was measured: `DESIGN.md`, for who changes this module.

## What a program writes
```scala
val rubber = app.scope(new GroundTracks(app.scene, TrackKind.rubber, metres = 4000))
val marks = wheels.map(_ => rubber.source())

while (app.nextFrame()) {
  for ((mark, wheel) <- marks.zip(wheels)) {
    if (wheel.isOnGround) mark.touch(wheel.contact, wheel.normal, width = 0.2, strength = wheel.sliding)   // 0: it rolls and leaves nothing
    else mark.lift()
  }
  rubber.advance(app.dt)
  app.draw(app.look(car.head, displays))
}
```
`sbt drift/run` leaves them under its smoke.

## All there is
```scala signatures
new GroundTracks(scene: Scene, kind: TrackKind, metres: Double = 4000)   // one kind; close() before the scene
tracks.source(): TrackSource                                             // one a wheel; close() when it is no more, its tracks stay
tracks.advance(seconds)                                                  // once a frame, after the sources and before the draw
tracks.clear()                                                           // a clean ground, sources go on
source.touch(place, normal, width, strength)
source.lift()                                                            // in the air, or put elsewhere

TrackKind(material: Material, pictureMetres: Double = 4, seconds: Double = Double.PositiveInfinity)
TrackPicture(name, width = 128, height = 1024)(opacity)                  // from a function of the place across and along, both 0 to 1
TrackPicture.noise(x, y, width, height, seed): Double                    // 0 to 1, by cells, `width` by `height` of them in the picture
```
| Kind | |
|---|---|
| `TrackKind.rubber` | black, with ribs of a tread and streaks; stays while there is room |
| `TrackKind.wet` | dark and smooth, dry in 60 s |
| `TrackKind.dust` | light and dull: sand carried onto a road |

- **`strength`**, 0 to 1, is the program's, of slip and load. A slide from 1 m/s on, whole at 7: `Math.clamp((slip - 1) / 6, 0.0, 1.0)`.
- **`place` is a point on the ground** in the middle of the contact, and `normal` that of the ground there: hills, slopes and kerbs are as the program tells them. `width` is across the way: for a tyre that slides aside, its length.
- Call `touch` with 0 too: a strip then begins where the wheel was. Ends fade over 40 cm. A step of over 10 m is a jump and draws no line; a shorter one needs `lift`.
- It is the same track at 30 and at 300 frames a second, within a centimetre of the way.

## A kind of one's own
Numbers and a picture:
```scala
val clay = TrackKind(Material("clay", MaterialState.Marking(layer = 4), baseColor = LinearColor(0.2, 0.08, 0.04), opacity = 0.8, roughness = 0.9,
  baseColorMap = TrackPicture("clay")((across, along) => 1 - Math.abs(2 * across - 1))), pictureMetres = 2, seconds = 300)
```
- The picture lies from the left edge to the right one and repeats each `pictureMetres` along: it has to go round there, as `TrackPicture.noise` does, for clouds and grain, and soft edges. Its alpha is where the track is. One of a file serves too, if it is prepared (`import/README.md`).
- `Marking(layer)` says what is above: paint of the road in a lower one. Strips over each other come to `baseColor` and go no further, so it is the colour of thick rubber, not of one pass.
- `TrackKind.rubber.copy(material = …)` for another roughness: the lower it is, the more a track shines against a low sun, and the lighter it is there than the road.
- What is dry and lighter than the road, dust or clay, takes a `diffuseRoughness` as the road has (0.9): without it the road by one's own headlamps is as bright, and the track is lost.

## What it costs
| RTX 4080, three displays of 2560×1440, MSAA 4 | ms |
|---|---|
| 250 to 1000 pieces of 15 m that lie around, 4 to 15 km | 0.05 of the GPU, 0.01 of the CPU |
| four wheels that slide on | 0.03 of the CPU more |
| the worst: 4 km in one ring 13 m across, seen from its edge | 2.5 of the GPU |

170 bytes a metre on the card.

- **`metres` is the budget** of all sources together: when it is full, the oldest fifth fades and goes. Bends and short strokes take more of it, up to five times at worst. All memory is taken in the constructor: do that at the loading, not in a race.
- **Many strips over each other cost as many layers** of paint where they are near the eye. Too slow: fewer `metres`, a quarter of them is a quarter of the price in that ring.

## What to know
- **Not in reflections by rays**, as no marking is; in mirrors they are.
- They are flat: no ruts, no snow, no puddles. A tyre does not feel them.
- They belong to no tile of a world: `clear()`, or let them run out, where the ground below is unloaded.
- The ground they lie on is not looked at: between two calls half a metre apart a strip is straight, so a bump shorter than that hides a part of it.
