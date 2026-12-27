# prostor-stars

The 9600 stars an eye sees from the Earth, and the face of the moon, as plain data for `prostor-sky`. It is optional, a dependency beside `prostor-engine`: the sky draws whatever stars it is given. It starts no
device and asks no network. Where the data are from, under what terms, how they were made and compared: `DESIGN.md`.

## What a program writes
In an app: `new EarthSky(heavens, stars = BrightStars.load(), moonMap = MoonFace.load())`; to see them, [`sky/README.md`, "Stars and the moon"](../sky/README.md#stars-and-the-moon). By themselves:
```scala
val stars = BrightStars.load()                                                        // the brightest is the first
val moscow = Almanac(latitude = 0.973, longitude = 0.657).at(Instant.parse("2026-12-24T20:00:00Z"))
val sirius = moscow.fromEquator.sandwich(stars(0).towards)                            // x is east, y is up, z is south
```
```scala signatures
BrightStars.load(): FlatArray[Star]                            // 50 ms the first time, 10 later: once
MoonFace.load(): MoonMap                                       // 768 × 768, a texel is 0.23° of the moon
```
A `Star` is where it stands at the equator of J2000 and its lux above the air. The place of another thing among them: `Star.of(rightAscension, declination, magnitude, colorIndex)`, radians and B − V.

```scala
val face = MoonFace.load()                                                            // a MoonMap: how bright each place is against the mean of the full disc
val dark = face.at(seaOfCrises)                                                       // a unit vector in the axes of the moon
val overHead = moon.turn.sandwich(seaOfCrises)                                        // the same place over the horizon, by `Almanac.at(…).moon`
```
`StarsReadmeSuite` compiles and runs both.

## How right it is
- To a magnitude of 6.6. Places are right to 0.6′ in the median and 1.7′ for 99 %: with a zoom of 10 a shape is still right, a close pair is not, for the two of a double star stand in one point.
- Magnitudes are right to 0.1 in the median and 0.43 for 99 %; Arcturus, Betelgeuse and other first stars are up to 0.3 too faint.
- Of 8866 stars up to 6.5 there are missing 349, most of them faint or variable. No nebulae, no clusters, no Milky Way.
- The moon is brightness without shadows: craters show at full moon, and the edge of the night has no relief. At a zoom of 20 there is more in it than is seen.

## Terms
**As we read their terms, both may be given away with a game, changed or not, and nobody has to be named**; NASA asks for it and does not demand it. The stars are the Henry Draper Catalogue of 1918–1924 in NASA's copy, in the public domain; the moon is of the Lunar
Reconnaissance Orbiter, in the public domain by the terms of its data node. The words and the places they were read at are in `DESIGN.md`.
