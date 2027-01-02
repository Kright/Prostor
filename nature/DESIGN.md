# prostor-nature: how it is made

For who changes the module; how to use it is in `README.md` and `ROADS.md`. Stands on `prostor-engine`, for it wants the executor, the time and the look of an app, and has no pass of its own: the ground is a
`MaterialType` with a `VertexMovement`.

## 1. The land is a function
- **`Land` asks `wild`, then each road in its order.** A later road is levelled to those before it: where one of them lies its points keep their height, and it is the one on top. Nothing is kept of what was asked, so any thread may ask, and the card,
  physics and a tree get the same number.
- `at` takes the normal over 0.5 m, the drawn ground over two texels of its window. `hit` steps by the height over the ground, for slopes up to 56°, then halves the last step to a millimetre.
- **Limits of kinds lie in the `Land`, not in the look**: `at` has to tell sand from turf as the picture does, and a game that has no picture, a server or a test, asks too.
- **Not taken: a land that is a `HeightMap` in tiles.** 10 km in cells of 1 m are 400 MB of heights before the first mesh. It is right for 2 km, and rays and picks see it.

## 2. The windows
- **Nine layers of 512², a texel 0.25 m · 2ⁿ**, each a torus around the eye: a texel of the land lies at its number by 512, so a window that moves writes only the strip that is new. Three images: heights in 32 bits; the normal, metres from the edge and
  from the middle of the nearest road in 16-bit floats; cover, openness, the border of a plot, the paint of the road in bytes. 16 bytes a texel, 38 MB.
- **A texel follows from its place alone**, so a ground reached by a flight is to the bit the one reached by a jump, which a test holds. Openness reads the window two sizes coarser, filled before.
- **All is counted by one job at a time on the executor of the app** (`WindowJob`), the coarse windows first. The loop asks whether it has ended, tells it the next places and never waits. A strip goes on one thread, a new window on many: with a
  strip in 32 parts the pool woke all cores, the one of the loop too, and frames of 3 ms came from there.
- **What of a window is whole** is kept by the loop alone (`WindowRoom`): when it sends a window off, only what the old and the new place have in common counts, and the whole again when the job says so. Writes to the card go by `uploads.fillPart`, into
  parts that no frame reads any more: the reach has fallen before.
- **`WindowReaches`: how far each size of cells is drawn**, from what is whole, less two patches. It falls at once and grows in 0.15 s. A coarser level bounds a finer one, so between two sizes there is always a whole patch that slides.
  So late windows are coarser ground and nothing else: a test holds the executor back over 200 m, with no hole in any frame.
- Windows go ahead by 0.3 s of the eye's own speed, at most half a patch. That is measured by `GroundEye`, not taken from `Viewpoint.forecast`, which knows the next frame only.
- **From high up the finest are left out**: `lift` is the distance to the nearest ground, by 9 heights around the eye, and a level that would begin nearer than that is neither counted nor drawn.

## 3. The patches
- 16 × 16 cells of two texels, one mesh for all, sizes from 8 m on, by a quadtree around the eye each frame (`GroundPatches`): 200 to 300 patches, as many draws of one batch. A patch has its number from its square, so one that stays is not moved.
- **No crack**: a vertex with an odd number slides to its even neighbour while its distance goes from 0.72 to 0.97 of the reach, so where two sizes meet both have the coarse cells. The distance is counted in the shader from the same whole numbers by both
  patches, so a shared vertex is the same to the bit. One that has slid all the way takes the height of its neighbour as it is, for GLSL allows `mix` by 1 to be off by a bit. The test looks for the sky through a black ground; with the slide 10 % shorter it finds 17 holes. llvmpipe misses one sample in 80 pictures, in the middle of a patch: its own rounding, for it is there again when the eye goes on by 1 mm. The card of a Steam Deck misses one sample in some 15 pictures of land 400 m to 5 km off, with a plot (61 of 1200) and without (80 samples in 1200), far from its border, and now and then one 15 m off; why is not known, and it is not seen by eye. So tests forgive that card one in a picture, `samplesLost`.
- Heights of the mesh are ±12 cells and are never drawn: the sphere by which a patch is left out comes of them.
- **A `Plot`** is left out in three ways. The third byte of the marks says how far its border is, 64 steps a texel, 2 texels each way. A patch that is all inside is not there (`GroundPatches`, by the corners' distance on the CPU); one over the border stands in a node of its own, whose material is a cut-out by
  that byte (`PlotMaterials.cut`), so the ground of all other patches is as it was, to the bit; and it ends 0.75 texels *before* the border, for a line that a texel has is not where the border is, and a plot narrower than a texel would be lost between two.
  The gap is closed by a strip of its own, **the rim** (`PlotRim`): its inner row stands at the border by the mesh, its outer rows lie by the windows 1.5 and 2.5 texels off, up through the ground and down on the other side. So what is seen at the border is an edge of triangles, with MSAA, exact at any distance.
  - Tried: **sinking** the ground under the plot by its texel. A cell that lies over the border slopes down outside of it, a step of up to a cell: tens of cm at 2 m, metres at 5 km. **Moving vertices to the border**: corners cut by up to 0.7 of a cell. **The cut at the border itself**, without a rim: teeth, corners rounded by a texel, 32 m wide at 5 km, and slits, for the drawn ground is not as high as the land there.
  - The distance goes over from window to window as heights do. Without that its value leapt where one ends, `fwidth` saw an edge, and one pixel in 40 000 lost a sample, 190 m from any plot. Both windows are read always: with the second one in a branch llvmpipe lost 29 samples in 42 pictures, along the line where a window ends.
  - The outer slope of the rim is 3 °: with 30 ° a low sun drew it as a dark line. Its foot under the mesh is 0.25 m and 6 % of a texel deep: with a whole texel it hung into a lake at 5 km and was mirrored there, with 1.5 cm slits were seen between two chords. It goes inwards at 45 °: at 63 ° a look along it
    passed under the side of the mesh, which is 0.5 m deep, seen with a zoom of 25 from 2.5 km.
  - **Where two sides of a plot are nearer to each other than about 1.1 texels** the ground of the windows is not drawn between them, and may be metres higher than the land: outer rows that lay by it stood as a wall before the plot, and of a road with
    hairpins one branch was gone for tens of metres, from 2.5 km on. There each strip follows the land itself to a bit over the middle and hangs down from there as a curtain, for the columns of two sides are up to 64 m apart and not alike high: without the
    curtain slits of up to 45 pixels were seen. How much higher the land is there stands in `uv.x` beside the number of the row: in the places of the mesh it is a wall in the maps of shadows, which draw it unmoved.
  - What is left of a ribbon far away: a steep bank between two branches is few triangles, painted as turf, so in its own shade it is a dark patch with straight edges, from 1 km on; and turf along the plot comes in blots from 2.5 km on, for the cover is asked for at the
    places of the texels, 16 and 32 m apart, and trees end some metres from a plot. Trees hide some of both, as far as they are drawn.
  - Its versions have chords of 0.5 to 64 m, off by half a hundredth of that. It throws no shadow and rays do not see it.
  - A mesh whose edge has other corners than the rim shows a step of some cm: hence `Plot.border`.
  - **How far the border is** (`PlotSides`) is asked for each texel. A tree of boxes over the sides, in the order of the rings: a piece that lies whole beside the place tells by its two ends whether it is crossed, so only boxes near the place are opened.
    To the bit what the plain formula over all sides gives, which a test holds. With boxes of 16 sides in a row, as it was, all of them were asked. The squares of a road (12) were not taken: they answer within some metres of it, patches ask here within 1.5 km, and in or out hangs on sides that are far.
    ns of a question within 12 m, by turns on a machine with other work, before and now: 4 sides 24 and 25, 500 sides 190 and 75, a ribbon of 8 km with 23 800 corners 5000 and 130; all windows of a ground around that ribbon 12 s and 0.45 s of a thread. Without `within` the ribbon takes 5.6 µs, before 8.5;
    to begin at the nearest box made that 2.2 and the short questions twice as dear: not taken.
  - Measured by turns at 2560 × 1440 on an RTX 4080, plots of 500 m and 250 m, the colour pass in ms, the land alone / with the plots left out / with what the program draws there: from the ground 0.81 / 0.58 / 0.69, from 300 m up 0.96 / 0.89 / 1.03, and the depth pass there 0.074 / 0.074 / 0.091.
    A land without a plot: no change that could be seen. The two material types take 330 kB of parameters.
- **`GroundPaint`** is the parameters of the ground and lies in a buffer as well, `Ground.paint`: so `groundSurface` can be called by the material of anybody. Its GLSL asks how things change from pixel to pixel, which a vertex cannot: hence `surfaceUses` of `MaterialType`.
- **Rays do not see it**: their mesh is the one before the movement. What stands for it there, if it is asked for: 13.

## 4. The surface
- One shader. A pixel on turf reads three noises, two pictures and two layers of the windows; rock, sand, soil and roads are read only where they are, each picture at two sizes, one of them turned, so no square is seen.
- **Far away pictures are not read**: where a pixel covers a sixth of one, it is one colour, and the mean stands for it. So mountains and a flight cost little more than a sky.
- **Relief is that of pictures alone, so lamps get the normal without it too**, `evenNormal` (`scene/DESIGN.md`): in the light of headlamps turf was full of black specks.
- The second layer of a window is read only while its cells slide.
- Rock is read at 5, 31 and 230 m, for mountains at 2 km would be plain otherwise. It lies on three planes, each read where the ground faces it, two only near a border: a switch from one
  plane to another had teeth along each edge.
- **Rows of a repeating picture are seen as a fan of streaks** at low angles, where a pixel spans a whole repeat along the view: pictures and the 13 m noise fade there. The noise of 97 m is pushed aside by that of 1130 m, or its spots stand in rows from 300 m up.
- Roads have no mesh: the distance from the middle is in the window, its derivative the width of a line in pixels, so lines do not flicker and thin out far away. Lines, ruts and grass are painted up to 4 m a texel: at 1.5 a flyer saw the lines end in the middle of a road.
- **Pictures are made by numbers** beside the loop (`PictureMaker`): 0.3 s of one thread, nothing to load or to license.

## 5. Wind
A `Wind` is a row on the card with its place in it, written once a frame, so what reads it changes no parameters. **It keeps how far its gusts have gone and not the time**: a wind that is changed would else throw them about the land. Gusts are four sines with whole
numbers of waves in 512 m, for `gone` to begin anew without a leap, and for a vertex to pay for them.

## 6. Grass
- **One mesh, a square of 4 m**, stands in a torus of squares around the eye (`GrassSquares`), one batch. A square is a slot by its number, so one that stays is not moved; it is hidden where the windows say that nothing can grow in it.
- **All corners of a blade have the place of its root**; the shader makes the blade there: ground, colour, wind, pressing. So a blade that is gone is a point and costs no pixel, and most of those leave the shader before it reads the ground.
- **A square is not seen to repeat**: each pushes the pattern aside by a number of its own, what goes over its edge comes in at the other, and is turned by a quarter. Blades stand in tufts of 1/9 m², which lean outwards; evenly sown they look like a brush.
- **Nothing leaps with the distance** (`GrassThinning`). Each blade has a rank. The share that stays falls with the distance, a blade shortens to nothing as the share comes to its rank, and those that stay get wider, 2.1 pixels at the foot at least. A coarser version has the first
  of them only and begins where the others are gone, so versions are switched without a band in which two are drawn. The distances go by the pixel: a small or coarse display has fewer blades by itself.
- **Colour, normal and openness are counted at the corners**, by the same `kinds.glsl` as the ground's, for a blade is as wide as a pixel. Its normal is mostly that of the ground, or a meadow would glitter and be darker than the ground beyond it.
- **To the end all goes over into the ground**: height, colour, normal, the light that comes through, what it glances off. The ground does its part: turf glances nothing off at any distance, or a low sun drew a bright land beyond a dark ring of grass; and it is
  darker among blades that are near, `GroundView.grassEnd`.
- Another `end`, `density` or `isCards` is another mesh: it is made beside the shown one and takes its place when it is there.
- `press` is asked per corner, 8 circles at most: a picture of what is pressed, with tracks that stay, would be a window of its own.
- **Meshlets do not draw it**: what a shader moves has none (`docs/meshlets.md`). Squares behind hills are left out by `skipsCovered` of the engine.

## 7. What is scattered: woods, stones, things of a program
- **A place follows from its cell alone** (`ScatterCells`): x, z, scale, turn, luck and choice are six hashes of the seed, the column and the row. So a question on any thread, a square that is drawn and a test get the same tree, whatever was asked before; nothing is a list that has to be made first.
- **In a run without a window squares stand in the order they were begun**, or two pictures of one wood differed: at equal depth the first object is seen.
- **A `ScatterLayer`** is a grid with a `ScatterRule`: which model stands at a point of the land, or none. Trees are one, low plants another, 1.5 times closer, stones the third.
- **`WoodsPlan` is all that decides where trees stand**, of a land and a look alone; `Woods` has one and draws it, so what a server finds is what a player sees.
- **`near` reads blocks of 8 × 8 cells** (`ScatterBlocks`), made by who asks first and kept in a table of 1024 without a lock: two threads may make one twice, alike. It is inline, so a question makes no garbage.
- **Far away fewer are drawn** (`Thinning`): a scale of 0.7 to 1.3 puts a thing into one of four classes, a half, a quarter and two eighths of all, drawn to 0.2, 0.35, 0.6 and all of `end`. The shader finds the same from the scale of the object and shrinks it to nothing before its square goes, so nothing is told
  to the card and nothing leaps. Those that stay grow by up to 60 % in width, or a far slope would be bald. All of them to 5 km would be 1.9 million at a cover of 1, so they are 480 000.
- **`ScatterRing`**: each class has squares of its own around the eye, an eighth of its reach, so a flight changes few at once. `ScatterSquare.run` counts the places on the executor, one node of the scene for each model; the loop stands what is ready, 4000 things in a frame at most. They come 0.6 of a side ahead of where they are seen and
  stay 0.35 longer.
- **The tables of the scene are lengthened when a wood is made**, `scene.reserve`: doubling as they fill took 2 to 9 ms of a frame each time.

## 8. Plants
- **Grown by numbers** (`PlantGrower`): a trunk, boughs by the golden angle, twigs as squares with a picture. All versions come from one growing: they leave twigs out, two of three each time, and make the others larger, by the number to the power of 0.38, which keeps what the crown covers. A spruce has long strips along each bough, two as a roof and one that hangs:
  a third of its boughs left out was seen as sectors without any, so its versions differ in segments first.
- **Each version is a part of the one before it** (`PlantGrowerSuite`). A twig has a rank in its clump, and a version has the ranks below its share: so every clump keeps some of its own, and what is in a coarse version stands at the same place, leans the same way and has the same colours and normals in all finer ones, those of its finest size.
  Trunks and boughs keep their rings; an n-gon is as much wider as it needs to be as broad as a round one.
- **Nothing leaps with the distance, here too** (`goneOver` in `plant_moved.glsl`). Each corner knows its way to where it is when the next version is shown (`PlantWays`), and the shader takes it there by the distance that the scene itself chooses by: a twig that goes shrinks into its root, one that stays grows, a bough gets as thin as nothing.
  So at a switch both versions are one shape, and the coarse one begins its own way beyond the band of it, at 1.12 of the error: so a band up to 0.1 has room.
  - The way lies in bits of the uv finer than two texels, 9 for an axis, with the number of the version: a corner has as many bytes as before, and rays read the picture where they did.
  - **What the distance goes by is one row**, `PlantsEyeView`, for all plants of a `PlantsEye`: the place and the allowed error of the frame, the same for all displays, mirrors and maps of shadows, as the choice is. A map of shadows that is kept has the shape of when it was drawn, as it had the version.
  - Not taken, by reckoning alone: nested versions without the way, for twigs would still get 1.5 times as large at once; both versions drawn in a band, each with a part of the pixels, which draws a plant twice there.
- **One picture for all of a plant** (`PlantAtlas`, 1024 × 2048): 32 views of the whole plant, bark, a bare twig, two twigs with their tips at the lower edge. So a material has one map, which rays read at the place of a vertex as they do for every other.
- **A twig is a hexagon around what is painted** (`PlantOutline`), 0.55 to 0.8 of its square, folded along its middle by the same corners. In a wood nearly all of what trees cost are pixels of leaves near the eye, and as many in the maps of the sun.
- **`PlantPainter`** draws with `Graphics2D`, colours and normals by the same strokes: each leaf has a lean of its own, or a twig is lit as the flat thing it is. Twigs with half of their leaves left out: a full one was a green patch at 20 m.
- **Normals of a crown** are between the way out of the crown and the way out of the clump, so it is round in the light and still has lumps. The colour of a vertex is how much light comes there, less inside and below. Near the eye a twig is folded along its middle, and fades where it is seen by its edge.
- **The far picture** (`PlantView`, a rasteriser on the processor, 3 × 3 samples a texel): 8 turns by 4 heights of the eye, 25° apart, 128 × 256 texels each, colours and normals; what stands behind its neighbours is darker, for this picture has no shadow on itself. The shader blends the four nearest, quickly, for a slow blend is two trees.
  It turns to the eye, and in a map of shadows to the light, behind the plant by half of its width, or it would lie in its own shadow.
- Its mesh is two crossed squares, seen as they are by rays alone: the shader turns the first and folds the second into its foot.
- **A sample on the edge of a triangle has a uv beyond it.** With bark next to the views, or the views next to the tips of twigs, that drew thin lines in the sky and a bright pixel at one tree in five from above: so the order of the atlas, where beyond each edge lies its own kind.
- **The far picture is of the last version**, as it is when the picture takes its place, so the outline is the same. **A trunk in it** is 1.35 times as thick, and that of the version before grows to it; its alpha grows by 0.45 a mip: without it far pines hung in the air. A bare tree's does not, or its twigs run together to brown lumps.
- **A picture has no shade of leaves on leaves**, which maps of shadows give near the eye: crowns were 1.2 to 1.8 times as light at noon and pines brown. So colours of the pictures are multiplied by half and half of the shade at the corner, bark under the crown by 0.55 and below it by 0.85.
  Tried: leaves seen from behind darker in it, 0.5 for 1.25, as a lamp at the eye has them near: no nearer to the version before, by lamp or by day.
- **Leaves face all ways, a picture one**: under a sun alone far crowns had 1.2 to 1.7 of the light of near ones from its side and 0.4 against it, and a border was seen over a wood. A picture lets 0.45 of the light through in place of a leaf's 0.25: 0.95 to 1.3, and 0.42 (pine) to 0.58, the birch 1.7. Below the crown
  none, or trunks glow.
- **Versions** are off by 12, 30 and 90 mm, so 1440 lines switch at some 20, 45 and 130 m, bushes by 12, 22 and 35. The last at 60 was seen from above. `WoodsLook.detail` is the `NodeLod` of all of them.
- **What a switch changes** (`PlantSwitchSuite`, 1000 lines over 29°, from two sides), the sum of what the pixels differ by, of the light of the plant; before versions were parts of each other, and now:

  | | by day | by a lamp at the eye |
  |---|---|---|
  | between versions | 0.6 to 4.1, now 0.03 to 0.21 | 0.5 to 1.4, now 0.02 to 0.18 |
  | to the far picture | 1.1 to 2.3, now 0.4 to 1.4 | 0.7 to 2.6, now 0.6 to 0.8 |
  | brightness of a pixel of the far one, of that before it | 0.49 to 0.98, now 0.6 to 0.96 | 0.72 to 1.25, now 0.9 to 1.26, pines the most |
  | pixels that the far one covers | 0.68 to 1.9, now 0.85 to 1.04 | 0.68 to 3.5, now 0.98 to 1.13 |

  What is left in the step to the far picture is the light and dark of single twigs, which one normal a texel does not have.
- **A wood is dark inside by the cover of the ground** (`skyUnderCrowns`): at the foot of trunks a quarter of the light of the sky is left, as to the ground and the grass there, all of it 11 m up. Without it leaves, trunks, stones and the floor had one light, and the eye, used to the shade, made a pale picture of it.
- **Beyond the end of the trees the ground is a wood seen from afar** (`woodFromAfar`), by its cover, going over from 0.15 to 0.6 of `end`, as trees get fewer: litter was seen from a height as a brown band behind the green. `Woods` tells `GroundWindows` the end and the mean colour of the leaves, by what each kind covers, or that of each place; none of them, 0, and the ground is as it was.
  - The light of a wood was measured, HDR, five kinds alone and mixed, 80 places of the sun and the eye: of the sun it gives back about `s / (s + 1.2 v) · (a + b c)` of the colour of its leaves, s and v the sines of the sun and the eye over the slope, c the cosine between the two: crowns shade each other, and are bright from the side of the sun. Of the sky 0.2.
    The normal of that ground leans so far from the sun that the engine's own light comes to that, and shadows, haze and mirrors go on working.
  - `a` and `b` are not those of the best fit, 0.23 rms of the logarithm, but a sixth above it, 0.28, worst 0.6 and 2.8 times: in a real sky a far wood was lighter than in the tables. There the ground has 0.8 to 0.95 of the light of a dense wood at noon, 0.9 to 1.1 by a low sun.
  - Behind the end by before it, where trees are thin and their shadows are seen (`WoodsSuite`): mixed 0.9 to 1.3, birch 0.9 to 1.4, spruces alone 0.95 to 1.4, the most by a low sun in the back. Against the sun it is bluer than leaves, by up to two fifths.
  - **Spruces among their like are a quarter darker afar** (`amongPointed`): pointed crowns hide each other's light. Without it they were too light by nearly the same factor from all sides of all suns, 15 places of it: 0.9 to 1.8, 1.4 on average, now 0.8 to 1.5 and 1.14; so no term of the sun is needed. Where they cover less than half of a wood nothing is changed: as a plain colour of the kind it made the mixed wood 5 % darker, and every old scene another one.
  - Tried: a colour lit as plain ground, 0.53 rms, a quarter of the light of the trees by a low sun in the back; with the normal between up and the eye 0.50. One tone without noises: a smooth plain behind the trees. Crowns by the cover alone, which ends softly: smeared rocks, and lone woods like shadows of clouds; so they end where what grows does, and raggedly by the noise of 13 m.
  - Not there: height. A lone wood beyond the end lies flat on its meadow, and by `end` = 1000 a line is seen where single crowns stop. The square of the first factor: 0.22, not worth it.
- **Which kinds grow where, and how tall, are two functions of the look**, `shareAt` and `tallAt`, of one type, `KindByPlace`: the kinds are in the look, and a land knows no trees. What they are by default is the wood as it always was, more needles higher up, so no old scene changes; `WoodsLook.belts` is the sensible mountain by one word.
  - **No trunk moves by them**: how many trees there are is said by the cover, and the kind is chosen by a hash of its own. Only where every kind has 0 is there none. Of low plants there are as many as `shareAt` says.
  - **A height is more than the scale**: how far a thing is drawn goes by the scale of its cell, and a wood half as tall would end at a fifth of its way. So with a `tallAt` the class of `Thinning` is told in the last two bits of the scale, by a flag: free, and other woods are the same to the bit.
  - **The ground learns of the kinds by a picture**, `CrownMap`: colour of the crowns and how much light they keep from the ground, 512² texels of 48 m around the eye, 2 MB, tiles of 32² counted beside the loop, 2.3 ms each. The plan itself costs as before, 0.4 to 0.6 ms a block of 52 m (`landBenchmark`). Only for a look that has one of the two functions; else the ground has the mean of the look, as before.
    In place of a fourth image of the windows: 19 MB, and asked anew with every step of the finest of them, for what has borders tens of metres wide.
  - **`PlantKind.shade` makes the cover less for the ground and its blades**, 0.7 for a birch: less dark, and turf between the litter. Low trees count less in it by their height. In the shader of the ground it costs every ground 5 % of the colour pass, 0.015 to 0.019 ms at 1280 × 720 on an RTX 4080, map or none; the far colour and the blades, which read the map too, nothing.
    Tried, and as dear or dearer: the map read before the windows, a white texel in place of a branch, litter mended at the end of the shader. Trunks and stones go by the cover alone: for them it was 5 % of the depth of a wood, and is not seen.
- **Gaps** in a wood, a sixth of its trees, by a noise of 26 m: the sun comes to the ground there. Without them there was none on it.
- Wind moves a plant by the square of the height, and a leaf by its place. Shadows stand still, `movesShadow = false`: else their maps would be drawn anew in each frame.

## 9. Water
- **One mesh goes with the eye** (`WaterMesh`), level for 10 km, then bent down as the planet is: it covers the horizon of the sky by less than 0.1°, 2 m up and 10 km up. Under water all is in the shader: the ground below is that of the windows, so the bottom, the shallows and the foam need no picture of depths.
- **It lies `swash` over the still water**, as high as waves run up a beach. Where the water has drawn back the shader paints the wet sand as the ground paints its own, so the edge goes to and fro and is nowhere that of a mesh.
- **Waves are 14 lengths in 5 ways** (`WaterWaves`), those that go with the wind, by the spectrum of Pierson and Moskowitz: none is a multiple of another, their phases are counted from a whole metre near the eye. A wind that turns lets some grow and others fall.
- **Trains alone look combed.** Noises of 410, 47 and 11 m make the long, the middle and the fine ones come in groups, and bend them. A wave goes from the normal over into roughness as it gets finer than a pixel, so far water shines wide: from one frame to the next rows at the horizon change by 0.2 to 0.5 of 255 beyond a steady motion.
- **The shore in the water is a camera**, `scene.mirrors.level`, chosen by `WaterLook.mirror`: `scene/DESIGN.md`, "Mirrors". It is drawn while water is in sight, which `WaterSight` asks of the land by 4 rays a frame and forgets after 120 frames; marching back from the water, a hill between is met in 9 heights, where `land.hit` cost 0.8 ms a frame.

| 1280 × 720, RTX 4080, ms of the frame | mirror of the sky | the world, a camera | by rays |
|---|---|---|---|
| a shore with a wood | 0.92 | 1.07 | 1.52 |

At 2560 × 1440, a shore under a wood 2 m up, the least of five: 1.98 without water, 1.8 with a sea of the sky alone, for it hides ground, 2.48 with the world.

**Rays were tried and not taken**: the dearest, and they see neither the ground nor the grass, which shaders move, so the wood stood over a sky; their edges were hard. A march through the windows of the ground was not built, for a camera sees all that stands for less than was feared.

## 10. All in one
- **`Nature` is its parts and one `follow`**, and no more than who makes them one by one has, to the bit. Bridges are among them, for they cost nothing where a land has none. The parts are public, so nothing is said twice; what each may look like is one value, `NatureLook`, for the menu of a player and for a line in a file. A part is left out by `none`, not by null: it can come back between two frames.
- **A colour has one source**, the `GroundLook`: grass, stones and the bottom of the water take theirs from it while their own is null, by `GroundWindows.look`, so an autumn is one value and the end of the grass is not seen. A stone that lies on no `Ground` has `GroundLook.usual`.
- `Stones` keeps the old ones until those of a new look are counted.
- **Greens** are those of life, turf 0.046, 0.090, 0.026: it was 0.064, 0.098, 0.026, the tips of blades up to 1.8 times as red as that and the light through them yellow, which in full sun was near to neon. Blades differ from the ground by 0.8 to 1.2 now, and more in brightness than in hue. A blue of 0.030 with a red of 0.050 was grey.

## 11. Measured
**The loop**, ms of `ground.follow` by the clock, a flight at 100 m/s over an island with a road, 1200 frames at 60 a second (`flightBenchmark`); the aim was no frame longer than 2 ms, the prototype had up to 25:

| | RTX 4080, 32 threads: mean, 99 of 100, worst | Steam Deck, two runs: mean, 99 of 100, worst |
|---|---|---|
| 6 m up | 0.08, 0.19, 0.25 | 0.14, 0.26, 0.51 |
| 60 m up | 0.12, 0.32, 1.10 | 0.17, 0.34, 2.21, one frame of 2400, else 0.4 |
| 300 m up | 0.10, 0.16, 1.06 | 0.22, 0.37, 1.66 |

- That one frame came half a second after the start, while the JVM was compiling. With all cores taken by other work the clock had 5.9 ms once, of them 4.8 without a core; the thread itself never worked longer than 1.8.
- The finest cells had 95 % of their reach on average at 6 m up, 92 % on the Deck; at 60 m 61 % and 46 %. Everything is there 1 to 1.2 s after the start, 1.9 on the Deck.
- Heights for the sphere of a new patch come from the windows: asked of the land they took up to 4.6 ms in a frame of the Deck.
- A question: `height` with two roads 0.3 µs, `at` 1.7, `hit` 7 within 20 m and 35 within 500 (`landBenchmark`).

**The card**, 1280 × 720, ms of the whole frame with sky and clouds, and of its colour pass (`tools/bench times`):

| | RTX 4080 | Steam Deck |
|---|---|---|
| `ground-hills` | 0.69, 0.27 | 10.1, 5.3 |
| `ground-road` | 0.77, 0.33 | 11.9, 6.9 |
| `ground-from-above` | 0.71, 0.25 | 10.8, 5.7 |

**Woods**, ms of the whole frame with them and without:

| | RTX 4080, 1280 × 720 | RTX 4080, 2560 × 1440, the example with grass | Steam Deck, 1280 × 720 |
|---|---|---|---|
| inside | 1.016, 0.78 | 4.3, 2.1: sun 1.05, depth 1.1, colour 1.4 of the first | 15.4, 12.1 |
| edge | 1.02 | 3.5, 2.4 | 15.3 |
| from above | 0.90, 0.73 | 1.9, 1.5 | 12.7, 10.7 |

- The prototype added 0.5 at 2560 × 1440 inside, with thinner woods and no wood at the eye.
- Inside at 2560 × 1440: squares in place of hexagons 0.9 ms more, the mean of six frames, twice in turns; versions off by 22 and 55 mm 0.4 to 0.6 more. Discarding all leaves saves nothing: they hide what is behind.
- **Plants that go over from version to version** cost at 1280 × 720 2.7 % of the frame inside, 0.03 ms, the most in the depth, 1.0 % at the edge and nothing from above. By night by two headlamps whose maps are drawn in each frame (`wood-headlamps`, 7680 × 1440, 7.6 ms) 0.4 %, for 14 % more triangles: depth 1.6 % less, colour 1.5 and maps of the lamps 1.3 % more. Not measured on a Deck.
- **The loop**, ground, grass, woods and stones together at 100 m/s, 104 618 objects: 6 m up 0.25 on average, 0.66 for 99 of 100, 0.96 at worst; 60 m up 0.20, 0.57, 1.48. By the clock 8 of 2400 frames were longer than 2, waiting for a core on a busy machine. All is there 1.05 s after the start, once the plants are in the cache.
- A kind and shape is grown once, 0.5 to 1.6 s of a core.

**Grass**, the example `landscape` from a man's height over a meadow with a road, ms of the whole frame, of them depth and colour; the least of three runs on the RTX 4080, with a little other load, two runs alike on the Deck:

| | RTX 4080, 2560 × 1440 | Steam Deck, 1280 × 800 |
|---|---|---|
| no grass | 1.6 to 1.7, 0.1, 1.0 | 15.3, 0.6, 8.4 |
| blades | 2.4, 0.2, 1.6; 1.0 M triangles | 19.4, 1.7, 11.5; 0.63 M triangles |
| half as dense | | 17.4, 1.2, 10.1 |
| to 45 m | | 18.9, 1.6, 11.1 |
| cards | 1.8 to 1.9, 0.3, 1.1 | 16.9, 2.4, 8.5 |

The prototype added 1.0 and 8.9 ms, its colours counted in each pixel. Tried, on the Deck for the most part:
- blades of 1.3, 1.8, 2.1 and 2.4 pixels at the foot: 1.7 ms from 1.8 to 2.4, and so much steadier when the eye moves: the second difference of three frames, 30 to 50 m away, is 3.6, 2.6 and 2.0 of 255 for 1.3, 1.8 and 2.4. At 2.4 they look like leaves of maize;
- fewer of them far off, the power of the distance 2.2 for 1.7: 1.4 ms less, and a dark band at 20 m where the ground shows;
- without the light that comes through 1.1 ms less, without the glance of a blade 0.35: a meadow against a low sun lives by them. All its light is 2.5;
- the loop: 0.07 ms a frame on average, 99 of 100 within 0.21, at 100 m/s, 6 m up.

Where the colour pass goes on the Deck, on its dearest stand, rock and meadow at a low angle, 8.7 ms: **5.6 stay when the ground is of one colour**, the light of the engine. Less by pictures 1.3, noises 1.0, windows 0.6, the second size of turf 0.4, rock 0.1.
No part is dear by itself, so the look keeps them all. Tried there and not taken:
- pictures with an anisotropy of 4 or 2 at most: 0.3 ms, for a blurred meadow;
- noises without anisotropy, and a narrower band where two windows are mixed: nothing.

**A plain look**, the Deck at 1280 × 800, the mean of 240 frames by a sun that moves (`landscapeBenchmark`), at the edge of a wood; one frame is no measure, for clouds and maps of the sun are drawn by pieces, in some frames and not in others:

| | ms |
|---|---|
| as it is | 22.2: colour 10.8, depth 4.4, clouds 3.9, maps of the sun 0.9, glare 0.8 |
| `GroundLook.isPlain` | 0.2 to 0.7 less, the most over an open meadow |
| cards in place of blades | 3.1 less; blades half as dense to 45 m 2.4 to 2.7 less, and they are blades: taken |
| 2 samples; `Tent5`; `lodPixels = 2` | 2.1; 1.0; 1.6 less, of the last 0.2 where no tree is near |
| `CloudsDetail.light` | 3.0 less |
| trees to 1500 m in place of 5000 | 0.3 less: not taken |
| maps of the sun of 1024 | 1.2 less, by `AppQuality.Light` |
| all of them | 11.4, 95 of 100 frames within 12.8 |

In a window over its display of 90 Hz, 1200 frames on the way at 2, 5, 20 and 50 m/s: 88 to 92 a second, 99 of 100 within 16.1 ms, none over 20. As it is 44 at 20 m/s.
**The Deck lowers its clock when the card has time to spare**, by a third: `glare/filled`, the same work in each frame, tells by which clock a number was.

**A land is as high as it is.** The sun's maps are drawn anew the more often the higher all is that casts (`light/DESIGN.md`, "The sun turns by steps"). Patches that are hidden 20 km down and the room of 12 cells in the box of a patch were taken for heights, 21.5 km in all: a whole map was drawn in every frame,
0.33 ms on the RTX 4080. So what is hidden is smaller than a millimetre, which `CasterHeights` leaves out, and the ground is of `VertexMovement.givesHeight`: 0.4 km, 0.06 ms, by the same steps of half a texel. Longer steps, of 4 texels, would save 0.6 to 0.9 more on the Deck and were not taken: a shadow would go by 4 texels at once. By an eye that stands, 960 × 540, at ten and a clock of 36, at most 171 pixels change by over a tenth from one frame to the next; with a thing 20 km down, as before, 235.

Openness counted in 16 directions in place of the few it has: no difference to see.

## 12. Roads
- **The line** (`RoadCurve`): from point to point a polynomial of the fifth degree, with a heading and a curvature at each point that both sides share. The turn at a point is shared out to its two chords by 1 / √ of their lengths, so the longer one stays the straighter; the curvature is the geometric mean of those of the two
  arcs that leave the point so. Tried, by the least radius and the greatest change of `v² / R` in 2 m of way at 20 m/s:

| | the ring of `README.md` | six uneven points | a serpentine, 150 m and 24 m by turns |
|---|---|---|---|
| Catmull and Rom, as it was | 48 m, 2.1 m/s² | 3 m, 82 | 6 m |
| arcs of circles through three points, over into one another by cos² (C. Yuksel, 2020) | 130, 0.1 | 21, 3.9 | **its turns cross each other**: an arc over a long and a short chord leaves the long one by 80°, and a block of 200 × 60 m becomes a circle |
| this | 86, 0.23 | 13, 8.7 | 12, half of 24 |

  It leaves the chords, and so the roads of before, by less than the arcs do. Shares by the length itself make bends tighter by 15 %, equal shares let straight pieces bulge by 20 m.
- **It is laid once**, in points 2 m apart, closer where they would be over 2 cm off a tight bend: at 6 m the painted lines had corners, and `height` is 7 % quicker, no more. Squares of 48 m know the segments that are near, so a place far from all roads costs one look into a table. It reads x and z from an array of
  numbers: by points `nearest` was three times slower once the JVM had compiled it for places far from the road, where trees are asked for. A place on the line is one number, the segment and the share of it, for a pair would be garbage in each question.
- **Heights along a road** are the mean of 2 `bank` to both sides, three times over. A bridge is made straight before that, or the valley under it would pull its ends down. Where it lies on an earlier road it has the height of that and its lean, and what this is off by fades within 2 `bank` (`AlongRoad.joined`): pinned
  points alone had a step at the edge of the earlier road.
- **Without `autoHeight` nothing is evened** (`RoadProfile`): between two given heights the grade is constant, with a parabola at both ends to the grade at the point, of 300 m of radius or a third of the span. The grade at a point is that of Fritsch and Carlson, so a road never goes over
  a crest that was given; the price is a climb up to 1.5 times as steep as from point to point where points are near one another. Not taken: the spline of the line, which swings over a point beside a steep one; one cubic from point to point, which makes a long climb an S.
- **Tilt is a slope to the side in the height of the land**, so normals, wheels and the ground have it with nothing more. By a speed it follows the curvature, evened by a second of way, twice.
- **A bank gets wider with the height, not steeper**, 3 m a metre: at 2.25, 34°, rock came through the turf in spots. Each piece knows its own widest bank, and so the squares that have to know it: with one width for a whole road that somewhere cuts through a mountain `height` took 0.51 µs in place of 0.45.
- **Beside a road its height is that of all its pieces near by** (`beside`), by the square of `(bank - far) / far` from the edge: there the nearest alone counts, at the end of its bank none. By the nearest piece alone there was a step half way between two turns, 4 m at 24 m apart on a slope of 14°.
- `height` over an island with two roads takes 0.45 µs where it took 0.42 before the banks were so, `at` 2.2 as before, `hit` 10 within 20 m and 48 within 500 where they were 8 and 38 (`landBenchmark`, a machine with other work).
- The width is not told to the shader: it is what is between the metres from the middle and those from the edge, rounded to 1/16 m, for both are floats of 16 bits.
- **Things beside a road** ask the line, not a drawn picture: a place on the road from its heights and its lean, one beside it from `levelled`, for another turn may be nearer there. To the left is evened over the corners between segments, or a rail in a bend had a step in its direction each 2 m.
- **What is swept is sheared, not turned** (`SweptMesh`): uprights stay upright, and the width goes up with the lean, so a kerb lies on a leaning edge and a wall does not fall over. It takes the points of the line as its outlines, so in a bend it is as fine as the painted road, and pieces of 100 m are parts of one node, whose common edges the import keeps.
- **A bridge is pieces of its road that are no ground** (`RoadLine.isDeck`). `nearestOnGround` does not know them, so a road below a bridge of the same line stays a road; `nearest` does.
- **Its banks**: from the end the road's height falls under the deck by 2.25 m a metre to all sides, 4 m of it at least and 70 % of the bridge at most. Not refused when that is too short: a point dragged in an editor would end the program. Both banks together lay 0.8 m over the valley in the middle, so each counts no farther than to its other end.
  Each sinks by the weighted mean of the pieces near by, as heights beside a road do: by the nearest piece alone there was a step of 0.48 m beside a bridge in a bend; now 8 cm.
- **The joint**: over 0.6 m the ground goes to 0.3 m under the deck, under a plate of steel. The deck's sheet goes on for 4 m, 3 cm under the ground, for where that is coarse. Over 24 valleys of three lands the ground is 0.3 m lower than the deck or more, and beside it no more than 0.13 m higher.
- **Cells of the ground that are 8 m wide and more** may reach from the hill beside a deck to the bank and lie across the road: by numbers in 9 of the 24 places, by 0.6 m at most; no picture had shown it. So windows of texels of 4 m and more hold the ground near a deck under it (`Land.drawnHeight`): none at 8 m, at 16 m 7 places where it was 14.
- **Deck and box are two surfaces, 0.25 m apart**, and keep their versions within 0.1 m: with 0.05 m and versions of any error the box came through the road, pale patches seen from 60 m.
- **One text for asphalt**, `asphalt.glsl`, of the ground and of the deck: at the place in the world and the metres from the middle, so grain and lines go on over the joint. Ruts of an earth road end before the boards.
- **The highest deck that is not over `y + 0.5`** is one rule for over, under and through. Boxes of 16 pieces keep far bridges cheap: on one `floor` takes 0.82 µs where `height` takes 0.25, beside its road 0.45 and 0.24.
- `land.line` is a `RoadLine` that is in no list of the land. A class of its own would have had `length`, `point`, `place`, `places` and `swept` again.
- **A road on the ground is painted**, with no second surface that flickers, floats or sinks; a mesh is only what no height at a place can say. Roads are heights of a `Land`, for a wheel asks where there is no picture, and so no module of their own.

## 13. The ground for rays
Asked for by `GroundLook.isSeenByRays`: a coarse mesh of the land around the eye that rays alone meet, `RayGround`. Off, or where no rays are, nothing of it is made; switched off between two frames all of it is closed.
- **Five grids, one over the other** (`RayGrid`), 32 × 32 cells of 1, 2, 4, 8 and 16 m, each whole, a `LiveMesh`. What a ray meets from above is the highest of them, and each goes on under the finer ones, so there is no seam to close and nothing to be seen through it. A grid goes on by 4 of its own cells when the eye is so far from its
  middle, and **what a corner has follows from its place alone**, so cells that stay are as they were. Each coarser one lies lower by 5 cm a metre of its cells, so the finer is on top.
- **Never over the land.** A corner has the height of the land less the most that the cells around it reach over the land, asked at 4 or 8 places along a side. Between two places the land may lie deeper than both, at the foot of a bank: by as much as its heights bend there, which is taken off too. So an even slope
  loses 5 cm, and a strip of 5 m that a program has lowered under its own asphalt, with banks of 77°, keeps the asphalt free: `RayGridSuite`, over 23 lands. In a plot the land counts 0.5 m lower, for the mesh of the program has chords of its own. On hills it lies 0.06 m under the land with cells of 1 m and 1.1 with those of 16, on the average.
  Not taken: the lowest height around a corner, which on a slope of 45° is 2 m too low with cells of 1 m.
- **The heights are those of the windows**, of texels of a quarter or an eighth of a cell, so nothing is asked of the land but its plots. They are counted on the executor, and thrown away if the window has left the place meanwhile. The list that colours them is recorded there too: in the loop that was 0.4 ms of it, and 96 of 7200 frames went over 2 ms in place of 7 of 6000. The meshes are written one a frame.
- **The colour is `groundSurface` itself**, drawn by the card into a picture with one pixel a corner (`RayColors`): a pixel as wide as a cell reads no pictures and gets the mean, as far ground does. It is read back two frames later, with the share of the sky under crowns and hills, and goes into the vertices. Not taken: the formula once more in Scala,
  which would drift; a texture, for a `Material` has images of a model alone. Left out of it are what goes by the distance from the eye: the dark between blades, which a ray does not look into from above, and the crowns beyond the trees.
- **The light is asked where the land is, not where the mesh is**: this lies under the drawn ground, which throws shadows, and all of it would be in its shade. `RayStandIn` of `prostor-raytracing` is the material for that: a vertex says how far up the thing is that it stands for.
- **Kinds by place are not told to it**: under birches of a `shareAt` it has the litter and the dark of a whole cover. The `CrownMap` may be closed between the recording of its colours on another thread and their drawing.
- **Water** lies over its bed, and rays see its mesh, as before. **Under a bridge** is the ground below it; decks are met as they are. Beyond 256 m, as without it, the ground of the `Planet`.
- **Holes**: a `Land` has none but its plots, and there the mesh follows `plot.height`, pits too. A plot without it counts as high as the land would be, so a cellar dug in one is mirrored as filled: nobody has told of it.
- **Measured.** The card, RTX 4080, 7680 × 1440, at 60 m/s: 0.06 ms in passes of its own, 0.04 of them refits, and 0.13 MB. With a lacquered door over half of the middle display and nothing growing, the colour pass is 0.19 ms cheaper than without the meshes and the kept one 0.06 dearer; in a wood no change was seen, but one below 0.7 ms could not be on a card that others used too.
  The loop (`flightBenchmark 60 2 75 false true`): 0.1 ms more on average, 99 of 100 frames within 1.2 to 1.4 ms in place of 0.4 to 1.0, 2 to 5 at worst; `draw` no dearer.
  **Steps**: a car at rest and the eye going on by 1.2 m a frame, 25 frames, mean change of a door in 255: in a wood 0 but for 0.6 and 0.5 in the two frames where cells of 1 m give way to those of 2, thin lines at spots of sun and at feet of trunks, for the coarser lie 5 cm lower; on a meadow 0.5 at most.
