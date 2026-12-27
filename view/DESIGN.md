# prostor-view: how it is made

For who changes the module; how to use it is in `README.md`. No passes of its own but the lines and the resolve. Stands on `prostor-glsl`, `pga3d`, `pga3dgeom`; knows no scene, no model, no files.

## Who looks
- **A camera looks along +z of its pose with y up**, as a model of glTF faces, so a camera with the pose of a car looks ahead. Right is then −x.
- **A `ViewGroup` is what is drawn at once into one rectangle.** One camera, or n eyes: camera i goes into layer i by multiview. Three monitors are three groups side by
  side in one picture. Shaders read `views.at[gl_ViewIndex]` always; it is 0 for one camera.
  A rectangle without pixels is refused: a minimized window gives no group.
- **`viewpoint.withBorder`**: where two groups have a place between them each takes half of it at most.
- **`position` is what matters, the cameras are who looks.** LOD, origin, sun boxes and lamps follow the position. A detached camera of an editor keeps the position and
  moves the camera; far from the position floats grow coarse, 1 mm at 10 km, and near things tremble. `forecast`, metres to where the position will be in a second, is
  read by `WorldStreamer` of `prostor-loading`: what lies ahead comes in time.

- **A mirror is looked through from behind**: its rectangle, whose normal is towards the viewer, is turned over, else `through` refuses the reflected eye. `near` at
  the glass cuts off what stands behind it. The picture is read at `1 - x`, `x` being counted along `halfRight` of the glass:
  ```scala
  val mirrored = Camera.through(glass.copy(halfRight = -glass.halfRight), eye = glass.normalizedPlane.sandwich(eye).toPoint)
    .copy(near = eye v glass.normalizedPlane)
  ```
- **`Displays` agree at the seams by themselves**: there is a camera through each, and neighbours share an edge, or a `gap` between them hides what is behind it, and a car goes on straight beyond it. Only ratios
  matter while the head stays at zero. `hidden` gives strips of what is between neighbours, for a lamp there whose halo is seen on both sides.
- Two cameras of OpenXR in one `ViewGroup` are a headset, drawn into a picture of `layers = 2`; `position` is between them.

## The two places of conventions
- **The y axis is flipped by the viewport of `prostor-vulkan`** and nowhere else. All matrices, planes and shaders have y up. Rows are counted from the top in
  `Camera.towards` and in the rays of `GpuView` only.
- **Depth is reversed and infinite by the matrices of pga3d**: 1 at `near`, 0 at infinity, D32F. `HdrPicture` clears it to 0; the comparison is the default of
  `VulkanPipelineState`. A step is 11 mm at 100 km for `near` 0.1.
- **`ClipMatrix` has the products and planes of `Pga3dViewMatrix4d` a second time**, written into a matrix there is, for `Camera.toClip`, the planes of `CullView`, maps of the sun and of lamps; `ClipMatrixSuite` holds
  them to the library bit for bit. The library's own were tried, 2026-12-25, and refused by the allocation suites: 0.5 KB more a display for `toClip`, as much for `viewVolume` and 0.3 for `preimage` alone, 1.8 to 2.2 KB
  a frame of the sun, where there was nothing. With vectors in place of numbers a face of a lamp leaves 1.4 KB a frame.

## Units and the picture
- Lux, candela, cd/m² in `Float` everywhere on the way. **`toFrame(nits, scale)` is the last line of every shader that writes a picture**: it multiplies and clamps by
  the largest channel at 32 000, which keeps the hue and leaves room for adding. `fromFrame` is its reverse. 1/π stands in `brdf` only.
- **The picture carries its scale**, so a mirror or a cached picture drawn at another exposure is read rightly: × `now.scale / its.scale`. `exposure` is set before the
  first pass of a frame. It is a field, not a new value a frame: an owner of images must not have copies.
- Memory: 48 bytes a pixel for four samples and 8 for the result. 1280×800: 57 MB. 7680×1440: 531 + 88 MB: for a card of 4 GB there can later be a picture a display
  over one common set of samples.
- **Another size is another picture**: close the old one, lists that draw into it finish. Pipelines stay, for the formats are the same. With one sample a pixel
  `resolved` is `color`, `resolvedDepth` is `depth`, and both resolves do nothing.
- **B10G11R11F is for weaker machines**: half the bytes, no alpha (`Premultiplied` and `Add` never read it back), a step of 0.8 to 1.6 % in red and green and
  1.6 to 3.1 % in blue against 0.1 %; what is negative becomes 0. **Cards cut off what does not fit a step**, which darkens by 0.6 to 3 %, so `toFrame` goes to the
  nearest step itself and there is nothing left to cut; `inFormat` is that step alone, for what is `toFrame`'s already: mips, lines. It knows the format by a constant of specialization that the pipeline gets with its targets
  (`VulkanTargetFormats.glsl`): a program says nothing, the two cannot differ, and a shader for RGBA16F has not an instruction more. Rejected: the format in `GpuView`, a
  second place that must agree with the first.
  - The mean over many brightnesses is right, one flat brightness is still off by up to half a step, 0.8 % in grey: only noise would hide that, and noise in motion is a bug here (decision 22).
  - The street of `bench`, 1280×800, RGBA16F, ms of the GPU, and MB of the picture (`tools/bench times --alone street street-one-sample street-two-samples street-eight-samples
    street-small-floats`, 2026-12-23, the Deck at its 1600 MHz):

    | Samples | RTX 4080 | Steam Deck | MB: RGBA16F | B10G11R11F |
    |---|---|---|---|---|
    | 1 | 0.51 | 5.7 | 13 | 9 |
    | 2 | 0.56 | 6.5 | 36 | 24 |
    | 4 | 0.60 | 7.7 | 60 | 40 |
    | 8 | 0.78 | 13.1 | 113 | 78 |

    B10G11R11F with four samples takes 0.60 and 7.6: a third less memory and 1 to 2 % of the time, most of it in the resolve; where layers are blended over one another it may be more.
  - What the card itself computes in the format is still cut: a blended layer and the average of an edge lose up to a step.
- **Another number of samples, another format is another picture too, and other pipelines.** `HdrPicture.samplesOn(card, colorFormat)` tells what the card can. `HdrPicture.prepare(formats, like = picture.formats)` makes them on any thread:
  whatever program has drawn into `cleared`, `kept`, `colorOverDepth` or `depthOnly` of pictures like the old one, or into `resolved` alone, as mips are, gets the same for the new one,
  passes of one's own among them, so none compiles in a frame. Rejected: a list where passes sign up, for one would be forgotten. A `Scene` is told by its own `prepare` as well. What was missed is compiled by its first draw, as ever.
- **Resolved depth is the farthest of the samples** (`Min`) where the device has it, the first one elsewhere (llvmpipe). So a pixel at the edge of a thing in front
  of the sky is background in depth, though not in colour.
- `pixel` finds the group whose rectangle holds it, resolves that one pixel, colour and depth, and copies it out: it is what has been drawn by then, whether
  `resolve` was called or not. It makes two images of a texel and two readbacks: a tool for some pixels, not for all.
- The resolve is a plain average. A weighted one mends edges of very bright things and takes light from the bloom: whether that is better is open.

## Places
A place on the GPU is whole metres in `ivec3` and the rest in `vec3`, 0 to 1; `GpuPlaces` splits a `Pga3dPoint` so. `nearOrigin(metres, inside, origin)` is the only
GLSL that joins them: `vec3(metres - origin) + inside`; the difference is exact, the sum errs by 0.03 mm at 1 km (measured, origins up to 2·10⁹ m) and nothing is
rewritten when the origin moves. A position of a `Viewpoint` without whole metres in `Int` (NaN, over 2³¹ m) is refused. A place 2³¹ m or more from the origin wraps to
the other side unnoticed, since a check would cost every vertex; within 2³⁰ m of zero nothing gets there.
`turned(rotor, v)` applies a unit `Pga3dRotor` as pga3d stores it (s, xy, xz, yz).

`GpuView`, 144 bytes: `clip` mat4 from the frame's origin | `origin` ivec3, `scale` | `eye` vec3, `near` | `ray`, `begins` | `rayX`, `rayY`: a pixel looks along `ray +
gl_FragCoord.x * rayX + gl_FragCoord.y * rayY`, the rectangle included, 1 m along the axis; so a pixel at the axis is `length(rayX)` radians wide. Beside
`rayX` and `rayY` are `far` and `shift`, 0 and 1 but for a view from afar. Made by `GpuView(group, layer, origin, scale)`, which refuses an origin not in whole metres: `clip` would keep the rest and the shader would lose it.
Measured 100 km from zero, places within 1 km, 2560×1440 as the second of three rectangles: 0.001 of a pixel through `clip`, 0.002 along the ray. `placeAt(view,
gl_FragCoord.xy, depth)` gives back the metres from the origin, `eye + rayAt(view, pixel) * near / (depth + far)`; from 0.11 m to 1000 km it errs by 4·10⁻⁷ of the distance
(4080, 100 km from zero). From afar it errs by 1 cm and more, for the eye is 100 km away. The background, depth 0, has no place: ask first. A frame allocates 0.3 KB for a camera with its group, 0.7 for a `GpuView`, 1.2 for a
`volume`: by the number of displays, never of objects.

## Lines
- **The width is in pixels**, at any distance and on every display alike: a line is a rectangle on the picture, and a pixel of it is covered by its distance to the segment. So edges are
  smooth without samples too, ends are round, and a line thinner than a pixel is a fainter one.
- `LineColor` is a colour of the screen, sRGB, at any exposure: 1 is the white of paper, as panels are, `Screen.white` cd/m² on a screen for HDR. What bends bright light bends white
  too where the peak of the screen is no more than that: on sRGB it is 0.93 of it by `PlainTone` and 0.8 by `EyeTone`, on HDR the whole.
- Tested by the depth of the picture, moved to the eye by 0.005 of the way, so what lies on a surface is seen; a line across a road loses its lower half far away: lift it, or set
  `hidden`. They write no depth: what is drawn after them covers them, and of two lines the later one is above.
- An array of doubles on the CPU, 32 bytes a line on the GPU, written anew by each `draw`: nothing is allocated. Of 1280×800, MSAA 4:

  | lines, 2 pixels wide, µs | 1000 | 10 000 | 100 000 |
  |---|---|---|---|
  | RTX 4080: added, written, drawn | 5, 57, 7 | 38, 53, 52 | 417, 290, 470 |
  | Steam Deck: added, written, drawn | 16, 157, 91 | 139, 278, 1430 | 1707, 829, 22 972 |

- Rejected: lines of Vulkan: wide and smooth ones are optional, and their width is that of the driver.

## Environment: what is asked of a sky
`from` and `to` are any places: the eye, a glass, a point where a ray was turned. `wayBegins(view, place)` is `from` for a pixel of a view: its eye, or the glass if it is
the view of a mirror (`Camera.begins`), for the air behind the glass is not on the way.

`PlainEnvironment` blends sky and ground by the height of the direction and has clear air; all zeros is plain black. Its illuminance is the integral of its radiance;
a lobe of roughness 1 sees two thirds of the slope, between them a fit to 0.006 of the way from the ground to the sky. The disc of its sun is not drawn. The data of
each environment has a layout of its own, which a scene cannot name: so the address is untyped, `uvec2` in GLSL, and the piece turns it into its own reference,
`PlainSkyAt(data)`. A scene is compiled with the `glsl` of one environment; its numbers may change every frame. The block `PlainSkyAt` is declared in the text of the
piece: `GlslStructs` declares only what a `GpuAddress` in a structure points to.
One that stands on another, as smoke and clouds do, calls that by a prefix: `EnvironmentGlsl.renamed(environment, "below")` gives `below_skyRadiance` and the rest. Two of a stack with one prefix are refused by the name of the piece, `below_begins`.

**What a frame does for an environment goes by `EnvironmentStack`**, down `below`, and not from one to the next: `open`, the exposure for the moon, the lamps for smoke, the moment for stars.
- `below` has no default: a new environment that stands on another does not compile until it has said so, and with that it has said all.
- One that says `null` and uses a sky all the same has a sky that nobody opened, and that throws at the first `write`: `EnvironmentAroundSuite`. Not the stars alone are missing, and silently.
- `drawFar` and `drawLit` are empty by default, for most have nothing to draw; an empty one of a wrapper hides nothing of those below it.
- The numbers of `drawFar` are those of the scene, whose passes are drawn already: a `write` more would be all of the smoke once more. Stars are seen through the uppermost, `top` of `open`.
- Rejected: hooks that each one passes on. A default that does nothing lost the stars of a sky under an environment of a program, and one without a default is four methods more in each of them.
  The app that knows `EarthSky` and `Smoke` by class, as it did: the stars went, and smoke with lamps threw.
`throughAir` is a piece over an environment and not a function of it: it is made of `airShare`, and each sky had it word for word. `EnvironmentGlsl.clearAir` is a text and not a `GlslPiece`: pieces that an environment uses stand before the renaming, and two skies in one shader would have one and the same air.
`EnvironmentGlsl.noLamps` says what lamps give to the air: who draws in the air asks its three functions, and `prostor-light`, which it does not know, has a piece with the same.

`EyeField(viewpoint)` is the map of all displays by the angles they are seen at, for what must be the same on all of them: glare, smoke. `holdsFor(viewpoint)` tells whether
it is good for another frame, `EyeField.of(viewpoint, before)` keeps it while it is.

`SlicedEyeField` cuts that map into slices by distance, for what is in the air before the displays, smoke and near clouds: what is before a place is read by its direction and its metres, `sliceBefore` of `eyeSlices`. Up to
`evenly` metres slices are about even, farther each is by the same share deeper. A table of all the way is as fine as the map, that of the slices half as fine, its slices as tiles of one image, eight in a row.

**`skyBehind` is a function of its own**, not `skyRadiance` at a roughness of 0 that is known when a shader is compiled: every surface asks `skyRadiance`, and pays for what stands in it, run or not. The sky of who is among clouds cost it 9 to 11 % there.

## Shared GLSL
How texts are put together: `glsl/DESIGN.md`.

`ViewGlsl`: `table` (the textures, samplers and storage images of the device), `light` (toFrame, fromFrame), `places`, `views` (`GpuView`, `gl_ViewIndex`, rayAt, placeAt, wayBegins, pixelAngle), `points` (what is one pixel or four: where it stands, a corner of what is drawn), `eyeField` (the map of `EyeField`), `eyeSlices` (that of `SlicedEyeField`), `octahedral` (`unpackedNormal`, `unpackedTangent`: the
other half of `OctahedralNormal`), `brdf`, `pointLight` (a star or a far lamp among the pixels around it; one piece, so a program that replaces it has both alike).

### `brdf`: what a surface makes of light
- `widenedRoughness` gives `leastRoughness` or more. A roughness of 0 asks a sky for what the eye sees, the disc of the sun with it, and a mirror has that light from
  `reflectedLight` already.
- GGX with the height-correlated visibility and Schlick's reflection over a Lambert base; F0 of a dielectric is 0.04, `alpha` is the square of roughness, metallic lays
  metal and dielectric side by side. Roughness below 0.045 is drawn as 0.045.
- **White stays white.** Light that meets several facets is given back (Kulla, Conty 2017), the base gets what the facets let through, on the way in and out. So under
  a uniform sky a white surface is as bright as the sky to the last bits of a float, at any roughness, angle and metal; a sun sends back 0.98 to 1.006 of
  its light, summed over directions. It is symmetrical, so this holds for the light that leaves one low sun as well.
- **`specular`, the weight of the reflection of a dielectric**, is `specularFactor` of `KHR_materials_specular`: F0 and F90 both take it, what several facets give back too, and the base gets what is left, on the way in and out. So white stays white at any weight, at 0 it is Lambert,
  and a metal does not know of it. At 1 the formula is that without it, yet the compiler of NVIDIA rounds other
  sums otherwise: 37 of 106 scenes of `bench` have 1 to 800 pixels one step of the format of light away, 0.1 %, however it was written, with branches too. The colour of the extension is not taken: `facets`, one number, would be three, and the share of the base a maximum of them, for each light.
- **Light through a thin thing**, `withLightThrough`, is the diffuse transmission of `KHR_materials_diffuse_transmission`: Lambert on the other side, through the facets on the way in and out as the base is, so reflected and let through together are the base, white under a uniform
  sky on both sides is as bright as it, and light and eye may change places. `thin` keeps the share, 1/255 to 254/255, and the roots of the tint in one `uint`, for it lives through the loop over lamps. A rough base sends back by its grains and lets through as Lambert.
  **`litSide`**: maps of shadows ask on which side of a triangle a light is, for the slope of their bias and because the other side is dark. A thin triangle is turned to the light, so its bias is that of a lit one, and its normal alone says how much comes.
- **No table is baked**: how much of a uniform sky the facets return is two fitted fractions of polynomials, `facetShares(cosine, alpha)`, once a pixel and once
  a light: 0.005 above the integrals at most, 0.021 below (minimax by linear programming; the tests hold them against the integrals). By this a metal of roughness 0.2, the eye at 3° above it and
  the light at 9°, far from the peak, was 0.02 cd/m² a lux off.
- One sun, the sky and a sphere to hit, over 1280×800: 0.7 ms on the Steam Deck, 0.011 ms on the RTX 4080.
- **A rough base**, `withRoughBase`: grains that hide and light each other, EON of Portsmouth, Kutz and Hill 2025. A lamp beside the eye lights the sides of the grains that the eye sees, so
  a road by one's own headlamps falls far slower than the cosine. In mcd/m² a lux, from 10 to 25 m, the lamp at 0.57 m and the eye at 1.1 m, roughness of the lobe 0.9
  (`HeadlampRoadSuite`; measured by Schnell, Zwahlen and Smith):

  | | 10 m | 15 m | 20 m | 25 m |
  |---|---|---|---|---|
  | measured, asphalt of 7 months | 11.9 | 11.2 | 11.0 | 10.7 |
  | colour 0.08, base 0.9 | 12.4 | 11.5 | 11.1 | 10.8 |
  | measured, worn asphalt of 8 years | 20.0 | 19.5 | 19.6 | 19.6 |
  | colour 0.14, base 1 | 21.6 | 20.0 | 19.2 | 18.8 |
  | colour 0.08, Lambert | 3.2 | 2.7 | 2.5 | 2.3 |

  No colour mends Lambert: white has 7.3 at 25 m. A base of 1 sends back 0.96 to 1.009 of a sun, the last over a polished lobe.
- What comes back by several grains has the colour of one, in the paper it is deeper. So the sky and the light of a road from above stay as they are at any roughness, and a light needs one number more, not
  four: the paper as it is cost 9 % of a cabin by night with the number at 0, this 0.8 % there, 0.4 % of a street, 1.4 % (0.002 ms) of a town by day.
- Rejected: the cosine raised for all, `n·l + 0.25 × (1 − n·l)`: it asks not where the eye is, and lifts a road lit by the lamps of others as much.
- Rejected: the bounces as a factor `1 + F0 × (1 / E − 1)` of the lobe, as Filament has it: right for the sky, but a rough metal under a low sun returns up to 2.0 of
  the light (computed). Lambert without the facets above it: a polished white dielectric under a low sun returns 1.9.
- A pass that draws glass multiplies `r.base` and `r.baseOfLight` by what is not transmitted.

## Tests
| Of | Suite | What holds |
|---|---|---|
| `GpuPlaces`, `places` | `GpuPlacesSuite` | the GLSL against pga3d on random places up to 2·10⁹ m and rotors |
| `light`, `Exposure` | `LightSuite`, `PictureFormatSuite` | `fromFrame` gives back what `toFrame` was given; over 32 000 the hue stays; each step of B10G11R11F is the nearest |
| `Camera`, `Displays` | `CameraSuite`, `CameraThroughSuite`, `DisplaysSuite` | `towards` against `toClip`; monitors that touch give one direction at the seam; the volume holds exactly what is in the picture; a mirror and two eyes |
| `Viewpoint`, `ViewGroup` | `ViewpointSuite` | the origin in whole metres; a border shows each pixel of before as it was; what cannot be is refused by name |
| `GpuView` | `GpuViewSuite` | `clip` and the rays on a device against doubles, 100 km from zero |
| `HdrPicture`, `HdrPixel` | `HdrPictureSuite` | a pass over depth alone, then `colorOverDepth`; a place rebuilt from depth against doubles; a grey of 1000 cd/m² reads back equal at three exposures; a picture of another size; three displays and two layers |
| `Environment`, `PlainEnvironment` | `EnvironmentSuite`, `EnvironmentStackSuite` | white spheres in a uniform sky are not seen; the illuminance is the integral of the radiance; a stack is opened, told and closed in order |
| `brdf` | `BrdfSuite` | the GLSL against doubles and integrals; no roughness, angle or metal gives more light than came |
| `EyeField` | `EyeFieldSuite` | a map holds for a viewer who has moved and turned with all displays, and for no other displays |
| `Lines` | `LinesSuite`, `LinesAllocationSuite` | a colour is the same at any exposure; other lines every frame allocate nothing |
| the example of `README.md` | `FrameReadmeSuite` | it compiles, and its points are where they stand |
