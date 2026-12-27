# prostor-view

What the bricks that draw agree on: who looks and from where, units of light, the picture they draw into, what a sky is asked, lines in the world, and the GLSL that all shaders share. For who writes a pass or a
shader; a game of `ProstorApp` meets of it `Camera`, `Lines` and `Pga3dPoint`s in metres. How it is made and measured: `DESIGN.md`.

## Example: a pass of one's own over an HDR picture, without a scene
```scala
val picture = scope(new HdrPicture("main", width = 1280, height = 800))  // MSAA 4, colour and depth
val camera = Camera(cameraPose, fovY = 1.0, aspect = 1280.0 / 800)
val viewpoint = Viewpoint(camera, picture)
val common = new GlslPiece("points", ArraySeq(GpuStruct[PointsPush]), "layout(push_constant) uniform Push { PointsPush push; };",
  ViewGlsl.views, ViewGlsl.places, ViewGlsl.light)
val program = scope(new VulkanProgram("points", ArraySeq(
  new GlslPiece("points.vert", ArraySeq.empty, vertexText, common).compile(glsl, VulkanShaderStage.Vertex),
  new GlslPiece("points.frag", ArraySeq.empty, fragmentText, common).compile(glsl, VulkanShaderStage.Fragment))))
val pipeline = program.pipeline(VulkanPipelineState(), picture.cleared)

picture.exposure = Exposure.ofEv100(11)                                  // before the first pass of the frame
frames.await()
frames.frame { list =>
  val views = viewpoint.groups(0).write(list, viewpoint.origin, picture) // GpuAddress[GpuView]
  list.render(picture.cleared) { render =>                               // of several displays: into the rectangle of each group
    render.bind(pipeline)
    render.push(PointsPush(views, points.address))
    render.draw(vertices = 3 * points.count)
  }
  picture.resolve(list)                                                  // picture.resolved.whole.texture is read by others
}
```
```glsl
GpuView view = push.views.at[gl_ViewIndex];                                           // the vertex shader
Point point = push.points.at[gl_VertexIndex / 3];
gl_Position = view.clip * vec4(nearOrigin(point.metres, point.inside, view.origin), 1.0);
gl_Position.xy += corners[gl_VertexIndex % 3] * gl_Position.w;

color = vec4(toFrame(vec3(2000.0), push.views.at[gl_ViewIndex].scale), 1.0);          // the fragment shader: cd/m² in, stored units out
```
`FrameReadmeSuite` compiles and draws it. In the body of `app.draw` the picture is `app.picture`, and it is resolved by the app.

## Who looks
```scala signatures
Camera(eye: Pga3dPoint, forward: Pga3dVector, up: Pga3dVector, window: Pga3dViewWindow, near = 0.1, begins = 0, …)
Camera(pose: Pga3dMotor, fovY: Double, aspect: Double): Camera // looks along +z of the pose, y up; fovY in radians
Camera.through(screen: Pga3dRectangle, eye: Pga3dPoint): Camera // a monitor seen from a head off its axis; a mirror
camera.towards(x, y): Pga3dVector // through a point of the picture, 0..1, (0, 0) at the top left; 1 m along the axis: what is under the mouse
camera.placeOf(point): Option[(x: Double, y: Double)] // the other way; none behind the eye
ViewGroup(camera, x, y, width, height) // a rectangle of the picture, pixels from the top left
Viewpoint(position: Pga3dPoint, groups: ArraySeq[ViewGroup], forecast = Pga3dVector.zero, originAt = None, …) // forecast: metres to where it is in a second
Viewpoint(camera, picture) // one display, all of the picture
viewpoint.withOriginOf(other): Viewpoint // may read the light and shadows written for `other` in this list
viewpoint.withBorder(pixels): Viewpoint // beyond the outer edges too, for the glare of what has just left the screen
viewpoint.fromAfar(distance): Viewpoint // without perspective, at that distance as large
viewpoint.onDisplay(point): DisplayPlace | Null // for a mark over a thing
group.write(list, origin, picture): GpuAddress[GpuView] // a view for each camera, good for this list
```
- **A camera looks along +z of its pose with y up**, as a model of glTF faces; right is then −x. Poses of OpenXR and of glTF cameras look along −z.
- **A `ViewGroup` is drawn at once into one rectangle**: one camera, or the two eyes of a headset, into layers. Shaders read `views.at[gl_ViewIndex]` always.
- **`position` is what matters, the cameras are who looks**: LOD, shadows and lamps follow the position. A detached camera of an editor keeps the position.

**Several displays** are `Displays`, rectangles in metres of a pose, looked through as through windows: where two touch the picture goes on, what is between two others is hidden.
```scala signatures
Displays.single(fovY, aspect); Displays.fan(edges, fovY)       // one; some that touch, by the angles their edges are seen at, from left to right
Displays.row(count, width, height, distance, turn = 0, gap = 0) // equal monitors by a ruler
Displays(screens, head = Pga3dPoint(0, 0, 0), near = 0.1, hiddenPixels = 0) // any, from left to right, their normals to the viewer
displays.viewpoint(pose, areas): Viewpoint                     // areas: the pixels of each, `DisplayArea.row(sizes)`, or of one that is cut into equal columns
displays.middleOf(areas): DisplayArea                          // the pixels of the middle one, for menus
```
Three monitors of a player, by a ruler: `prostor-monitors`. A mirror by hand: `DESIGN.md`, "Who looks".
```scala
val cockpit = Displays(monitors, headInCar).viewpoint(car, DisplayArea.row(monitors.map(_ => (2560, 1440))))
val eyeCamera = Camera(pose.origin, forward = -pose.axisZ, up = pose.axisY, Pga3dViewWindow.fromAngles(left, right, bottom, top))
```
## Units and the picture
Metres, radians, seconds; lux (`Illuminance`), candela, cd/m² (`Radiance`), Rec. 709.
```scala signatures
new HdrPicture(label, width, height, layers = 1, samples = 4, colorFormat = Rgba16Float, mips = false)
picture.exposure: Double                                       // per cd/m²; set before the first pass of a frame
picture.scale: Double                                          // exposure / 64, what the texels were multiplied by
picture.cleared; picture.kept                                  // passes: clears colour and depth; continues both
picture.depthOnly; picture.colorOverDepth; picture.depthKept   // clears depth, writes no colour; clears colour, continues depth; continues depth, writes no colour
picture.depthOnlyResolved                                      // depthOnly with resolvedDepth, for less than resolveDepth
picture.resolve(list); picture.resolveDepth(list)              // into picture.resolved, picture.resolvedDepth, for who reads them
picture.pixel(list, viewpoint, x, y, layer = 0): HdrPixel      // cd/m², distance and place of a pixel; to be closed
picture.pixels(list, x, y, width, height, layer = 0): HdrPixels // of a rectangle; `await()`: half floats r, g, b, idle, times `nitsOfOne` cd/m²; `exposure`; to be closed
hdrPixel.ready: SeenPixel | Null; hdrPixel.await(): SeenPixel  // null until the list is done
HdrPicture.formats(samples = 4, layers = 1, colorFormat = Rgba16Float): VulkanTargetFormats       // for pipelines made before there is a picture
Exposure.ofEv100(ev): Double; Exposure.ev100(exposure): Double
Illuminance.ofKelvin(kelvin, lux): Illuminance                 // of a hot body: 5800 is the sun, 2700 a bulb
```
- **Depth is reversed and infinite**: 1 at `near`, 0 at infinity. y is up in all matrices and shaders; rows are counted from the top in `towards` only.
- **Another size is another picture**: close the old one. Pipelines stay.
- The Deck and weaker machines: `B10G11R11Float` takes a third less memory and 1 to 2 % less time, for steps of 0.8 to 3.1 %.

## Lines
In an app they are `app.lines`, drawn and cleared by it.
```scala
val lines = scope(new Lines(glsl))                                 // hidden = 0: how much of a line is seen behind things; 1 is over all
lines.add(contact, contact + force * 0.001, LineColor.red)         // 2 pixels wide, at any distance and on every display
edges.foreach(edge => lines.add(edge.a, edge.b, LineColor.green, width = 1))         // mesh.edges(lod = 0) of prostor-model: a wire frame
lines.draw(list, viewpoint, picture)                               // on all displays, before `resolve`
lines.clear()
```
```scala signatures
new Lines(compiler, hidden = 0); lines.add(from, to, color, width = 2)
LineColor(r, g, b, opacity = 1)                                // of the screen, sRGB, at any exposure
```
- A line across a road loses its lower half far away: lift it, or set `hidden`. What is drawn after lines covers them.
- 10 000 lines take 0.05 ms of the GPU on the RTX 4080, 1.4 on the Deck.

## What a shader of your own calls
A shader is a `GlslPiece(name, structs, text, uses*)`, `piece.compile(compiler, stage)`; no `#version`. The pieces of `ViewGlsl`:

| Piece | Gives |
|---|---|
| `light` | `toFrame(nits, scale)`, **the last line of every shader that writes a picture**; `fromFrame` is its reverse |
| `places` | `nearOrigin(metres, inside, origin)`: a place is whole metres and the rest, `GpuPlaces` on the CPU, so nothing trembles far from zero; `turned(rotor, v)` |
| `views` | `GpuView`: `clip`, `origin`, `scale`, `eye`, `near`; `rayAt(view, pixel)`, `placeAt(view, gl_FragCoord.xy, depth)` in metres from the origin, not for the background, whose depth is 0; `pixelAngle` |
| `table` | textures, samplers and storage images of the device |
| `octahedral` | `unpackedNormal`, `unpackedTangent` of a `Mesh` |
| `brdf` | what a surface makes of light, below |
| `pointLight` | the look of a star, of a far lamp |

**A pass over a whole picture** is a fragment shader alone: `new CoveringProgram("ripple", fragment, glsl)`, then `ripple.draw(render)(RipplePush(…))` inside `list.render`; the whole of it is in `tone/README.md`.

**Light and air** are the `glsl` of an `Environment` and the address that its `write` gave:
```glsl
vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness); // cd/m²; roughness 0 is what the eye sees, more is for reflections
vec3 skyBehind(uvec2 data, vec3 from, vec3 direction); // the same at 0, as fine as it is: for the background alone
vec3 skyIlluminance(uvec2 data, vec3 normal); // lux from the whole sky, hidden by nothing
vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added); // what the air lets through; `added`: what it adds, cd/m²
float sunThrough(uvec2 data, vec3 place); // of the first of `lights`, what the air lets through
vec3 starShare(uvec2 data, vec3 from, vec3 direction); // of a star there: less what the air takes and what hides it
```
For what is solid `EnvironmentGlsl.throughAir(environment.glsl)` adds `throughAir(data, nits, from, to)`: `nits * share + added`.

**`brdf`**: GGX over a base, white stays white at any roughness.
```glsl
float rough = widenedRoughness(surface.roughness, dFdx(normal), dFdy(normal)); // where the normal is curved
Reflector r = reflectorOf(color, metallic, specular, rough, normal, toEye); // once a pixel; unit vectors; specular: 1, or less of its reflection for what is no metal
r = withRoughBase(r, diffuseRoughness); // if it has one: 0, Lambert, to 1, dry asphalt or soil
vec3 nits = reflectedSky(r, skyRadiance(sky, place, reflect(-toEye, normal), rough), skyIlluminance(sky, normal));
nits += reflectedLight(r, toSun) * sunLux; // for each light; the cosine is in it
// a thin thing: `r = withLightThrough(r, share, tint)` before `withRoughBase`; `nits += skyThrough(r, skyIlluminance(sky, -normal))`; shadows by `litSide(r, triangle, toSun)`
```
A roughness of 0 is for the eye alone: `widenedRoughness` gives `leastRoughness` or more, else the sun is in a mirror twice.

**A sky of your own** is an `Environment`: `glsl` with those functions, `lights`, the brightest by `luminance` first, for that one casts the shadows, `write`, and `below`, what it stands over. The last three functions in clear air are `EnvironmentGlsl.clearAir`:
```scala
final class Overcast(var horizon: Double) extends Environment {
  override val glsl: GlslPiece = new GlslPiece("overcast", ArraySeq.empty, text + EnvironmentGlsl.clearAir)
  override val lights: ArraySeq[DirectionalLight] = ArraySeq.empty
  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = list.write(1)(_ => horizon.toFloat).untyped
  override def below: Environment | Null = null
}
```
```glsl
layout(buffer_reference, std430, buffer_reference_align = 4) readonly buffer OvercastAt { float horizon; };
vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) { return vec3(OvercastAt(data).horizon * (1.0 + 2.0 * max(direction.y, 0.0))); }
vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) { return skyRadiance(data, from, direction, 0.0); }
vec3 skyIlluminance(uvec2 data, vec3 normal) { return vec3(OvercastAt(data).horizon * (4.47 + normal.y * (2.1 + 0.76 * normal.y))); }
```
`PlainEnvironment(sky, ground, sun)`: two colours, a sun, clear air; zeros are black. `ClearNoon()` is one, for EV100 15.

**One over another**, as smoke is in a sky, names that as its `below`, has its functions by `EnvironmentGlsl.renamed(below.glsl, "veiled")`, `veiled_skyRadiance`, by a prefix of its own (`below` is that of smoke), and calls its `write`.
It passes on nothing else: `ProstorApp`, or you in a frame by hand, has a stack of them all, and each gets there what it needs.
```scala signatures
new EnvironmentStack(top)                                      // with all below it; `find[Smoke]` is one of a class, or null
stack.open(compiler)                                           // before shaders are compiled; `close()` after
stack.expose(white)                                            // 1 / exposure, before `write`, or `Scene.select`, which calls it
stack.drawLit(list, light)                                     // after it, by `FrameLamps.address`, before mirrors: smoke in the light of lamps
stack.drawFar(list, written, origin, groups, picture)          // between what is opaque and what is blended: stars
```

A text of a program in place of a piece of the engine: `glsl/README.md`.
