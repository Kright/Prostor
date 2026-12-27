# prostor-tone

From an `HdrPicture` in cd/m² to what a screen shows, as an eye would see it and not a camera: it gets used to the light, is dazzled by a lamp, sees grey at night. Also screens of HDR and what a player corrects of
their own, and mips of a picture drawn this frame. It knows no scene and no sky. How it is made, measured and what was rejected: `DESIGN.md`, for who changes this module.

**With `ProstorApp`** all of it is an `AppEye`: `val eye = new AppEye(app)` before the loop, `eye.follow()` in each frame, `eye.jump()` at a cut; the numbers below are fields of `eye.adaptation`, `eye.glare`,
`eye.tone` and `eye.meter`, or of `app.settings` (`engine/README.md`, 6). Without an `AppEye` nothing follows the light.

## By hand
```scala
val picture = scope(new HdrPicture("main", width = 1280, height = 800))
val shown = scope(new VulkanImage(VulkanImageInfo("shown", VulkanFormat.Rgba8, 1280, 800, target = true)))
val glare = scope(new Glare(glsl))
val meter = scope(new Meter(glsl, glare))
val eye = new EyeAdaptation
val tone = scope(new EyeTone(glsl, glare))                           // or new PlainTone(glsl), and none of the other three

for (_ <- 0 until 4) {
  frames.await()
  picture.exposure = eye.follow(meter.poll(), seconds = 1.0 / 120)   // or a number: nothing follows the light by itself
  frames.frame { list =>
    list.render(picture.cleared)(render => ())                       // the passes that draw
    picture.resolve(list)
    tone.prepare(list, viewpoint, picture)                           // the glare
    meter.measure(list, viewpoint, picture)
    tone.draw(list, picture, shown)                                  // one triangle over the whole of `shown`
  }
}
VulkanPng.save(shown.whole, Path.of("target/pictures/frame.png"))    // in a window: list.show(shown.whole, surface), in the frame
```
`PictureReadmeSuite` compiles and runs it.

## All there is
```scala signatures
new EyeAdaptation
eye.follow(seen, seconds, spread = Double.PositiveInfinity): Double             // the exposure for picture.exposure; spread: meter.spread, if there is a dayRise
eye.jump()                                                     // to another place or hour: the next light is taken at once
eye.toLight = 0.7; eye.toDark = 4.0                            // s in which it goes 63 % of the way
eye.slowWithin = 2.0                                           // stops: nearer than this to the light it slows down, so lanterns that go by do not carry it with them
eye.leastNits = 1e-5                                           // cd/m², the darkest it gets used to
eye.dayTone = 0.18; eye.nightFall = 0.2                        // a grey card by day, of white; 0: a night is as bright as a day
eye.dayRise = 0.0                                              // 0.6: clouds and snow in the sun are white, not grey as a field is
eye.fieldNits = 4000.0                                         // cd/m² of a field by the light there is now: by a low sun the inside of a cloud is white too
eye.colorShare = 0.0; eye.toColor = 10.0                       // how far it gets used to the colour of light, 0 to 1; s

new Meter(compiler, glare: Glare | Null = null, width = 0.3, inFlight = 2)      // width: radians around the way ahead that count
meter.measure(list, viewpoint, picture)
meter.poll(): Double                                           // cd/m² of inFlight measures ago; never waits; 0 before the first
meter.brightBias = 0.0                                         // 0 to 1: how far what is bright outweighs what is dark; 1 for a sunny road seen from a dark cabin
meter.forget(); meter.await(): Double                          // for a cut; await waits for the GPU
meter.spread: Double                                           // stops from the darkest tenth to the brightest: under 1 for the inside of a cloud
meter.readsColor = false; meter.color: LightColor | Null

new Glare(compiler, eye = EyeGlare())                          // `glare.eye` is set between frames too
EyeGlare(age = 25, pigmentation = 0.5)                         // years, 0 to 120; 0 black, 0.5 brown, 1 blue, 1.2 light blue: old and light eyes scatter more
glare.strength = 1.0                                           // 0 is none and costs nothing, up to 100

new EyeTone(compiler, glare = null, hidesBands = false)
new PlainTone(compiler)                                        // no eye: a pixel is a number a test can foretell
tone.highlightsFrom = 0.6                                      // 0.2 to 0.9 of the peak: brighter light is bent to fit under it; 0.3: sunlit clouds are less white
tone.prepare(list, viewpoint, picture, screens = Screen.allNeutral)             // the glare; of PlainTone nothing
tone.draw(list, picture, shown, screen = Screen.neutral)
tone.drawPart(list, picture, shown, x, y, screen = Screen.neutral)              // displays side by side in one picture, a window for each

Screen(signal = VulkanSignal.Srgb8, white = Screen.paper, peak = Screen.paper, black = 0, gamma = 1, saturation = 1, red = 1, green = 1, blue = 1)
new PictureMips(compiler)
```
- **`shown` is a plain `Rgba8` or `Bgra8`** as large as the picture and with its layers; for HDR 10 bits or floats, `signal.format`. An sRGB format is refused, it would encode twice.
- 1 of a tone is white paper, `Screen.paper` = 203 cd/m². Up to 0.8 of white by `PlainTone` and `highlightsFrom` by `EyeTone` nothing is bent.
- NaN and infinity come out magenta.
- Everything may be changed between two frames: numbers, the `Tone`, the `Screen`, a picture of another size, samples or format, for the reading is in cd/m² and does not jump. Only another signal
  of a `Screen` makes new pipelines.
- One `Glare` and one `Meter` for a viewer, whatever number of displays; they are closed by who made them.

## A pass of your own among these
**All that is light goes into `picture.kept` before the last `resolve`.** The glare, the meter and every tone read `picture.resolved` and nothing else: so what you draw there dazzles, the eye gets used to it, and
a png has it. In an app that is the body of `app.draw`. A pass that has to see the picture, hot air, water, a glow of its own, resolves what there is by then and draws over it:
```scala
picture.resolve(list)                                                // as often as there are such passes
list.blit(picture.resolved.whole, behind.whole)                      // an image like it: with one sample `resolved` is what `kept` draws into
list.render(picture.kept) { render =>                                // of several displays: into the rectangle of each group
  ripple.draw(render)(RipplePush(behind.whole.texture, linear))
}
picture.resolve(list)
tone.prepare(list, viewpoint, picture)
```
```scala
val overAll = VulkanPipelineState(depthCompare = VulkanCompare.Always, depthWrite = false)
val ripple = scope(new CoveringProgram("ripple", fragment, glsl, overAll))
```
```glsl
vec2 at = gl_FragCoord.xy + vec2(8.0 * sin(0.1 * gl_FragCoord.y), 0.0);
vec2 size = textureSize(sampler2D(textures[push.behind], samplers[push.linear]), 0);
vec3 stored = textureLod(sampler2D(textures[push.behind], samplers[push.linear]), at / size, 0.0).rgb;
color = vec4(inFormat(stored), 1.0);                                 // what was read is in units of the picture; light in cd/m² goes through `toFrame`
```
- `CoveringProgram` of `prostor-glsl` draws one triangle over all; without that state it covers the background alone, for it lies infinitely far.
- **Nothing draws into `picture.resolved`**: the next `resolve` writes over it, and with one sample it is not another image.
- After `tone.draw` `shown` holds what the screen is sent, not light: a pass over it writes by `onScreen` of `ToneGlsl.screen`, and neither the glare nor the meter knows of it.

## The colour of light
An eye gets used to a beige noon in part; how far is yours to say. At 0 nothing is computed, at 1 white is white in any light.
```scala
eye.colorShare = 0.5
meter.readsColor = eye.colorShare > 0
tone.white = eye.followColor(meter.color, seconds)                   // or a light that is known: LightColor.of(Illuminance(400, 200, 60))
```
An ochre wall over all the view turns grey by it, and what stands in green neon stays green: a program that knows its light gives it. The first of `lights` is the sun alone: given that, a grey card, which has the sky too, looks blue.

## Screens
```scala
val surface = scope(new VulkanWindowSurface("main", window))
surface.asked = VulkanSignal.Hdr10
val mine = Screen(VulkanSignal.Hdr10, peak = 1000)                   // Screen.parse of a file, sliders of a menu
val shownIn = VulkanSignal.values.map(signal => scope(new VulkanImage(VulkanImageInfo(s"shown/$signal", signal.format, 1280, 800, target = true))))

surface.acquire(vsync = false)                                       // each frame; now it is known what the window takes
val screen = mine.sent(surface.signal)                               // sRGB where there is no HDR: surface.refusal tells why
val into = shownIn(surface.signal.ordinal)
surface.tellLight(screen.peak, screen.black)
device.queue.run("frame") { list =>
  tone.prepare(list, viewpoint, picture, ArraySeq(screen))
  tone.draw(list, picture, into, screen)
  list.show(into.whole, surface)
}
```
`ScreenReadmeSuite` compiles and runs it; `ProstorApp` does it by `app.settings`.
- **HDR is no brighter, only what shines is**: a mid-tone has the same cd/m² on both. `white` is the brightness a player sets; `peak` is asked of the player, for systems lie.
- `gamma` and `black` lift the dark, `saturation` = 0.85 is for wide panels that are sent sRGB, `red`, `green`, `blue` only take away.
- **`Srgb10` ends the bands of a night where there is no HDR**; `hidesBands` does it by a pattern that stands still.
- `ScreenChart` is the picture to set these by, seen pixel by pixel, `MonitorChart` the one for the places of monitors: each is a `Tone`, `app.canvas.tone = chart`.
- A png is of sRGB: `VulkanPng` takes `Rgba8`, so for a file the picture is toned once more, for `Screen.neutral`.

## Mips of a picture drawn this frame
A mirror, a screen in the world, a picture of the program: whoever reads it smaller than it is reads its mips, else text on it shimmers.
```scala
val screen = scope(new HdrPicture("screen", 640, 360, mips = true))  // or any VulkanImage with mipLevels and target
val mips = scope(new PictureMips(glsl))                              // one for all pictures

screen.resolve(list)                                                 // after the passes that draw it
mips.fill(list, screen.resolved)                                     // before who reads screen.resolved.whole.texture
```
Light is averaged, not its code: of an `Rgba8Srgb`, or an `Rgba8` with it among its `viewFormats`, as pictures for a screen are. They are a third more memory. Not filled in a frame, they are those of the last one that did.

## What it costs
| ms of the GPU | RTX 4080, 1280×800 | three of 2560×1440 | Steam Deck, 1280×800 |
|---|---|---|---|
| `PlainTone` | 0.007 | 0.061 | 0.12 |
| `Meter`, `Glare` and `EyeTone` | 0.10 | 0.58 | 1.3 |
| the colour of light | +0.01 | +0.09 | not measured |
| mips of one picture of 200×100 | 0.009 | | 0.022 |

Nothing is allocated in a frame. **Faster**: without the glare, `glare.strength = 0`, more than half of it is gone. The colour of light keeps 4 bytes a pixel more, for the depth.

## What to know
- **A night with lamps burns out** what they light: the eye gets used to the black around. `leastNits` some 1 cd/m² in a town; then there are no stars and a field without lamps is black, for which 3e-4 is right. The table by places: `engine/DESIGN.md`, 5.
- **From a dark cabin a sunny road is burnt out**: each part of the view counts by its size. With `meter.brightBias = 1` it does by its light too, the plain mean of cd/m².
  **Not by night**: at 1 lamps make black what they do not light, so a game changes it by the hour.
- **Clouds in the sun are too white**: `tone.highlightsFrom = 0.3`. From a cabin, with that bias, 209 to 240 of 255 go to 192 to 222, the road stays.
  On HDR of 1000 cd/m² 0.3 of the peak is 1.5 times white paper: such clouds stay.
- **A cut** without `jump` is white for seconds after a night. By hand: `meter.forget()` and `eye.jump()`, then `eye.follow(meter.await(), dt)` in the next frame.
- A lamp out of the picture takes its halo with it: the `border` of `app.settings` draws some of what is beside.
- **`strength`**: at dusk lanterns are seen to shine at 3, at 10 all the street is under a veil. By night the eye gets used to the halo itself: to see the road beside high beams takes 0.01 to 0.03.
- `PlainTone` keeps the hue: a very bright red lamp stays red.

## A tone of one's own
`tone.frag`, `eye_tone.frag`, `srgb` and the passes of the glare and the meter are replaced by name (`glsl/README.md`, "Shared GLSL"). A `Tone` with data of its own is a class of the
program: `ShownPasses` keeps its passes, `GlareReader.write` gives the address of the glare of the engine for `withGlare` of `ToneGlsl.glareSeen`, `onScreen` of `ToneGlsl.screen` encodes by
`screen.data`, `gainOfLongs` and its like of `LightColor` are for `ToneGlsl.cones`. `GreenTone` among the tests of `prostor-engine` is one.
- **What is to change the picture on every screen goes into `screen`**: its `onScreen` is the last step of all tones, from light, 1 for white paper and up to the headroom, to the signal.
- **`srgb` is the code of an sRGB screen alone**: one of HDR never calls it, and `gamma` bends by the standard curve whatever stands there.
- **`tone.frag` and `eye_tone.frag` are whole shaders**: a text in their place has to end by `onScreen(push.onto.at[0], light)` too. One that writes sRGB is right for `Srgb8` and `Srgb10`
  alone: its 1.0 is 10 000 cd/m² in `Hdr10` and 80 in `ScRgb`, so its program does not ask for them.
