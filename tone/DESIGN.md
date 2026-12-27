# prostor-tone: how it is made

For who changes the module; how to use it is in `README.md`. Stands on `prostor-view`; knows no scene and no sky.

## DisplayCanvas
- `DisplayCanvas` holds a picture, the `Tone` and the `Meter` for one viewer and any number of windows; `CanvasImages` are its images for one set of windows and one kind of picture, made again for another. Whoever draws a frame by hand, or a second view, takes it without `prostor-engine`: `engine/DESIGN.md`, 2.
- **The images of the last picture stay until the next `begin` or `blank`** (`drawn`), when others are made for another size: a frame may come between in which nothing is drawn, and somebody asks for a picture in it. What is made and replaced in between goes at once.
  It costs no time. For a frame or two there are two sets of images, as there were while the new one was made; for as long as a window is away, if it got another size or other settings while it was. Where `look` makes them once more in the same turn, for what the frames of monitors hide, three.

## Mips of a picture drawn this frame
- **Each texel is the mean of what is under it, whatever the size**: within 0.004 of a chain filtered on the CPU, two and a bit texels each way where a side is odd. A chain of
  `list.blit` is the same for sides that halve evenly, but reads two texels only: at 201×101 it is up to 0.68 off.
- A screen of 640×360 with thin lines, seen 50 pixels wide by a head that moves 1 mm a frame: without mips 143 % of its light changes from frame to frame, with them 11 %, on the RTX 4080 (`LivePictureSuite` of the scene).
- Mirrors, a phone and gauges, six pictures from 200×100 to 640×360: 0.07 ms on the RTX 4080, 0.45 on the Steam Deck (by blits 0.09 and 0.21); one of 200×100: 0.009 and 0.022.
- In B10G11R11F each mip goes to the nearest step, for each cut off would be 0.6 to 3 % darker than the one before. A picture of another format or number of samples gets their pipelines by `HdrPicture.prepare`.

## Meter and EyeAdaptation
- `Meter` is the pass and what is on its way, `MeterReading` what the counts mean, on the CPU.
- **`Meter`** gives the mean of the logarithm of cd/m², without the darkest and the brightest tenth, by a histogram of 1024 bins, 20 a stop. All displays of a viewpoint are one
  view: a sample counts by its solid angle and by a Gaussian of 0.3 rad around the way ahead. The disc of the sun moves the reading of a picture by 0.02 %.
- **`brightBias` is the power p of the mean**, `(Σ w·L^p / Σ w)^(1/p)` over the same counts, the tenths cut away as before: 0 is the logarithm, by the same operations to the bit, 1 the plain mean of cd/m². It is counted from the
  mean of the logarithm, in bins: L^p is at most 2^51 there, and near 0, where all is a difference from 1, `expm1` and `log1p` keep it. Under 0 it would go to the dark, over 1 to the few brightest: neither is offered. No pass and no shader know of it.
  The street of the examples through a window of a third of the view in a black cabin, at 13:00: the road is shown at 0.25 of white by 0, 0.14 by a half, 0.11 by 1; without the cabin at 0.095 by 0. At 23:00 without the cabin, by the headlamps, 1 shows all
  2.4 stops darker than 0, and what they do not light is black (RTX 4080, 2026-12-26).
  What else stands on the reading: `spread` is of the counts and stays; `slowWithin`, `leastNits`, `nightFall` and `dayRise` take whatever is read, and at 1 that is more: lanterns that go by should swing it further, which was not measured, and a field with a bright sky
  comes over the 4000 cd/m² of `dayRise` sooner. The halo is among the counts, so at 1 a lamp near the middle of a night darkens more. A change goes to the eye by its own speeds, for it is another light to it.
- **With a `Glare` it reads the halo too**, as the eye is before both. Read without it, a road by moonlight with high beams ahead stayed white for ever: a place 9° off a lamp at 254 of 255,
  with it at 224 and less. The sun in view then darkens a noon by 0.2 stops, a low sun from 10 km by 0.7.
- A sample goes into two bins by its place between them, else a slow change of light goes by steps. The counts are whole numbers, so two runs are equal bit for bit.
- **`poll()` never waits.** It is of `inFlight` measures ago, always: not of the newest one done, or a run would depend on how fast the GPU was. 0 before the first.
- **A cut**, another place or hour at once: `meter.forget()` and `eye.jump()`, then `eye.follow(meter.await(), dt)` in the next frame. `await` is the last measure and waits for the GPU, `forget` makes
  that of the old place told by nobody. Without them the old light is in flight for two frames more and then left behind in seconds, white after a night. In a frame far too dark for what it
  shows, 16 times and more, the dark is lost in half precision and the reading too bright: ask the next one again. `AppEye.jump()` does all of this.
- **`EyeAdaptation`** is plain numbers. It goes to a reading in the logarithm, 63 % of the way in 0.7 s towards light and in 4 s towards the dark while it is far, the same at any number of
  frames. A real eye takes minutes to get used to a night (Pattanaik et al., 2000: 110 s for cones, 400 s for rods); nobody would wait for that.
- **`toLight`, `toDark`, `slowWithin`, `leastNits`, `dayTone`, `nightFall`, `dayRise`** are set between any two frames. A speed changes the rest of the way and nothing jumps; a tone is seen at once, so a program that
  wants no step moves it by little.
- **`leastNits`** is the darkest it gets used to. The meter leaves the brightest tenth out, so before a street with lamps in a black night, most of it black, the eye goes to the black and burns what is
  lit: such a program sets some 1 cd/m². By default it changes nothing, for no number is right for all: a road by the moon reads 0.0002 and is black at 0.1. Nor does the light part tell a night with lamps from
  a day: the brightest tenth starts 6 to 33 times over the reading there, 13 times by a low sun.
- **`slowWithin`, 2 stops: nearer than that to the light it sees the eye slows down**, with the square of what is left, to a speed of 10 s, so the lanterns of a street do not carry it with them. There is
  no zone where it stands: a slow dusk has no step, and what stays it is used to in half a minute. 0 is an eye as quick to the end. Of the exposure, in stops, the example's drive at 23:00,
  12 m/s past a lantern each 30 m, where the reading goes from 0.057 to 0.43 cd/m² (RTX 4080, 2026-12-24):

  | `slowWithin` | swing from behind | from the seat | out of a tunnel, off after 1, 3, 10 s | into it, 1, 3, 8 s | furthest behind a dusk 200 times too fast |
  |---|---|---|---|---|---|
  | 0 | 0.43 | 0.21 | 0.31, 0.02, 0 | 1.5, 0.9, 0.3 | 2.1 |
  | 2 | 0.22 | 0.07 | 0.90, 0.54, 0.20 | 1.7, 1.2, 0.6 | 2.2 |
  | 3 | 0.16 | 0.07 | 1.12, 0.73, 0.29 | 1.8, 1.4, 0.8 | 2.6 |
- Rejected: 1 stop, 0.37 from behind; the square without the least speed, 0.5 stops off half a minute after a change of 1; the first power, 0.25. A colour needs none of it: lanterns move its reading by 0.24
  of `shorts`, and in 10 s to 63 % the eye goes with them by 0.01. With `leastNits = 0.3` that street swings by 0.07 without it, with 1 not at all.
- **With `leastNits = 1` there are no stars** and a field without lamps is black: a clear night without the moon reads 0.00012. A game with both sets it by place, 1 in the town and 3e-4 outside.
- A grey card is shown as 0.18 of white by day and darker under 3 cd/m²: 0.062 by a full moon, 0.02 without one. `nightFall = 0` makes a night as bright as a day.
- **`dayRise`, 0 by default, is the same upwards**: over 4000 cd/m², more than a field with some sky reads at noon, the grey goes up as (nits / 4000)^`dayRise`, to 0.6 of white, from where `EyeTone` bends by default; by `highlightsFrom = 0.3` such a cloud is shown at 0.51.
  Without it an eye among clouds of 10 000 to 25 000 cd/m² shows them as grey as a road. With 0.6 they are 0.31 to 0.54 of white, and nearly nothing changes over the ground. On a display for HDR
  the bound is of white too, 122 cd/m²: a cloud that fills the view does not dazzle, what shines over it goes up to the peak.
- **An even view is measured by the light of its hour, `fieldNits`, and not by noon.** Inside a cloud all around is as bright as a white card would be there, 4 000 to 14 000 cd/m² by a sun of 11°, but against 4000 it was shown
  as 0.18 to 0.35 of white, a dim brown room. `Meter.spread`, the stops between the darkest and the brightest tenth, tells it: 0.1 to 0.6 in a cloud, 2.1 to 4.4 in views from outside; up to 0.9 is even, from 1.6 on is not.
  A dark sea straight below is even too, 0.84, but no brighter than a field. By the hour alone every picture of a low sun would be brighter. A program that sets no `fieldNits` sees no change.
- It comes in the time of `toLight` and goes in that of `toDark`: with `toLight` for both a ragged rim made the picture darker and lighter by a stop within a second.

## The colour of light
A white card at 17:00 is beige, by a low sun orange. An eye gets used to that in part, how far is the program's to say: `colorShare`, 0 by default, which changes no bit and costs nothing; at 1 white is white in any light.
- **`LightColor`** is the colour without the brightness: logarithms of the ratios of cones, by CAT16. There hot bodies, the sun through any air and the sky lie near one line, 0.039 off it,
  rms, and a leaf is 0.36 off; by Bradford 0.106.
- **`meter.color` is not the mean of the picture**: a wood would turn grey. It is the mean of what is near that line, by the weights of the brightness, without the sky, which is where the
  depth is 0: a blue sky and a sunset are no white things. It resolves the depth for that. Under 3 % of the view tell nothing, and the colour stays what it was.
- Tried on 40 pictures, a street, a cabin, a wood, a red car, a red and an ochre wall, a sky, smoke, at five hours from noon to dusk: how far the reading is from the light there is, rms, in stops of
  blue: the mean of all pixels 0.46, worse than to do nothing, 0.40; near the line 0.25; without the sky 0.22, at noon 0.39, 0.23 and 0.10. The light of the sky and the sun alone, as
  an `Environment` has it, knows no lamps: under those of 2200 K it is over 2 stops off, and the light of the sky is on the GPU only.
- **What it cannot tell**: paint on the line. An ochre wall over all the view turns grey, 0.2 stops at noon. And light off it: what stands in green neon stays green. A program that knows its light gives it.
- **Trap**: the first of `lights` is the sun alone, and a card in it has the sky too. At 17:00 the sun is 0.30 stops short of blue and the card 0.17, by a sun 3° high 1.9 and 1.0:
  given the sun alone, an eye takes the card for blue. `set` changes a `LightColor` as the sun moves, without a new one.
- **By a low sun there are two lights**, that of the sun and that of the sky, and one white, the mean of what is before the eye. Smoke in the sun over all the view is near white at 1 and shadows deep blue; on a
  street whose ground has the sky alone, 0.2 stops are read where the sun is 1.0, and a card in the sun stays orange at 1.
- **`toColor`**, 10 s for 63 % of the way: a real eye takes about a minute, and a quick one would show how the reading changes as the head turns, by 0.1 stops at noon. The first is taken at once.
- `EyeTone` applies it before the curve to the light of cones alone, so a night gets no colours by it. The brightness of a white card in the light stays, to 0.3 % at a half.
  The halo of a glare is of the same light as its lamp, so it changes with it. `PlainTone` knows nothing of it.

## Glare
- **An eye scatters a tenth of the light farther than 1°**, by the function of the CIE (135/1-6, 1999): `EyeGlare`, for an age and a colour of the iris. It is no effect of a lens:
  no streaks, no ghosts, no threshold to tune. From 5° on the veil at 70 years is twice that at 25, at 90 four times; of light blue eyes a tenth more than of brown ones.
- **`glare.eye` may be another between frames**: only the shares of the levels change, numbers that each list takes with it, so nothing waits and no image is made anew. The frame of a change counts them for 0.1 ms, the first ones for 1 ms.
- **Only what the screen cannot show is moved**, out of its pixel into the halo: the rest it does show, and the eye before it scatters that by itself. On sRGB that is what is over white.
- **It is laid by angles**, on a map all displays share, so it goes over a seam without a step and is the same at any resolution, to 1.2 %. A lamp has a halo of as many degrees at
  a field of view of 30° as at 60°, to a tenth of its width, at any strength.
- Each pixel gives to four texels of the map by its place between them: no light is lost, and a lamp smaller than a pixel does not flicker. An eighth of a pixel changes its veil by
  0.6 % at most.
- Against the formula: 0.72 to 1.38 of it nearer than 16 pixels, 0.83 to 1.09 from there to 20°. Farther out up to a third is missing: what went over the edge of all displays
  does not come back.
- **Trap**: a lamp that leaves the picture takes its halo with it. Nobody has drawn what is out there: the `border` of `prostor-engine` draws some of it.
- **`glare.strength`**, set between two frames, is what the halo is multiplied by, for the tone and the meter at once; nothing is made anew. 1 is the eye by the CIE, 0 is no glare and
  costs nothing, up to 100 is for looks. Above 1 a lamp gives more of what its screen cannot show, until at 3 for pixels of 0.16° or at 1.5 for 0.05° nothing is left: it is
  at the peak then, never darker, and what the halo gets beyond that is light out of nothing.
- **What strength to take**, by pictures of a street: at dusk shop windows and lanterns 5 to 50 times over white are seen to shine at 3, at 10 all the street is under a veil; lamps by
  day need 10. **By night the eye gets used to the halo itself**, so from 0.1 to 10 high beams ahead look nearly the same, and 10 hides the lanterns: to see the road beside them
  takes 0.01 to 0.03.
- Tried: a second number, how narrow the halo is. Narrow at 10 looks as the eye's own shape at 3, with a little less veil far off. Not worth a setting, and neither is a threshold.
- Tried and taken out: a halo that dies away in time, one level of the pyramid kept from frame to frame, 0.005 ms at 7680×1440. It took 32 to 80 % of the flicker out of the halos of small reflections,
  but whatever moves or turns drew its halo out, and that looked like an artefact at 0.02 s already.
- One `Glare` is for one viewer: with pictures of two sizes by turns it would make its images anew each time. The map stays while the displays keep their places to each other.
- Tried: widening the levels with one tap instead of four gave square halos.

## EyeTone
- On a screen whose peak is white: straight up to a knee k, 0.6 of it, so a mid-tone is a number; above it `1 − (1 − k)² / (x − 2k + 1)`, with the same slope at k, white only at infinity.
- **The knee is `highlightsFrom`**, 0.2 to 0.9. From 0.2 up the grey of a day, 0.18, is not touched; at 1 the slope would break and all over the peak be one patch, at 0.9 it is nearly so. Three numbers of the push: no pipeline, no image; the time was not measured.
  Sunlit clouds of 11 500 to 25 700 cd/m², in 255ths, by the curve alone, in grey:

  | white is | 0.9 | 0.6 | 0.45 | 0.3 | 0.2 | 2000 cd/m² beside them |
  |---|---|---|---|---|---|---|
  | 18 000 cd/m², about a cabin with `brightBias = 1` | 209 to 253 | 209 to 240 | 202 to 231 | 192 to 222 | 185 to 216 | 94 by all |
  | 10 000 cd/m², about the same with 0 | 252 to 254 | 235 to 247 | 226 to 242 | 216 to 236 | 209 to 231 | 124 by all |

  So it gives a cloud more steps only where it is burnt out, 12 to 20 of them; else it takes the white away and leaves the steps, 31 to 30.
- **It is of the peak, so of `peak / white` whites**: on HDR of 1000 cd/m² 0.3 begins at 300, over paper, and those clouds, 130 to 290 cd/m², are the same by 0.3 and by 0.6. On one of 400 it begins at 120 and they do change.
- **At 0.6 no bit is another than with the constants before** (4 million numbers, `Rgba8`, 10 bits, PQ and floats, RTX 4080 and llvmpipe, 2026-12-26), because the push has what the drivers made of them: the pole as a difference of two floats, the square
  from doubles. Counted in the shader from the knee 6 of 4 million bytes changed.
- **Hue**: a mean, in Oklab, of the curve on the largest channel, which keeps hue, and of the curve on each channel, which goes to white; the brighter, the more of the second. So
  gold turns by 14° at most and then whitens. PlainTone keeps the hue and is a flat yellow there.
- **A lamp of nearly one primary** goes from its colour by a light one to white. By each channel alone (1, 0.03, 0) had a yellow core, which reads as an indicator, and (1, 0, 0) was a flat red patch for ever. So for the
  curve on each channel, and there only, both channels under the largest go as the least one and 0.01 of the largest: wholly where the second is under 0.02 of the largest, not at all from 0.12 on, smoothly between.
  Before one's own headlamps a stop lamp of 8000 cd/m² is a nearly white lens in a red halo (scene `stop-lamps`). A sunset, fire and gold have more of their second channel and are the same to the bit. At 7680×1440 no cost was seen: 0.196 ms, +0.2 % ± 0.4.
- **Pure amber, cyan and magenta** stay as they were, flat patches. Taking the least channel for 0.004 of the largest at least would whiten them from 50 times over white on, but with them the cores of sodium lanterns, by 40 of 255 in blue.
- Rejected: a mix with white in Oklab by the same share. Where it ended a light with less colour was whiter than one beside it with more, and then again less: a border in an even gradient. Judging by the least channel, not
  the second, would take the yellow out of a low sun, whose blue is as little as that of a lamp.
- More light is never darker, but for 0.2 % in a very bright yellow at night. With a smooth step from rods to cones a blue lost 43 % on the way.
- **A night**: rods see no colour and hardly any red, and take over from cones by halves at 0.16 cd/m². Their light is shown blue-grey: that is a look, not a measurement.
- **Which of them see is told by the light of the source**, not by what the glare leaves of it in its pixel or lays beside it: tail lamps far off are red and a bright star has its colour in a
  black night. By the light in each pixel the halo of a red lamp of 0.5 cd/m² was blue-grey.
- Compared on random colours up to 64 times white, by the turn of hue: this 9.3° rms, GT7 (Polyphony Digital, MIT) 12.0°, AgX 5.4°, Khronos neutral 3.4°. GT7 put a hard white ring
  around an evening sun; the last two whiten early or late and give no number for a mid-tone. Holding hue strictly made a sunset flat salmon. No code of theirs is here.
- **`hidesBands`** adds half a step of the signal, 8 bits or 10, in a pattern that stands still on the screen. It is off by default, for it is noise, though it stands still (decision 22). One step in a night
  sky is 3.8 % of its light, in bands of 21 pixels. After a blur of 5 pixels the error is 0.19 of a step without the pattern, 0.04 with it, 0.01 in 10 bits.

## Screens
- **`Screen`** is plain numbers: what is sent, white paper, the peak, and what a player corrects. A change between frames costs nothing: no pipeline and no image unless the signal changes.
  A neutral one is the picture without any, bit for bit. Each display has its own; the exposure is one for all, for the eye is one.
- **One curve for all screens**, of the peak: `peak × curve(light / peak)`. A mid-tone has the same cd/m² on sRGB of 203 and on HDR of 1000; what is over the knee, 0.6 of white, there goes on
  straight to 0.6 of the peak here, and the rest bends below it. So HDR is no brighter, only what shines is.
- **203 cd/m² for paper** is ITU-R BT.2408, where a game and a film agree. In a dark room it is much: `white` is the brightness a player sets.
- **Brightness of an sRGB screen is `white / peak`**, nobody knows its cd/m². Of two monitors the brighter is given less `white`, and what it is dimmed by is room for lamps. Over 1 is for a dim one.
- **`gamma` and `black`** act on the sRGB code of a light, in HDR too, so they mean the same everywhere. `black` lifts by `b × (1 − code)⁴` (ITU-R BT.2390): nothing dark is lost, nothing
  bright changes. `red`, `green`, `blue` only take away, so white is never cut.
- **`saturation`** is there for panels of P3 or wider that are sent sRGB: 0.85 halves the error of colours there, 0.0238 to 0.0115 rms in Oklab.
- **The peak is asked of the player and not of the system**: the OLED Steam Deck calls itself a screen of 497 cd/m² without HDR, and it has 1000 with it. `AppSettings` of `prostor-engine` keeps
  a `Screen` for each display.
- **`ScreenChart`** is the picture to set them by; it is a `Tone`, so `canvas.tone = chart` shows it. Its three parts and its edges are told at the class. **Trap**: it is to be seen pixel by pixel; a scaled one lies about gamma.
- **`MonitorChart`** is the other picture for a player: rings and lines by the angles from the eye, to check where monitors stand, `MonitorRig` of `prostor-monitors`.
- **Glare**: what goes into the halo is what is over the peak of the screen *the lamp stands on*, since that screen shows the rest and the eye scatters it by itself. A halo that goes over a seam is
  the same light on both.
- **`Hdr10` or `ScRgb`**: the first is 4 bytes a pixel, and its 10 bits are much finer in the dark than sRGB's 8: a step at 1 cd/m² is 1.9 % of the light against 8.4 %. The second is 8 bytes, has no steps to
  see, and blends panels in light, not in code. sRGB in 10 bits has 2.1 % there: **`Srgb10` ends the bands of a night where HDR is not**.
- **Nobody has seen HDR of this with eyes yet.** Tests read cd/m² back from the image: that a display does the same with them is its word.

## PlainTone
- **Exposure is in the picture already.** The pass multiplies `picture.resolved` by 2⁶, 1 / `HdrPicture.white`, and knows neither cd/m² nor `exposure`. 1 is the
  white of the screen: what `Exposure.ofEv100` calls saturated.
- **The curve**, on a screen whose peak is white: straight up to 0.8, above it `0.8 + 0.2 × (1 − exp(−(x − 0.8) / 0.2))`, which goes on with the same slope and never reaches 1. It is applied to the
  largest channel, the others follow in proportion, so the hue stays. Below 0.8 a pixel is a number a test can foretell: that is why it is this one and not a filmic
  one. Its fault is known: a very bright red lamp stays red and never turns white.
- **sRGB is written by the shader** into plain `Rgba8`. `list.show` is a blit, and a blit between an sRGB and a plain format converts; so both ends stay plain.
- NaN and infinity become magenta: a mistake must be seen, not spread. They are found by the bits of the exponent, for a driver may take `isnan` away.
- **`shown` of `draw` is as large as the picture and has as many layers**, else it is refused: layer i goes into layer i in one pass, and displays side by side are one picture
  here. `Rgba8Srgb` is refused, it would encode twice. `Bgra8` will do as well; HDR takes 10 bits or floats.
- The first `draw` into an image makes its pass, later ones find it; those of closed images are dropped when another is made.

## Time
ms of the GPU by `PictureBenchmark`, 2026-12-24. Both were idle before the run, the machine of the 4080 under a load of 29:

| | 4080, 1280×800 | 4080, three of 2560×1440 | Steam Deck, 1280×800 |
|---|---|---|---|
| `PlainTone` | 0.007 | 0.061 | 0.12 |
| `Meter` | 0.024 | 0.026 | 0.18 |
| `Glare` | 0.060 | 0.37 | 0.81 |
| `EyeTone` | 0.020 | 0.18 | 0.30 |
| … for `Hdr10` | 0.020 | 0.19 | 0.34 |
| … with gamma, black, saturation and shares too | 0.025 | 0.23 | 0.48 |

- The colour of light takes 0.01 ms more at 1280×800 and 0.09 on the three displays, 0.055 of them to resolve the depth, on the RTX 4080; and 4 bytes a pixel for that depth, 44 MB there. With one sample a
  pixel, or by a light that is known, it is neither resolved nor kept. Not measured on the Deck.
- Four fifths of the glare on the Deck go into the finest level, which reads 16 to 30 pixels for each texel. With 16 at most it takes 0.70 ms and loses light: not worth it.
- A warm frame of all of them allocates nothing, while the viewer moves too (`EyeAllocationSuite`). `Glare` keeps images of a third of the picture's pixels, 8 bytes each.
