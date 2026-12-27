# prostor-sky: how it is made

For who changes the module; how to use it is in `README.md`. Stands on `prostor-view`; knows no scene, no files. Nothing is baked: the tables are computed on the device when what they depend on has changed.

## Conventions
- **x is east, y is up, z is south**, y = 0 is the level of the sea. The world is flat by its metric; for the air alone the planet is a ball that touches it
  under the viewpoint, so a place at y = 0 and a distance d is d² / 2R above that ball: 8 m at 10 km, 196 m at 50. So flat ground beyond the horizon of the ball
  stands before the sky, and a fog that lies on the ground thins out on it: it is for a world that bends its far ground down, or ends.
- **The order of a frame**: `write(list, viewpoint)` between brackets, for it may compute; then `lights`, which is what is left at the height of that `write`. Two
  origins in one list are two skies. Lists go to the device in the order they came to the sky, else `submit` refuses them (`VulkanListOrder`).
- **The disc of a body is in `skyRadiance` at a roughness of 0 alone**, for the eye. A surface has that light from `lights`; a mirror asks for `leastRoughness`
  or more, as `widenedRoughness` of the frame gives it, else the sun is in it twice.
- **`lights`**: the brighter one first, there is always one. What gives less than a ten-thousandth of the first is left out: the moon by day.
- **The air bends light**: `heavens` says where bodies stand, `lights` and the picture where they are seen, 0.57° higher at the horizon, 0.09° at 10°. So the sun goes down 3 minutes later and flat, its height 0.83 of its
  width, and its light is less by as much. One function of the height, Bennett's of 1982, by the density of the air at the eye; from a mountain or an aeroplane a ray under the horizontal is bent twice. `refractivity = 0` in the
  planet turns it off. What stands on the ground is not lifted: at 10 km that is 1 m, less than the ball of the planet.
- **Under y = 0** the air goes on with the density of the sea level. Over the top of the air (100 km) one sees the sky of its top.
- **Not here**: exposure. What needs one is told it: `white` for the moon, the picture for the stars.

## How it is made
After Hillaire, A Scalable and Production Ready Sky and Atmosphere Rendering Technique, 2020; the code is our own.

| Table | Size | Depends on |
|---|---|---|
| light left on the way through the air (mapping of Bruneton and Neyret, 2008) | 256 × 128 | the planet |
| light scattered twice and more; light of the sky on the ground | 128 × 32; 128 | the planet |
| what the eye sees: with the ground; the air alone over the share it takes | 256 × 128 × 2 | sun, moon, height, planet |
| the air before a place, over the same for the whole ray, at 32 distances | 32 × 32 × 32 | the same |
| what a rough mirror sees, at 4 roughnesses | 64 × 32 × 4 | the same |
| light of the whole sky on a surface, by its normal | 32 × 16 | the same |

- **Rows of a table by direction are cut at the horizon**, 0.02° beside it, and never filtered across it.
- **`throughAir` computes what the air takes and reads what it adds as a share of the whole ray.** So a thing far away goes into the sky behind it by
  construction, and close by nothing of a table of distances is seen.
- **Within `SkyEye.clear` metres there is no air**: there the densest of it takes 1/2000 at most, 5 m on a clear day, 6 mm in a fog of 50 m, so no fog loses its beginning. It is a cabin from its seat and all its glass: 0.13 ms of light
  and 0.16 of glass on three displays of the RTX 4080, for a picture that is 1 of 255 off in every sixth pixel. One reading of the density where a way is short, in place of two halves of it, gained nothing.
- **The mean density of a layer between two heights is exact**; so a step may be long. Steps grow evenly from the eye and from the lowest place of a ray, the
  first ones by the density there.
- **The tables are for a sun and a moon on a grid of 0.0035°**, the discs and `lights` for the exact ones: in real time they are computed once in a second. From 19° under the horizon
  to 6° over it the grid is four times finer, for a step was up to 1.2 of 255 there, and is 0.3 now. What is seen does not depend on what was shown before.
- **The red, green and blue air of the Earth is fitted to a spectrum** (48 wavelengths, sun from 60° to −7°, visibility 25 and 100 km): 2–4 % off in the mean,
  12 % at most. The coefficients everyone copies give 1.4 times too much red with the sun on the horizon and twice at −4°: ozone takes four times more of the
  red of Rec. 709.
- **Values are kept as cd/m² × a power of two by the height of the sun**, so a half holds noon and night.

## Clouds
Cumulus, around, over and under the viewer, and a thin high layer over them, lit by this sky, with their shadows.

- **Who never has clouds has not a line of theirs in the shaders**: it takes `SkyEnvironment`, or `EarthSky` without `clouds`. With `Clouds.none` the picture is the same
  bit for bit, for one branch.
- **How they look is in `cloud_look.glsl` alone**, a line for each number: how dense, how ragged, how bright from which side. A program puts its own in place of it.
  What the code counts by too, the tile after which clouds repeat and the sizes of all tables, is in `SkyNumbers`, which writes them into the shaders.
- **`lights` stay those of a clear sky**; what is left of the first at a place is `sunThrough`. The disc goes behind a cloud by `skyRadiance`; the meter and the glare follow.
- **`skyIlluminance` is the integral of the sky that is seen**, clouds in it.
- **The air under clouds** has as much of the sun as gets through them, one number for all of it, and the light of what is around: under a full cover a low sun does not
  glow, between clouds it does. No beams, no spots of shadow in the haze, nor on the ground of the planet under the horizon: they are on what a world draws.
- **What is behind them**: `cloudsBefore(c, from, direction, 0.0)` of `cloudy_sky.glsl` has in `a` the share of light from beyond that they let through, as `starShare` takes it; where
  `isNone` there is nothing to ask.
- **The thin layer is seen from below alone**: in its last kilometre it fades out for who rises to it.
- **From a height the horizon is under the horizontal, where the picture of who is under them ends**: what is between is its edge, blurred, up to 0.7° at 500 m, from where the lower half of directions is there too.

### How they are made
- **A picture of the upper half of directions**, 2048 × 2048 with rows closer at the horizon, holds their light with the air before it and the share they let through:
  a march of 64 steps by the footprint of a texel, through a field computed on the device. The high layer has one of 1024 × 1024, for it has a wind of its own.
- **No history.** Each picture is computed anew within `CloudsDetail.seconds`, a part in each frame, for a place forecast by the speed of the viewpoint. Two are shown,
  mixed by time, each turned to where the clouds are now: exact for the wind, by one height of the layer for a viewer who moves. The thin layer is mixed too, though it stands alike in both: its light is
  another, by a sun of −3° by a third in half a second of a clock that goes 36 times faster.
- **One of the two lights clouds**, their shadow and the air under them: the sun while a cloud may see it or its dusk is there, down to −6°, and then the moon, whose light comes evenly till −11°. By which of them
  gives more on the ground it was another at −0.5°, and the whole sky with it, by a quarter in half a second.
- **At the horizontal of a cloud the disc of the sun goes from its upper side to its lower one**, with a part of the light above and a part along the bases. At once it was a jump of 75 % of the red.
- **The next pictures are for where the eye will be**, by its way since the last ones; a leap in one frame, faster than 1000 m/s, is no such way: by one of 150 m the clouds stood twice in the sky for a second.
- **All at once** in the first frame, after a jump of over 200 m or of 3° of the sun, with another seed or other shaders. Viewpoints of one list over 200 m apart have
  pictures of their own, 175 MB each.
- **Tables that surfaces read** are mixed once a frame: what rough mirrors see, what is under the horizon, light by normals, the air, the shadow. From a roughness of 0.25 on a surface reads only a table
  that goes over the horizon, so no line is on it there.
- **The shadow** is a map of what the sun leaves, half as fine as the picture for the 24 km, read along the sun. A second number in it tells up to which height they stand there, so among them less of them is over a place, and
  over them there is no shadow.
  - **The disc of the sun makes it soft** (`cloud_penumbra`): 32 strips of the disc throw the map along the way of the light, each as wide as its chord by a mip, in rows beside the far picture. By a sun of 3° a cloud
    is 22 km away and its edge 200 m wide on a slope, 4 km on level ground; from 45 to 50° on it is under a texel, and the map stays as it is, bit for bit.
  - Without it a sun of under 10° drew stripes on hills: 64 steps through the layer are 215 m each at 3°, 11 m of height, and each step left an edge of its own.
    Against 64 points of the disc by 512 steps the light on slopes was off by 0.117, 0.075, 0.027 by a sun of 1.5, 3 and 6°, now by 0.035, 0.017, 0.007; the mean stays.
  - Rejected: steps as short as the edges alone. 512 of them take the stripes away, some 240 would at 3° and 400 at 1.7°, for 4 to 6 times the time of the map, and one edge as sharp as a knife is left.
  - It is for places near the level of the sea: on a mountain halfway up to the base the edge is up to twice too wide, and so it is on things among clouds.
  - It takes some 8 % of the time of the map it is made of, 1 % of a whole picture (one frame of the 4080, which was not idle), and 6 MB more a viewpoint.
- **Clouds take no light, they turn it round.** Light of many turns fades as 1 / (1 + 0.11 × depth), that of the sky as that of the sun. The air above a cover gets light
  back from it and returns a part, more of the blue.

### Among them and over them
From 800 m under the base upwards the eye is said to be up. Who is lower pays nothing for what follows: no pass, no image, not a line in the shader of a surface.

- **Far clouds stay pictures by direction, near ones are computed anew for each frame**, by the same field, the same `cloud_look` and the same step of the march.
- **Near ones are a map of the displays by angles, cut into slices by distance**, `EyeSlices` of `view`, which smoke uses too: one for all displays, so their seams agree. A
  texel is 3.4 mrad, 3.4 m at 1 km, for a cloud there has an edge of 15 m and more. 32 slices grow with the distance, up to 3 km. A pixel reads what is before its own distance, so a wing, a ring and a
  hill sink in a cloud by how far they are. A second table, 27 mrad, has all directions, for mirrors and what is beside the displays.
- **Far ones have the lower half of directions too, and how far they are**, a mean and a spread for a texel: so a picture is turned for an eye that has moved by the distance of each cloud, and hides what is behind
  it, the ground under the sea of clouds.
- **Near goes over into far between 1650 and 3000 m**: of the density there the far picture has a share that grows from 0 to 1, by the distance from the place that picture was drawn for, and the near one has all
  that is left of it. So as pictures change, nothing is missing and nothing is twice.
- **Both begin smoothly**: the 3 km grow from 0 between 800 and 300 m beside the layer, over it as under it, where nothing is within them yet.
- **Light is that of the pictures**: at each step six places on the way to the sun. A coarse grid of that way was not needed: all of near clouds takes 0.3 to 0.6 ms.
- **For an eye inside, light scattered many times comes from ahead**, from a place 5.7 of optical depth further on, the way after which it forgets where it went. So by a sun of 11° it is 1.3 to 1.6 times lighter
  towards the sun than away from it, and warmer, up lighter than down; without that it was the same all round, to 10 %. What a cloud looks like from outside was tuned with this in its numbers, so for an eye outside it is off:
  it fades in within the 50 m of the rim, and out by the distance, 300 m.
- **For an eye inside the density goes by the billows**, from 0.15 to 1.7 of the usual, 0.83 in the mean, for what is seen and on the way of the light: a plane 12 m ahead fades and comes back. With 1.5 in the mean the inside was a
  third darker. From outside nothing of it is seen, for a cloud is closed after some 60 m. Both take 0.07 ms
  of near clouds, on three displays, and 0.02 ms in one.
- **Surfaces have only the code of who is under clouds**: from the same place in the data they read, for who is up, two pictures computed anew for each frame. One is of clouds alone, near and far, 512 × 512, over the horizon, which is its edge.
  The other is of what is under the horizon, clouds and ground, 1024 × 512 with the lower half in use, laid out as `skySeen`; its mips are for lobes. The full functions are for `skyBehind`, `airShare` and `starShare`: in `skyRadiance` they
  cost each surface 9 to 11 % on the ground, where they are not run. So a mirrored cloud is as fine as 0.2 to 0.4°, finest at the horizon.
  The second takes 0.03 to 0.06 ms, 0.3 to 0.7 on the Deck, 5.6 MB; a quarter of the texels with a side of 1024. With the table of 1.4° of who is under clouds for what is under the horizon, a smooth mirror was off by 11 to 20 %, not 3 to 6, and had a line at the horizon, a step of 50 to 60 %.
- **What tables tell goes with the eye**: light by normals and what rough mirrors see are integrals of all that is around, near clouds in it, twice a second. The air loses the haze of who is under a cover as the eye rises
  through the layer.

A white card on level ground, K and lux, `CloudsSuite`:

| Sun | above the cover, 2200 m | under a full cover |
|---|---|---|
| 58° | 5960 K, 106 000 | 5950 K, 28 200 |
| 32° | 5880 K, 63 100 | 5710 K, 19 000 |
| 10° | 5670 K, 16 500 | 5030 K, 5 370 |
| 1° | 8470 K, 1 650 | 6720 K, 375 |

Milliseconds a frame over the same without clouds, 2026-12-24 (`tools/bench times --alone`, scenes `clouds` and `clouds-three`):

| | 120 Hz | 60 Hz |
|---|---|---|
| RTX 4080, 7680 × 1440: a view of mostly sky | +0.32 | +0.42 |
| from the cabin of a car in a street, with mirrors and panes | +0.3 | +0.5 |
| Steam Deck, 960 × 600: a street | | +3.4 |
| the same with `CloudsDetail(side = 1024, seconds = 1)`, which looks nearly alike there | | +0.9 |

Near them, on the scenes `clouds-inside`, at the rim of a cloud, and `clouds-above` against the same without clouds, runs of 2026-12-24:

| | among them | over them |
|---|---|---|
| RTX 4080, 7680 × 1440, 120 Hz | +1.43 | +1.06 |
| of it near clouds; what a pixel reads | 0.62; 0.37 | 0.50; 0.45 |
| Steam Deck, 960 × 600 | +9.6 | +5.5 |
| `CloudsDetail(side = 1024, seconds = 1)` | +5.0 | +4.7 |
| the same with `nearTexel = 0.0068`, the setting for it: edges of near clouds are softer | +3.1 | +2.2 |

Six other places at 1250 to 2250 m took +0.9 to +1.45 on the card. Memory: 175 MB more a viewpoint, by the pictures of the lower half.

Of what clouds take from below a part of the next picture is 0.18 and 0.27 on the card. All at once takes 7 ms there; on the Deck, by the sum of the parts, some 95, and 40 with a side of 1024.

Tried and rejected:
- A march for each pixel: 11.1 ms at 1920 × 1080 with 96 steps; with 48 and less, bands.
- The whole picture of directions every frame: 5 to 17 ms.
- Two tables of light read by every surface and mixed there: 0.26 ms more in a street.
- Clouds as heights of a flat field: they look like curtains.
- Light kept from one step to the next while the density is alike, as far pictures do it, for near clouds: hard bright lines across them by a low sun. It spared 0.07 ms.
- Pictures by direction alone for who is among them: near an edge one distance does not turn them, and nothing sinks in a cloud.
- Pictures of the two halves of directions that end each at its own last texel: a line at the horizontal, 4.1 % of light over 0.01° against 1.0 % around it. Now one goes over into the other there.
- Patches of the thin layer by a ramp that ends at 0: a smooth line, as cut out of paper, for a low sun shows a hundredth of its thickness. With a tail they end in
  their streaks.
- The mean number of clouds on the way of a sun under the horizon as so much thickness: the red of the bases ended at one height. A part `exp(-met)` of the light meets none.
- Spots of shadow on the ground of the planet under the horizon: 0.19 ms in a cabin, whose panes mirror it.

## Against nature
Level ground, 60 km of visibility. The table: Janiczek and DeYoung, U.S. Naval Observatory Circular 171, 1987. The places of the sun and the moon against JPL
Horizons at 20 moments from 70° north to 34° south: 0.007° and 0.11° off at most; the moon over a hundred years up to 0.37°.

| Sun | 60° | 30° | 10° | 5° | 0° | −4° | −6° | −9° | −12° | full moon at 60° | none |
|---|---|---|---|---|---|---|---|---|---|---|---|
| here, lux | 107 000 | 57 000 | 14 400 | 5 680 | 1 150 | 52 | 5.4 | 0.13 | 0.0042 | 0.26 | 0.0005 |
| over the table | 1.04 | 1.11 | 1.28 | 1.34 | 1.16 | 2.1 | 1.8 | 1.1 | 0.96 | | 0.95 |

A cloud from above against a white card on level ground in the same light, green, straight down over a full cover. By day it is near the 0.7 or so that is usually given for thick clouds; by a low sun it is over 1, for its sides face
the sun and the card does not.

| Sun | 55° | 36° | 19° | 10° |
|---|---|---|---|---|
| cloud over card | 0.64 to 0.69 | 0.86 to 0.92 | 1.2 to 1.5 | 1.2 to 2.2 |

Known faults:
- Dusk at −2° to −6° is up to twice too bright, by a march of a thousand steps too. Most of it is light scattered many times as if it came from all sides alike.
- For the same reason a thick fog lets through a third too little, 54 % of the light where the two-stream formula has 84 %.
- Under the horizon the air is lit by a sun lifted less the deeper it stands, by a curve chosen by hand: a ray to higher air is bent less, but no table of it is computed.
- The light of a low sun is that of the middle of its disc: 5 % off its picture at 1°.

## Cost
Milliseconds by timestamps, 2026-12-24, the card and the Deck idle, the CPU of the desktop under a load of 12 (`SkyBenchmark`).

| | RTX 4080 | Steam Deck |
|---|---|---|
| all tables, when the planet changes | 1.10 | 5.9 |
| those of an eye, when the sun or the height does; with a moon | 0.21; 0.23 | 1.6; 2.0 |
| … by a sun at −6°; −12°, whose light takes more steps | 0.24; 0.31 | 2.5; 4.8 |
| nothing has changed: CPU | 0.013 | 0.026 |
| the sky over the whole picture, 1280 × 800; 7680 × 1440 | 0.017; 0.17 | 0.36 |
| a surface over the whole picture: sky, reflection, light and air | 0.064; 0.53 | 2.3 |
| the same with `PlainEnvironment` | 0.015; 0.13 | 0.59 |

So the weather should change in steps on the Deck, not every frame.

## The time, the stars and the planets
Where all stands; how it is drawn is the next section.
- **Both ways make one value, `Heavens`**: the sun, the moon, the planets, and the turn from the equator of J2000 into the world, by which all stars go. The simple one is
  the real sky of 2026 at the longitude where the sun has that hour, so stars, planets and the moon fit the season and the hour. `Heavens(sun = …)` alone will do for a sky of one's own.
- **The moon of the simple way** is that of the date, and moves by 13° a day. A game that wants light at night, or repeats one day, takes `withMoon`: it stands on the way of the sun, at the
  angle from it that its phase asks for, so it rises and sets when such a moon does, and shows the middle of its near side.
- **`Moon` is where it stands and how it is turned**: `turn` leads from its own axes, x out of the middle of the near side, z to its north pole, y to the Sea of Crises, into the world. By it the moon lies on its side as it rises and sets, and sways: up to 11.4° of
  its far side come into sight. `MoonMap` tells how bright each place is; that of the real moon is in `prostor-stars`.
- **A `Star` has no size**: a unit vector at the equator of J2000 and lux above the air. A planet is one too. `Star.of` takes what catalogues have: right ascension, declination, V, B − V. The colour
  is that of a hot body of the temperature that B − V tells. Anybody's `FlatArray[Star]` will do; that of the real sky is `prostor-stars` (`stars/README.md`), which this module does not know.
- **Precession is in the turn**: by 2026 the equator has gone 0.38° from that of J2000. Nutation and aberration, at most 0.006° each, are not.

| Against JPL Horizons, 1950 to 2050, every 11 days | Mercury | Venus | Mars | Jupiter | Saturn |
|---|---|---|---|---|---|
| place, degrees: median, worst | 0.002, 0.015 | 0.002, 0.022 | 0.004, 0.055 | 0.04, 0.18 | 0.09, 0.17 |
| magnitude: median, worst | 0.000, 0.003 | 0.000, 0.001 | 0.03, 0.13 | 0.002, 0.004 | 0.02, 0.09 |

The moon over Greenwich, the same days: its place 0.09° off in the median, **0.37° at worst**, more than its half width; the turn of its north 0.02° and 0.15°; the place in the middle of its
disc 0.06° and 0.38°.

**Sources.** The sun and the moon: the low-precision formulas of the Astronomical Almanac, sections C and D. The turn of the moon: J. Meeus, Astronomical Algorithms, chapter 53. The orbits: E. M. Standish and J. G. Williams, Approximate Positions of the Planets,
<https://ssd.jpl.nasa.gov/planets/approx_pos.html>, table 1. Refraction: G. Bennett, The Calculation of Astronomical Refraction in Marine Navigation, 1982. Magnitudes: A. Mallama and J. Hilton, 2018, <https://arxiv.org/abs/1808.01973>. Their colours: A. Mallama, B. Krobusek and H. Pavlov, 2017,
<https://arxiv.org/abs/1609.05048>. The temperature of a star: F. Ballesteros, 2012,
<https://arxiv.org/abs/1201.1809>. Precession: Lieske, 1977. None of these pages gives a licence for its formulas; taken are numbers and formulas, which no copyright covers, and the code is our own.

## Stars, planets and the moon in the picture
- **A star has no size and flows from pixel to pixel**: lux over the solid angle of a pixel, shared among the 2 × 2 whose middles are nearest, by place; on the middle of a pixel it is that one alone.
  Nothing makes bright stars larger but the glare of the eye, which spreads what the screen cannot show. `starsFlow = false` puts it on the middle of its pixel. `point_light` of `ViewGlsl`, replaced by name, shares in another way.
  - By a turn of the camera of 0.1 pixel a frame, at 1280 × 800, glare and tone in: one pixel jumps, 0.38 pixel off its way in the mean; the flow is on it to 0.01, and the light of a star keeps to 0.6 %. What remains: the brightest pixel of
    a star falls to a third of itself between four pixels; over the white of the display, as Sirius and Procyon are, by 4 %.
  - A star up to a pixel outside of a display is drawn there too, so across the border of two each has its share. Each pixel is hidden by its own depth: at the edge of a hill a star goes out by parts.
  - The four lie before the tone, so what is over the white stays white and is larger by a pixel.
- **Stars twinkle by physics**, `star_twinkle.glsl`, without any state, by the seconds and the number of the star.
  - *The theory*: an eye of 6 mm is far smaller than the spots of light on the ground, some 7 cm, so nothing is averaged over it and the formulas for telescopes do not hold. The spectrum of weak scintillation, saturated after Andrews and
    Phillips, over the turbulence of Hufnagel–Valley 5/7, 0.4 of it as over a good place, and a layer of the night by the ground for a seeing of 2″; Bufton's wind, 3 m/s below. Without that layer it gives
    an aperture under 5 cm a variance of 0.074 and 0.062, 30° and 17° from the zenith; on La Palma 0.033 and 0.075 were measured.
  - *What a display shows*, light averaged over 1/60 s at any rate of frames; the viewer's own eye averages over its 0.1 s after that. The deviation of the light, an eye on the ground:

    | elevation | 90° | 60° | 45° | 30° | 20° | 10° | 5° | 0° |
    |---|---|---|---|---|---|---|---|---|
    | theory, 1/60 s | 0.122 | 0.142 | 0.174 | 0.235 | 0.300 | 0.368 | 0.362 | 0.184 |
    | theory, 0.1 s | 0.045 | 0.054 | 0.067 | 0.092 | 0.121 | 0.156 | 0.170 | 0.165 |
    | here, 1/60 s | 0.12 | 0.14 | 0.17 | 0.23 | 0.30 | 0.36 | 0.38 | 0.39 |
  - *One layer that thins by e each 4500 m* is within 6 % of it on the ground down to 5°; from 3° up within 28 % to a height of 6 km, 37 % at 10 to 20 km. Turbulence times distance to the power 5/6 along the whole way has a closed form, and so
    it goes on under the level of the eye, down to the lowest place and up again, without a table. Out of the air only a star at the rim of the Earth twinkles.
  - *The height is over the sea.* A mountain of 3 km has a layer of its own by the ground, which a plane there has not: 0.12 for 0.07 overhead, not worth a setting.
  - *Low over the horizon it saturates*, and in truth it grows slower there, not weaker for the eye: at 0° the display swings twice too much, the 0.1 s of the eye by less than a fifth.
  - *Six sines*, each from a sixth of the spectrum, up to 28.5 Hz: 60 frames show them all. Of whole numbers of waves in 256 s, in the arithmetic of `uint`, so they are as fine after days. Averaged over 0.1 s they leave 42 % of
    the swing, the spectrum 38 % to 47 % from 90° to 5°. `exp(g − σ²/2)` keeps the mean, and the picture of a whole sky by 0.2 %.
  - *Colours* go through the air by ways that part by the 1.5 % of refraction between blue and red: they swing alike overhead, by 0.7 at 60°, 0.3 at 30°, each by itself under 20°. Here it is a shift of each sine by the angle the air bends.
  - *Planets* have a quarter: at 30° a disc of 5″ keeps 0.58, 10″ 0.40, 20″ 0.24, 40″ 0.13.
  - *Not taken*: the speed of the eye. The spots are centimetres wide, so from a car or a plane they go by hundreds of times a second, and by physics its stars would hardly twinkle.
  - *Sources*: D. Dravins, L. Lindegren, E. Mezey and A. Young, PASP 109, 173 and 725, 1997 (measurements by small apertures, colours, planets); L. Andrews and R. Phillips, Laser Beam Propagation through Random Media;
    J. Osborn and others, 2015, <https://arxiv.org/abs/1506.06921> (small apertures, eq. 6).
- **`starShare` is what gets to the eye**: less by the air, by clouds and smoke, nothing from under the horizon or behind the discs of the sun and the moon. Things hide stars by depth.
- **Only stars that the exposure can show are drawn**, by day none.
- **Their light goes out of the glow of the night**, 1.7·10⁻⁴ cd/m², for the eye alone; on surfaces it stays. Those of `prostor-stars` are 1.8·10⁻⁵ of it: the rest is the glow of the air and stars too faint to be seen one
  by one, the Milky Way among them, which stays even.
- **The dark side of the moon is lit by the Earth**, 0.5 cd/m² four days off the new moon, by the phase of the Earth and its albedo of 0.434.
- **The eye is used to the moon apart from the night around it.** By the numbers it is 500 to 60 000 times over the white of a screen by night, a white spot in a halo without a shape. `moonAdaptation` takes it towards the white:
  1 shows the face, the crescent and its dark side with no halo, 0 the numbers, 0.8 is the default. `white` is 1 / exposure. What the moon shines on is lit by the numbers in any case.
- **The edge of the moon and that of the sun go over a pixel**: at 640 × 360 a row of pixels that the sun left took 3 of 255 of the glare at once. The map of the moon is read as fine as the pixels are: at a field of 57° and 1280 pixels the moon is 7 pixels wide, and little of its face is seen.
- **In mirrors**: the moon is in a planar mirror, and in what a ray sees at a roughness of 0. Stars are in none: a mirror would need the pass once more.
- **Heavens stay a plain value of where bodies stand**, which is all that an eclipse asks; it needs finer formulas of the moon, now up to 0.37° off, and how large it is seen, which `Moon` has not.

The pass takes 0.004 ms at 1280 × 800 and 0.016 ms on three displays of 2560 × 1440 on the RTX 4080, 0.11 ms on the Steam Deck, 9600 stars (`tools/bench times --alone`, scenes `night-sky` and `night-sky-wide`, 2026-12-24). That they twinkle takes 0.001, 0.02 and 0.018 ms of the frame more.

## Tried and rejected
- Steps of a march by the square of distance, blind to the density: a fog of 100 m was 2 to 19 times too dark.
- The light of the air before a place as a share of that of the whole ray, without the air it takes: a bright line of up to 2 times along the horizon, where the
  length of a ray changes from metres to kilometres between two rows.
- 28 steps of a ray at any hour: under the horizon the shadow of the planet falls into them, and by a sun at −12° the sky over it was up to 81 % off, 22 % in the mean, in bands. Now they double every 4° down to −10°, `EyeTables.stepsFor`:
  2 % off at most, 2.5 at −14°.
- The light on a surface by the two halves of an octahedron in place of two arc tangents: 0.07 ms of a frame of 4.4 less, 0.15 of 7.5 by night, but 1.9 % off the integral at most in place of 1.1, and 1.8 with 2.4 times the texels.
- Heights over a flat ground for places and a ball for the sky: far things stand before a sky of another brightness.
- The sine of the sun's height by its root for the table of scattered light: 0.7° between columns at dusk, and steps of 2 % as the sun goes.
- A soft edge of the discs, a twentieth of the radius: 12 % too much light in a thin crescent.
- A lobe of a rough mirror as 128 points without width: several go over the horizon at once, and a wall that faces a low sun had a line at its height, 42 % within 0.05°.
