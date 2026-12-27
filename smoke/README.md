# prostor-smoke

Smoke of tyres, dust, steam, exhaust: clouds born by sources, moved by the air, lit by the sun, the sky and lamps. It is an `Environment` around another one: smoke is a part of
the air, so the scene and its glass know nothing of it. How it is made and what was measured: `DESIGN.md`, for who changes this module.

## What a program writes
```scala
val smoke = new Smoke(new EarthSky(heavens))                                  // the sky of before, with smoke in its air
val app = new ProstorApp("Drift", 1600, 900, environment = smoke)
val tyres = wheels.map(_ => smoke.source(SmokeKind.tyre))
val body = smoke.body(carBox, cabinBox)                                       // pushes the air, drags a wake; none gets into the cabin

while (app.nextFrame()) {
  body.move(car.pose, car.velocity)
  for ((tyre, wheel) <- tyres.zip(wheels)) tyre.emit(wheel.contact, wheel.thrown, amount = 45 * wheel.sliding)
  smoke.advance(app.dt)
  app.draw(app.look(car.head, displays))
}
```
`sbt drift/run` drives through it; F1 has its settings.

## All there is
```scala signatures
new Smoke(below: Environment, lamps: GlslPiece | Null = null)  // around a sky; LightGlsl.airLight: lamps shine into it, things shade it
smoke.source(kind): SmokeSource                                // close() when it is no more
source.emit(at, velocity, amount, heat = 1)                    // velocity: what the smoke leaves with, m/s; heat multiplies `rise`
smoke.body(box, cabin = null): SmokeBody                       // smoke stays out of the cabins of the two nearest to the eye
body.move(pose, velocity)
smoke.wind = Pga3dVector(0.9, 0, 0.35)                         // m/s, 5 m over the ground and higher; less below
smoke.ground = SmokeGround.level(0)                            // what it lies on: (x, z) => hills.height(x, z)
smoke.settings = SmokeSettings()
smoke.advance(seconds); smoke.reset()                          // reset after a jump in time

SmokeKind(radius, rise, spread, life, billows, fineness, color = SmokeColor.white, turbulence = 1)
SmokeSettings(texel = 0.0034, slices = 48, firstCell = 0.35, mostPuffs = 4096, castsShadow = true, lamps = true, farthest = 280, hue = SmokeHue.fine)   // texel: radians; firstCell, farthest: m
SmokeHue(red, blue)                                            // what it stops of them by what it stops of green
```
| Kind | radius, m | rise, m/s | spread, m²/s | life, s | billows | fineness |
|---|---|---|---|---|---|---|
| `tyre`, soft | 0.24 | 0.55 | 0.4 | 22 | 1.2 | 0.26 |
| `tyreBillows`, cauliflower | 0.24 | 0.55 | 0.4 | 22 | 1.35 | 0.4 |
| `dust`, of the colour of sand | 0.3 | 0 | 0.5 | 14 | 1.2 | 0.3 |
| `steam` | 0.15 | 1.2 | 0.3 | 4 | 1.2 | 0.35 |
| `exhaust` | 0.06 | 0.5 | 0.25 | 5 | 1 | 0.3 |

**A trail behind a plane**: `smoke.settings = SmokeSettings(farthest = 1500, hue = SmokeHue.grey)`, `amount = thickness * speed`, `thickness` being the m² a metre of the table and `speed` m/s; `turbulence = 0.2`, for with 1 the air folds so thin a line into lumps in 3 s.
| | m² a metre | the kind | seen through it from its side | from 12 m behind the plane, along it |
|---|---|---|---|---|
| faint, like exhaust | 0.12 | `SmokeKind(radius = 0.4, rise = 0, spread = 0.3, life = 20, billows = 0.15, fineness = 0.25, turbulence = 0.2)` | 70 % at the plane, soon 90 | 53 %, the darkest place 40 |
| of an air show | 3 | the same, `spread = 0.05, life = 40, billows = 0.6` | 1 % at the plane | 4 %, mostly nothing |

**How much is seen through a line of smoke**: the depth through its middle is 35 / 32 · thickness / radius, and e^−depth of the light goes through. At a slant it is divided by the sine of the angle: behind a plane, along the
trail, smoke is two to three times as deep as from its side. Thin smoke flickers before an eye that goes with its source, with `billows` 0.6 half as much again as with 0.15.

- **`amount` is m²/s, the extinction made in a second**: 1 m² spread over 1 m² of a view lets 37 % through. 45 at a wheel hides a car, 6 is a thin veil. By mass, 4 to 8 m² a gram.
- **`emit` tells where the source is at the end of the next `advance`**; it goes there evenly, so a fast one leaves no beads. Without a call there is no smoke; with `amount = 0` the place is known all the same.
- **`advance` may be cut as you like**, by frames or by steps of physics: the smoke is the same. 0 is a pause, a tenth is slow motion. Two runs with the same calls are equal bit for bit.
- `ProstorApp` does all the rest. In a frame of your own `new EnvironmentStack(smoke)` does it, with the sky it is in: `open(compiler)` before the `Scene`, `drawLit(list, lamps.address)` once after each `scene.select`; `view/README.md`, "One over another".

## What it costs
| ms, of the GPU | a car after 20 s | the worst, the eye amid smoke |
|---|---|---|
| RTX 4080, three displays of 2560×1440 | 0.3 | 1.5 |
| Steam Deck, `SmokeSettings.light` | 1.2 | 4.0 |

0.01 to 0.06 where there is none, 0.3 ms of the CPU for the smoke of two cars (0.6 on the Deck), 8 to 21 MB. Too slow: make `texel` coarser (0.0085 is `light`; at 0.01 the smoke at a wheel 70 m away is lost), then `lamps = false`, then fewer `mostPuffs`. `slices = 32` loses
what is thin before a car. Another value of `smoke.settings` between two frames is a change.

## What to know
- It is drawn up to `farthest` from the eye, 280 m, 1500 at most, and fades over the last fifth of it. Beams and shadows in it are as sharp as 0.35 m, `firstCell`.
- With the sun behind the eye thin smoke is darker than the sky at any distance: it throws light forwards. A trail is made whiter by more `amount` a metre of its way, or less `spread`.
- **`hue` is one for all smoke**: `SmokeHue.fine`, soot and rubber, stops more blue, and what is seen through it is brown; `SmokeHue.grey` is for oil, water and dust, whose drops and grains are over half a micrometre. What it gives back is the `color` of the kind.
- Over 280 m the air, the clouds before it and their shadows are on it too; at 280 they are not. In mirrors it is without them. A trail 1.5 km long takes 0.7 ms from its side and 0.9 along it on three displays of the RTX 4080, 2.5 ms on the Deck, and 7 MB more.
- It does not feel walls and kerbs, only `ground` and bodies, which are three balls and a box.
- In a mirror it has no billows. Under a lantern a cloud is an even ball.
- **By night the eye gets used to the black around and burns lit smoke**: `EyeSettings(leastNits = …)`, the table in `engine/DESIGN.md`, 5.
- The inside of a thick cloud is grey, not white: the eye gets used to it.
- To replace by name: `smoke_noise` (with its mean and spread, 0.584 and 0.134, or the smoke vanishes), `smoke_hue`, `smoke_scatter`, `smoke_light.comp`, `smoke_columns.comp`.
