# prostor-sky

The atmosphere, the sun, the moon and the night in lux and cd/m², clouds with their shadows, and the stars. One `Environment` of `prostor-view`: whatever is drawn asks it for light and air. It knows no scene and
no files. How it is made, compared with nature and what was rejected: `DESIGN.md`, for who changes this module.

## In an app
```scala signatures
new EarthSky(heavensOrClock, planet = Planet.earth, clouds: Clouds | Null = null, detail = CloudsDetail(), stars = StarPoints.none, moonMap = MoonMap.even)
sky.advance(seconds)                                           // the wind carries the clouds on, the stars twinkle
new SkyClock(latitude, dayOfYear, solarHour, pace = 1, moonPhase = null)  // an hour that goes on by `sky.advance`; pace: seconds of the sky in one second
sky.moonAdaptation: Double                                     // 0.8; 1 shows the face of the moon by night, 0 a white disc in a halo, as its cd/m² are
```
It is given as `environment` of a `ProstorApp`, itself or with smoke or an environment of yours over it, and that is all; in a frame of your own to an `EnvironmentStack` (`view/README.md`), which draws its stars too; everything but `detail` may be set at any time: `sky.heavens = …`, `sky.planet = …`, `sky.clouds = …`. A sky made without `clouds` never has any,
and nothing of them is in the shaders: who may want some later begins with `Clouds.none`.
- **With a clock**, `new EarthSky(clock)`, the `heavens` are the clock's, and setting them throws. F1 turns it; a program with an hour of its own asks: `if (!clock.isByHand) clock.solarHour = …`.

## The time
```scala
val evening = Heavens.over(latitude = 0.97, dayOfYear = 265, solarHour = 21.5)        // the simple way: nothing of longitudes, zones and years to know
val moonlit = evening.withMoon(phase = 0.5)                                           // 0 is new, 0.25 the first quarter, 0.5 full

val moscow = Almanac(latitude = 0.973, longitude = 0.657)                             // the real way: a place and a moment
val real = moscow.at(Instant.parse("2026-12-24T20:00:00Z"))

sky.heavens = real
val mars = real.planets(BrightPlanet.Mars.ordinal)                                    // a Star: where it stands among the others, and its lux
val overHorizon = real.fromEquator.sandwich(mars.towards).y > 0
```
`HeavensReadmeSuite` compiles and runs it.
- **x is east, y is up, z is south**; angles are radians, y = 0 is the level of the sea.
- **The hours are those of the sun**: 12 is when it stands highest, not what a clock shows. They go on over 24 and the days over 365, so a game adds to them and nothing jumps; to begin the year again moves the
  moon and the planets.
- The moon of `Heavens.over` is that of the date, and moves by 13° a day. A game that wants light at night, or repeats one day, takes `withMoon`.
- `Heavens(sun = …)` alone, a unit vector, will do for a sky of one's own.
- `Almanac.at` takes 5 µs and makes 1.9 KB of garbage: ask it when the time has gone on enough to be seen, not in every frame of a race.

## Clouds and weather
```scala signatures
planet.hazy(visibility, scaleHeight = haze.scaleHeight): Planet                 // metres at which 2 % of contrast is left at sea level; takes a fog away
planet.foggy(visibility, scaleHeight): Planet                  // the same with a fog in it; scaleHeight, m: it thins out upwards, 30 is one that lies on the ground
Clouds(cover = 0.4, base = 1300, thickness = 900, wind = Pga3dVector(9, 0, 4), seed = 1, high = HighClouds())     // metres over the sea, m/s
HighClouds(cover = 0.4, height = 9000, wind = Pga3dVector(24, 0, 6))            // thin, without a shadow
CloudsDetail(side = 2048, steps = 64, seconds = 0.5, nearTexel = 0.0034)        // nearTexel: radians, how fine near clouds are
```
- `Planet.earth` is a clear day, seen for 60 km. Another planet is `copy` or `Planet(…)`: molecules, haze, fog, ozone, the ground, refractivity, the light above the air.
- **`cover`** 0.2, 0.4, 0.7, 0.9, 1 puts 0.12, 0.33, 0.62, 0.96, 1 of the ground into the shadow of a high sun. By a low one its edges are as soft as the disc makes them: at 3° some 200 m up a slope and 4 km along level ground.
- Other numbers of `clouds` come within a second, a crossfade; another `seed` is there at once.
- **One can fly into a cloud**, through it and over it, with nothing to set: within it one sees some 60 m, things sink in it by their distance, above is a sea of clouds with their shadows on each other and on the ground.
- There is no rain and no snow.

## Without an app
```scala
val sky = scope(new SkyEnvironment(glsl, Planet.earth.hazy(visibility = 40_000)))     // passes are compiled with sky.glsl
val spheres = scope(new TestSpheres(glsl, sky))
val greenwich = Almanac(latitude = 0.8985, longitude = 0.0)                           // radians, to the north and to the east
val moment = Instant.parse("2026-06-21T17:00:00Z")

sky.heavens = greenwich.at(moment)                                                    // the sun, the moon and the planets; another one whenever the time goes
frames.await()
frames.frame { list =>
  spheres.draw(list, viewpoint, picture, all)                                         // sky.write(list, viewpoint), then sky.lights
}
```
and with clouds:
```scala
val sky = scope(new SkyEnvironment(glsl))
val cloudy = scope(new CloudySky(sky, glsl))                                          // the `Environment` that passes are compiled with; `sky` keeps the sun and the planet
val spheres = scope(new TestSpheres(glsl, cloudy))
cloudy.clouds = Clouds(cover = 0.4, base = 1300, wind = Pga3dVector(9, 0, 4))         // at any time: thickness, seed, high = HighClouds(cover, height, wind)
cloudy.advance(dt)                                                                    // the wind carries them
```
`SkyReadmeSuite` compiles and runs both.
- `write(list, viewpoint)` stands between the brackets of a frame, for it may compute; then `lights`, the brightest by luminance first, two at most. Lists go to the device in the order they came to the sky.
- **The disc of the sun is in `skyRadiance` at a roughness of 0 alone.** A surface has that light from `lights`; a mirror asks for `leastRoughness` or more, else the sun is in it twice.
- Two origins in one list are two skies.

## Stars and the moon
```scala
sky.stars = BrightStars.load()                                                        // of prostor-stars, or any FlatArray[Star]; none by default
sky.moonMap = MoonFace.load()                                                         // there too; an even disc by default
val points = scope(new StarPoints(glsl, sky, sky))                                    // the second is the sky with its clouds or smoke, if there are any
points.draw(list, viewpoint, picture)                                                 // after what is opaque, before what is blended and the resolve
```
`EarthSky` takes `stars` and `moonMap` and draws them itself. `StarsPictureSuite` of `prostor-stars` runs it.
- A star has no size: its lux go to the four pixels nearest to it, shared by its place, all to one if it stands on its middle, so it moves smoothly. `sky.starsFlow = false` keeps it always one pixel, crisper, and it
  jumps from one to the next. The change is free. Only the glare of the eye makes bright ones larger. Only those that the exposure can show are drawn, by day none, and under lamps, `leastNits` = 1, none either.
- They twinkle as `sky.advance` goes, `sky.twinkle` = 1 as in nature, 0 not at all: on a display by 12 % overhead, 23 % at 30° and 37 % at 10°, there each colour by itself; less from higher up, planets a quarter of it.
  The light in the mean stays. Where the world has a pace of its own, `advance(dt, ofStars = realDt)`. In a frame of your own `twinkle`, `twinkleSeconds` and `starsFlow` are of `StarPoints`. In a still picture 1 leaves each star a little off its light.
- The moon by night is 500 to 60 000 times over the white of a screen, so `moonAdaptation` takes it towards the white. A hand-made frame calls `sky.expose(1 / exposure)` before `write` for that.
- At a field of 57° and 1280 pixels the moon is 7 pixels wide: its face is for a zoom.
- Stars are in no mirror.

## What it costs
| ms of the GPU | RTX 4080 | Steam Deck |
|---|---|---|
| the sky over the whole picture, 1280 × 800 | 0.017 | 0.36 |
| when the sun or the height has changed; with a moon | 0.21; 0.23 | 1.6; 2.0 |
| when the planet has | 1.10 | 5.9 |
| clouds, at 60 Hz: 7680 × 1440; 960 × 600 | +0.4 to 0.5 | +3.4 |
| … `CloudsDetail(side = 1024, seconds = 1)` | | +0.9 |
| among clouds; over them | +1.4; +1.1 | +9.6; +5.5 |
| … `CloudsDetail(side = 1024, seconds = 1, nearTexel = 0.0068)` | | +3.1; +2.2 |
| 9600 stars that twinkle, 1280 × 800 | 0.005 | 0.13 |

- In real time the tables of the sun are computed once in a second. **The weather, `planet`, should change in steps on the Deck, not every frame.**
- Clouds take 175 MB for each viewpoint, from 800 m under their base upwards as much again, 350 MB; a quarter of that, 90, with a side of 1024. A jump of over 200 m computes them at once: 7 ms on the card, some 95 on the Deck, 40 with 1024.

## What to know
- Surfaces mirror clouds, over the horizon and under it: up to a roughness of 0.2 they are known as clouds, from 0.25 on only their light is left. No setting: from below it costs nothing, near clouds and over them 0.08 ms at most on the RTX 4080.
- The thin high clouds are seen from below alone: in their last kilometre they fade out for who rises to them.
- Clouds repeat after 24 km, the high ones after 69; they are lit by the sun until it is 3.5° under the horizon, then by the moon. No beams of the sun, no spots of shadow in the haze.
- The ground of a world is flat and the planet is a ball: far ground stands before the sky at the horizon. This suits a world that ends, or bends its far ground down.
- Dusk with the sun 2° to 6° down is up to twice too bright; a thick fog lets through a third too little.
- The moon is up to 0.37° off its place: no eclipses.

## Another sky
How clouds look is in `cloud_look.glsl` alone, a line for each number; it is replaced by name, `cloud_look`, as are a pass that fills a table (`seen.comp`), what they stand on (`air`, `march`), what a scene asks
(`sky`), how a star shares its light among pixels (`point_light`) and how it twinkles (`star_twinkle`): `glsl/README.md`, "Shared GLSL". A sky with data of its own is another `Environment`.
