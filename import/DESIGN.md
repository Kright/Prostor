# prostor-import: how it is made

For who changes the module; how to use it is in `README.md`. A model in, a prepared one out, of the same type: LODs, tangents, order of vertices, mips, block compression. All native tools live here:
`lwjgl-meshoptimizer` (0.12 MB a platform), `lwjgl-ktx` (its Java classes, with a libktx of our own build, 2.5–2.8 MB: `natives/DESIGN.md`), `lwjgl-stb`.

`maxImageBytes` limits the images as they come out, RGBA8 without mips, once for each use, by their headers, before one is decoded. A ready file that is in the given arena already is not copied.

**Devices without BC**: libktx turns the same UASTC into ASTC 4 × 4, which most of them read: one more `TexelFormat`, not made yet, for where RGBA8 hurts.

## Meshes, once for each `Mesh` object

```scala
object MeshPreparer {
  def prepare(mesh: Mesh, withTangents: Boolean, seams: Set[Pga3dPoint] = Set.empty, leaves: LeafMaterial | Null = null, limits: LodLimits = LodLimits.none,
              meshlets: MeshletLimits | Null = null)(using Arena): Mesh
}
object SeamFinder { def sharedPlaces(meshes: ArraySeq[Mesh]): Set[Pga3dPoint] }       // of the drawn parts of one node
```

| Step | By | Notes |
|---|---|---|
| 1 `VertexMerger`: equal vertices become one | `meshopt_generateVertexRemapMulti` | vertices not used and triangles with two corners in one vertex go |
| 2 `TangentBuilder`, if wanted and absent; vertices split where tangents differ | `meshopt_generateTangents`, option 1 | that is MikkTSpace; LWJGL lacks the name |
| 3 `LodBuilder`: LODs, by `MeshSimplifier` and `LodMeasure` | `meshopt_simplifyWithAttributes`, normals and uv, `Permissive`, `Sparse` | each from the one before with half the triangles; the error is measured. Leaves go on by `FoliageBuilder`, below |
| 4 `VertexOrder` | `meshopt_optimizeVertexCache` for each LOD, then vertices by the coarsest LOD first | not for overdraw: there is a prepass |
| 4a `MeshletCutter`, if asked for: the triangles of each version by pieces | `meshopt_buildMeshletsFlex`, `meshopt_computeClusterBounds` | between the two halves of step 4; Meshlets, below |

Each step is a mesh in, a mesh out, in the given arena. **A mesh that comes with LODs keeps them**, with their errors as given:
steps 1, 2 and 4 go over all of them, each gets tangents of its own, step 3 is left out.

- **The sign of the tangent must be negated for glTF**: the generator takes v as growing upwards. On `NormalTangentMirrorTest` all 15 720 corners
  then agree, signs and directions. Where uv has no direction it returns x, be the normal x or not: we take another one across the normal.
- **Tangents follow the uv of the mesh, not `Material.uv`**, for materials with different ones may share it: where that turns or mirrors a normal map,
  the shader turns the x and y it has read back.
- **All three tools take the square of the triangles that meet in one place** (`CrowdedPlaces`), nanoseconds by the square: tangents 0.6,
  simplification 19 where the vertices there differ, the order of vertices too; a fan of a million would take hours. Beyond 2 s so reckoned, and
  1 µs an index more, a mesh is only merged, without new LODs and tangents, and the model gets a note: 10 200 triangles in one place are the most,
  5000 sides of a flat-shaded cone and any usual surface pass. A buffer of zeros loses its triangles in step 1.
- **The error tells what the eye sees** (`LodMeasure`, by the tree of boxes of `SurfaceDistance`): for a point of the original, the least over the
  triangles of the version of `√(distance² + min(width², (½ width × |Δnormal|)² + (metres per uv × |Δuv|)²))`. A texture that has slid by so many
  metres is as wrong as a surface that has. A normal is as wrong as the triangle would be, were it turned about its middle: its edges move by so much.
  Where the triangle is one pixel wide nobody sees inside of it, so neither counts for more than its width. Of 10 000 points, four in a triangle, it
  is the 99th percentile, by number and by area, whichever is larger, never below the version before: a lost floor of large triangles is seen by its
  area alone (`ToyCar`: 0.028 of the radius by number of vertices, 0.16 now). Compared with pictures at falling sizes, 100 versions, the ranks agree
  by 0.49, those of the bare distance by 0.39. The price: 1.18 times the triangles where a pixel is 0.005 of the radius, 1.1 at 0.01, 1.26 at 0.02,
  1.43 at 0.05 (21 meshes); smooth ones pay nothing, bevelled boxes and loose parts do. 0.14 s a version of the rock, against 0.11 to make it.
- **An open border counts by its farthest point** (`BorderMeasure`), not by the 99th percentile: a disc with a corner in the middle becomes an octagon and loses none of the points above, which lie inside of its triangles, and behind it the road is seen.
  The dial of a car, 8 cm wide, had versions of 20, 10 and 5 triangles, all with an error of 0.3 mm; now the one of 20 has 1.0 and is the last. A border is of edges whose triangles have one third corner. The way is from the old border to the surface of the version, and from the new one to the old surface, a ring that grows
  into its hole; to the same loose piece, for beside a disc lies its rim. Not from border to border: a slit that closes, of two sheets not quite joined, was then as wrong as it is long (`ToyCar` 6 times the triangles). No more than half the size of that line of the border: a twig, an open tube, that
  has lost its end is as wrong as it is wide, else `island_tree_01` had 1.8 times the triangles. Leaves by thousands are left out. The price: of the 12 fetched models 10 draw as many triangles as before where a pixel is 0.002 to 0.05 of the radius, `FlightHelmet`
  1.11 times at 0.005 and 0.01, `ToyCar` 1.54 at 0.002. Up to twice the time for a mesh with much border (`ToyCar` 2.5 s for 1.2), nothing to be seen on a car and a track. Twice the way as the error: more triangles and the slits no thinner. A piece closed at once, a hole of three corners, is not seen.
- **Bones** (`TrialPoses`): a tube that is straight at rest loses its rings for an error of 0 and is a stick when it bends. Nobody here knows the poses of a program, so the mesh is posed twice, curled by 1.5 rad along its
  longest side, towards each of the others, and each bone turned by up to some 0.3 rad of its own. The ways of a vertex into both poses are attributes of the simplifier, 1 m of them as bad as 1 m of the surface, and the error is the largest at
  rest and in both. Vertices at one place with other bones are a break. A tube of 3100 triangles bent by 0.5 to 2 rad: a version loses 0.1 to 1.5 of its error (`BoneLodsSuite`). The price is three measures a version for one, of meshes
  with bones alone. Not tried in a pose: a stretch, and a turn far beyond 1.5 rad, where a version may lose some times its error. Leaves with bones get no larger leaves.
- **Measures tried and left**: the number of meshoptimizer lies both ways, 0.15 m for 0.045 on the rock, 0.06 m for 1.07 on leaves; the whole width
  for a turned normal: 1.5 to 2 times the error on rough rock for ranks better by 0.01; no cap by the width: one tiny part lost gave 1.4 radii for
  0.05, as uv jumps to another chart; from the version back to the original too: the ranks agree no better; 20 000 points: the same errors within 7 %,
  twice the time.
- **What it does not see**: uv counts without a texture too, and by the mean of metres per uv over the mesh; a uv without area (a palette) is not
  compared; nor is what a version has beside the original. Where big triangles cross each other everywhere the boxes help little: 320 000 of them
  would take 44 s, so fewer of the points are asked and it is 5.
- **The simplifier is given normals and uv**, a radian as 0.25 of the longest side, a metre of texture as half a metre: 6 to 9 % fewer triangles than
  normals of 0.5 alone at pixels of 0.002 to 0.02 of the radius, 2 to 6 % more beyond; the cloth of `ToyCar` slid by 0.034 of the radius in its first
  version, now by 0.005. Left: normals of 0.1 (8 % more on rock and tree) and of 1 (2 to 9 % more), uv of 1 (up to 12 % more), creases protected
  always (up to 9 % more) or while half can go (up to 3 % more), `Regularize` (2 to 18 % more), `Prune` (no change).
- **The chain ends** before a version that removes less than 15 %, has **less than 0.85 of the area** of the original or an error over a tenth of the
  radius: those of 0.15 to 0.26 show holes at the very size they are for. Without the area foliage goes bald: the leaves of `island_tree_01` keep 0.92
  at a quarter of the triangles, 0.61 at a sixteenth, then nothing at all.
- `Permissive`, as every vertex of a flat-shaded mesh is split: without it such a rock gets no version, with it six, down to 32 596 triangles, in 8 s.
  A smooth one comes out as good as without. **Breaks of uv, of colour and of the sign of tangents are protected** from it, or a triangle would reach
  from one chart or paint into another; a mosaic, each triangle of another colour, gets no versions. Within its error a version may reach out of its
  chart and show what lies beside it in the image (the brace of `Lantern`). `Sparse` looks only at the vertices still in use: the same errors, on that
  rock without uv 7.4 s against 13.3. Simplifying from the original each time was tried: 7 s against 1.2.
- **Seams**: vertices that share a place with another part of the same node are locked, so parts with different materials do not crack. `SeamFinder`
  gives the places, the union over the nodes that hold a mesh goes into `prepare`; a collision mesh among them would lock the picture whole. Different
  nodes that touch may crack: `HeightMap.tiles` are parts of one node.

### Foliage: fewer and larger leaves

Where the simplifier must stop, loose leaves go on: `FoliageBuilder` halves them down to some 128, by `LeafThinner`. Each triangle left is a leaf by
itself. Of a group of neighbours lit alike one stays, moved to the middle of the group and enlarged to the area the group shows. No chance in it: the
same bytes on every run, and the leaves of a version are among those of the finer one.

| Step | |
|---|---|
| `LeafFinder` | leaves are 32 or more loose pieces, flat (a round tube is not), no longer than the radius, half of the surface or more, a fifth of them off any three axes (or they are slats, windows, tiles), **under materials that are all cut out or double-sided**. All else keeps its versions bit for bit: of the fetched models only the leaves of `island_tree_01` are foliage. A trunk in one mesh with leaves gets the versions of a body, and the mesh takes from both by the smaller error |
| `LeafVisibility` | what is seen of each leaf from 24 sides, the near ones before the far: 0.59 of the leaves of a crown give 0.8 of what is seen |
| `LeafGroups` | halves of equal seen area, across the widest of place and normal |
| `ChosenLeaves` | the leaf that keeps the sum of facing ⊗ normal, what light finds on the whole; the rest goes on to the next group. A double-sided one may be turned over |
| `LeafThinner` | one factor for all of them, until they cover as much as the first ones do; narrow blades grow across first. The end: leaves have moved by 0.18 of the radius, some side covers more or less by 0.06, or is brighter or darker by 0.09 (`LeafVisibility`) |
| `CutOutMasks` | the opacity, from the alpha under the uv of the leaves: 0.5 taken as 1 loses 0.3 of the cover at the end, taken as 0.2 it adds 0.1. A second decoding of the image, for foliage alone |

- **The error is how far the leaves have moved**, the root of the mean square over the seen area, joined with that of the version thinned. Where a
  pixel is as large, the versions of a made crown, one of small leaves, a lawn, leaves far apart and those of `island_tree_01` cover within 6 % of the
  first and are as bright within 6 %, and no more than 4 % of the pixels differ from all neighbours by over 0.16; solid models at theirs: 0.3 % at
  the median, 4 % at the 90th percentile. `LodMeasure` gives 0.8 to 1.7 m where 0.2 is right: it looks for each leaf in its place.
- **Few leaves are lit by chance**: of 12 trees of 520 triangles drawn on the RTX 4080 under one sun, a version of 256 differs in brightness by 0.03
  (the root of the mean square), of 128 by 0.066, of 64 by 0.14, to no side. So 64 is refused, save for the few that happen to fit. With 0.06 as the
  limit the versions of 128 and the bushes' go too, and the street of `bench` takes 8.4 ms on the Steam Deck in place of 7.6.
- **A meadow is no crown.** In a track of a car simulator, 6.4 million triangles, tufts of 4 triangles and 1.1 m stand in meshes of up to 280 m, 3400 in each; bushes and hedges are alike. One tuft in place of two is off by 0.4 to 1 m, so it
  would serve from 600 m on, where few of them are drawn, and from above 5 to 6 % of its pixels are missed. So what is flat as a whole (height under 0.3 of the side), of small cards (under 0.05 of the radius) and
  so sparse that side by side they would not cover the disc of its sphere has the versions of a body, that is none. The cut-out meshes of that track, 875 of 3.0 million triangles, take 2 s in place of 48 with 8 threads on a busy machine, and
  1.8 times less room for indices of grass. Neither is such a mesh cut into pieces by place: in cells of 25 m, 17 times as many objects, a view of 60° from the road has 455 000 triangles of grass and bushes in place of 537 000, and 22 000 in place of 64 000 with
  the distances at which that simulator hides them.
- **Tried and left**: whole squares as leaves (2.9 % of the pixels missed for 1.1 at the same size); leaves without regard for light (0.88 of the
  brightness for 0.95 to 1); groups of equal area, not of the seen one (a little worse); all leaves by one growth in length and width (lawns cover 1.2
  to 2); an error by the size of the new leaves (right for crowns, 3 to 10 times too small for leaves far apart); the mean normal of the group, or the
  light of 144 pairs of eye and sun instead of the sum (no better); choosing anew by the light that the version has shown, eight rounds (as good as
  chance).
- **Not cards and impostors**: a version has the material of its mesh, so a picture of a crown has no place in it. Nor were they needed: 128
  triangles for a crown.
- **What to know**: enlarged leaves reach out of the mesh, so its sphere grows, by a fifth for a crown of squares of 1.5 m. Leaves let go of seams.
  A JPEG without alpha darkens far leaves by its background, larger ones less: `island_tree_01` grows brighter by a tenth from version to version.
  Twigs, loose tubes, are no leaves: those of that tree stop at 120 000 triangles.
- 1.06 million triangles of leaves take 10 s in place of 3, a crown of 520 some 10 ms (a busy machine, one mesh). A long loop in a constructor stays in the
  interpreter: `LeafView` took 13 s until it was a method. One picture serves all looks of a cloud: a new one for each took half the time of wide ones, up to a million pixels. Half of what is left for a crown is
  the drawing of leaves of three pixels.

- Collision and acoustic meshes are prepared too, but ask for no tangents. A mesh gets tangents if any drawn part that holds it has a normal map.

### Meshlets

The option `meshlets`; what they are for and what the data is: `docs/meshlets.md`. `MeshletLimits.standard` has all numbers in one place.

- **Where**: in `VertexOrder`, once the triangles of a version are in the order of `meshopt_optimizeVertexCache`. The tool cuts them, the triangles are written back piece by piece, and only then vertices get their numbers, by the coarsest version
  first, as ever. So a piece is a range of `mesh.indices`, a coarse version reads a prefix of the vertices, and the same indices draw the mesh whole. The bounds are of places, which no numbering moves.
- **The ball** has the centre of the tool, and a radius of ours: the farthest vertex, in `Double`, rounded up to a `Float`. **The cone** is that of the tool in steps of 1/127, which it widens by its own rounding: from 47 000 eyes that the test of
  `docs/meshlets.md` just lets pass, on made and on fetched meshes, needles among them, none sees a triangle; with a cutoff less by 4 steps a quarter of them do (`MeshletAssertions`). That is in `Double`, and triangles are what their places say: a shader
  that tests in `Float` has no more room than what is left of a step, and a needle seen edge-on may be drawn by a card, which rounds its corners to parts of a pixel, though it is turned away. Triangles without area give a cone that is never turned away.
- **The least height of its triangles**, `narrowest`, is measured here too, over the places as they are kept: without it a scene leaves nothing out by the cone (`scene/DESIGN.md`, 4).
- **Not cut**: meshes with bones; those that no part draws; crowded ones, which are only merged. A mesh drawn and used for collision too is cut. Materials that move vertices are not known here: the scene leaves the bounds alone there.
- **`meshopt_buildMeshletsFlex` with 31 to 124 triangles, split 2, cones 0.5.** Eleven meshes of `FlightHelmet`, `ToyCar`, `coast_rocks_02`, `island_tree_01`, version 0; means of ratios to `meshopt_buildMeshlets` with cones 0.25, and what share of the triangles
  is in pieces turned away whole, from 13 sides three radii away, of 0.52 that are turned away themselves:

| | Pieces | Great circles of the balls | Turned away |
|---|---|---|---|
| `meshopt_buildMeshlets`, cones 0 | 1.01 | 0.94 | 0.067 |
| 0.25 | 1 | 1 | 0.075 |
| 0.5 | 1.00 | 1.11 | 0.086 |
| 1 | 1.04 | 1.55 | 0.103 |
| `Flex`, split 2, cones 0.25 | 1.02 | 0.93 | 0.075 |
| **`Flex`, split 2, cones 0.5** | 1.02 | 1.00 | 0.086 |
| `Spatial`, 31 to 124, fill 0 | 1.71 | 0.49 | 0.052 |
| `Scan`, cut as the triangles come | 1.00 | 3.36 | 0.070 |
| 128 vertices, 124 triangles, cones 0.25 | 0.70 | 1.01 | 0.054 |
| 128 vertices, 256 triangles, cones 0.25 | 0.47 | 0.95 | 0.037 |

  Splits help where parts do not touch: balls of leaves 0.81, of twigs 0.78. `Spatial` is to be tried again if the balls are what counts: half the size for 1.7 times the pieces, and a third more vertices when drawn whole.

- **The order inside of a piece** is `meshopt_optimizeVertexCache` over its own triangles. Vertices that a cache of 16 transforms for a triangle, the mean of the same meshes: 0.72 uncut, 0.76 so, 0.81 as the tool leaves them, 0.82 by `meshopt_optimizeMeshlet`, 0.87 by its level 3.
- **Stored** behind the indices of its version, in the piece of the file that the version has: so coarse versions come with their own, and `MeshStreams` shifts the ranges where finer ones are missing. A model with meshlets has a head of its own, `PackedCutHead` around the same
  `PackedHead`: **files without meshlets are those of before, byte for byte and by name**. The limits and `MeshletCutter.version` are in the name of the file, so another number makes other files, and only of models that are cut.

A laptop with an i9-9980HK, one thread, 2026-12-25, `MeshletBenchmark`, not to be compared with the numbers of the Ryzen below. Version 0 where nothing else is said, the cutoff is the mean by triangles, 1 for never turned away;
what is turned away is the mean of 26 sides, three radii off; vertices are those a cache of 16 transforms; ms are of the whole mesh, `+` what cutting adds; KB of its file:

| Mesh | Triangles; versions | Pieces; of version 0 | Triangles, vertices a piece | Cutoff | Turned away; triangles | Vertices a triangle, cut after `->` | ms | KB |
|---|---|---|---|---|---|---|---|---|
| `coast_rocks_02` | 1 260 423; 10 | 26 983; 13 302 | 95, 64 | 0.74 | 0.14; 0.51 | 0.67 -> 0.72 | 7 288 + 3 471 | 48 370 + 864 |
| `ToyCar`, body | 88 837; 4 | 2 465; 1 189 | 75, 63 | 0.67 | 0.17; 0.52 | 0.84 -> 0.86 | 1 449 + 149 | 3 887 + 79 |
| `ToyCar`, cloth | 17 605; 8 | 376; 186 | 95, 64 | 0.71 | 0.15; 0.53 | 0.67 -> 0.71 | 518 + 37 | 462 + 12 |
| `island_tree_01`, trunk | 34 787; 6 | 787; 385 | 90, 63 | 0.86 | 0.06; 0.50 | 0.70 -> 0.74 | 456 + 77 | 953 + 25 |
| `island_tree_01`, leaves | 1 060 032; 15 | 40 838; 15 113 | 70, 61 | 0.92 | 0.04; 0.51 | 0.88 -> 0.88 | 16 236 + 2 110 | 67 970 + 1 307 |
| `island_tree_01`, twigs | 504 584; 3 | 12 023; 6 603 | 76, 58 | 1.00 | 0.00; 0.50 | 0.72 -> 0.74 | 2 347 + 860 | 20 463 + 385 |
| `FlightHelmet`, leather | 21 896; 6 | 500; 244 | 90, 64 | 0.57 | 0.19; 0.50 | 0.69 -> 0.74 | 459 + 46 | 610 + 16 |
| `FlightHelmet`, hose | 19 680; 3 | 375; 214 | 92, 63 | 0.99 | 0.00; 0.51 | 0.63 -> 0.72 | 172 + 36 | 500 + 12 |
| `FlightHelmet`, metal | 20 096; 4 | 499; 249 | 81, 63 | 0.95 | 0.02; 0.51 | 0.76 -> 0.79 | 323 + 34 | 608 + 16 |
| `FlightHelmet`, rubber | 24 178; 5 | 549; 280 | 86, 63 | 0.97 | 0.01; 0.50 | 0.65 -> 0.74 | 502 + 45 | 663 + 18 |
| `FlightHelmet`, plastic | 8 136; 5 | 186; 91 | 89, 63 | 0.74 | 0.12; 0.54 | 0.71 -> 0.73 | 359 + 34 | 226 + 6 |
| `Lantern` | 3 274; 4 | 92; 45 | 73, 62 | 0.94 | 0.03; 0.53 | 0.83 -> 0.86 | 307 + 6 | 106 + 3 |
| `Lantern`, pole | 872; 3 | 32; 15 | 58, 63 | 0.98 | 0.00; 0.53 | 1.08 -> 1.08 | 42 + 1 | 35 + 1 |
| `Lantern`, chain | 1 248; 2 | 23; 15 | 83, 61 | 1.00 | 0.00; 0.50 | 0.66 -> 0.75 | 31 + 2 | 32 + 1 |
| `ToyCar`, glass | 2 494; 5 | 62; 29 | 86, 62 | 0.41 | 0.26; 0.51 | 0.73 -> 0.76 | 219 + 5 | 72 + 2 |
| `FlightHelmet`, lenses | 736; 5 | 20; 9 | 82, 59 | 0.84 | 0.08; 0.55 | 0.67 -> 0.73 | 46 + 2 | 21 + 1 |

- **Pieces are full by vertices, not by triangles**: 58 to 64 of 64, 58 to 95 triangles of 124. 128 vertices would take 124 triangles in 0.7 of the pieces, with over a quarter fewer turned away.
- **A cone finds a third of what faces away at best, and mostly far less**: 0.19 of the triangles of 0.50 on leather, 0.17 on the car, 0.14 on the rock, only smooth glass gives a half, **0.00 to 0.02 on hoses, twigs, metal of small parts**: a piece that goes round a tube has no side. These need the ball: the display and what stands before.
- **Drawn whole it is a little dearer**: 6 % more vertices by a cache of 16 on the mean, 15 % at most (hose, rubber, chain); by the rule of meshoptimizer for NVIDIA 3 %, 8 at most. Whoever sets `meshlets` and culls none pays this.
- **The time**: 2 to 21 % of a mesh, 13 to 48 % for those over 500 000 triangles, 0.7 to 1.4 µs a triangle of all versions there. **The disk**: 1.8 to 3.1 % of the meshes, nothing of the images.

## Images, once for each image and use

| Use | Prepared | Mips |
|---|---|---|
| base colour, emission, `Color` | BC7 sRGB | averaged as light, weighted by alpha; that of an `Opaque` material loses its alpha, but not under a type of the program, `slot`, whose shader may read it |
| base colour of a cut-out | BC7 sRGB | the same, then alpha is scaled in each level until as much of the picture is above the threshold as in level 0; no levels under 8 texels a side |
| normal, `Normal` | BC5, x and y | averaged and normalised; `normalScale` goes into the texels |
| surface (`Data`: averaged only) | BC7 linear | occlusion packed into R, 1 where there is none; roughness widened by the normals under the texel |

- **Normals into roughness**: `α² + 2/κ`, `κ = (3r − r³)/(1 − r²)`, r the length of the mean normal, α the square of roughness. The factor is 2
  (Karis 2018); 1 and 1/2 are in print too. For α 0.05 and slopes of 0.15 the best lobe has 0.209, the formula gives 0.210, with 1 it is 0.153. The
  sum holds for the final roughness only: with a normal map the roughness factor always goes into the texels, and a missing surface map is made.
- **What has gone into the texels is 1 in the material**: `normalScale`, `occlusionStrength`, with a normal map `roughness`. Without one the factor
  stays a number, so materials that differ in it alone share the image. The threshold of a cut-out is divided by the opacity, which is a part of
  the alpha that is compared. Occlusion wraps as the surface map does; a note says so where they differ.
- **A `RawImage` is taken as if it were decoded**: it gets mips and blocks as the file with the same texels does.
- **A `TexelImage` is taken as prepared**: it is copied, its numbers stay. Occlusion cannot be packed with it, nor can a prepared normal map widen
  roughness: notes.
  Without BC its blocks are unpacked, as those of a file.
- **Maps of a material may differ in size**: the larger of surface and occlusion gives the size of the surface map, the other is stretched; the
  normal map only if it is alone. Roughness is widened at each level by the level of the normal map that lies nearest over the same surface.
- **All levels in one pass** from top to bottom, in `Float`, not from the rounded bytes of the level before; besides the levels only three rows of
  each are held. An odd side takes parts of three texels, so nothing shifts. Colours weigh alpha + 2⁻¹⁶: where all is transparent they keep their
  mean.
- **Coverage is counted between texels, as a sampler mixes them**, by four samples in each: a leaf of one texel is a peak, and less than a texel of it
  is drawn. Counted at the texels alone, leaves of 24 texels covered 0.15 in place of 0.25 once a texel was half a leaf, and sparse ones 0.01 in
  place of 0.06: a forest went bald. Now within 0.02 of level 0 down to 8 texels a side, **and there the chain ends**: in smaller levels all is above the
  threshold or nothing, and a disc of 0.38 of its picture vanished where the picture was under 3 pixels. A grain of one texel ends as 0.53 for 0.50 at 16 texels a
  side. BC7 moves the share by up to 1.3 % more.
- **Decoding by `javax.imageio`, not stb**: images come from files we do not trust, and stb says of itself that it is no choice for those. The price:
  43 ms against 40 for one JPEG, 88 against 55 for a PNG. The numbers come from `read(0).getRaster`: `readRaster` gives YCbCr for a JPEG, `getRGB`
  turns gray 100 into 168; a palette is applied by us, 16 bits are rounded to 8. By the header alone are refused: a side over 16 384 texels, more than
  8 256 texels a byte of the file (deflate gives no more), a JPEG in over 100 scans: 1000 of them in 100 KB would take 20 s for 4096², out of reach of
  an interrupt. CMYK is refused too: it comes as four channels, like RGBA. A cut-down JRE needs `java.desktop`.
- **BC7 through UASTC** of libktx, level 0, then its transcoder: LWJGL has no direct encoder, and bc7enc and the ISPC one (archived) have no natives
  for the JVM. 41.8 to 47.8 dB on four photographs of ground; levels 1 and 2 take 4.3 and 14.7 s for 0.2 dB. **Alpha 255 comes back as 254** in most
  blocks, so the threshold of a cut-out, a share of the opacity, becomes at most 253.5/255 of it.
- **BC5 by stb_dxt**, 40.4 to 47.2 dB on three normal maps; it sees only our own texels. It takes the ends of each block's range; a search for better
  ones gains 1.5 dB, not done. BC4 has no use yet.

### Files with blocks

`new EncodedImage("road.dds", FileMemory.read(path))` in any map: its blocks and mips go to the device as they are, neither unpacked nor packed again.
- **DDS** with BC1, BC2, BC3, BC5 or BC7, with the header of DX10 or without: what games and their tools have, and few files are anything else. **KTX2** without
  supercompression: its reader is here for the cache, six rows of a table let the rest in. Refused by name: cubes, volumes, arrays, DXT2 and DXT4, texels
  by masks of bits without blocks (a `RawImage` takes those), KTX2 with zstd or Basis. No other container is read: PNG and JPEG hold no blocks.
- **A file with one level alone** and more than one block is a picture that nobody has prepared: it is unpacked, gets mips and becomes BC7, once, for the cache keeps it. BC7 is not unpacked: it stays as it is, and shimmers.
- **A cut-out** keeps its levels down to 8 texels a side, for the same reason as above. Its alpha is not scaled: leaves that were averaged plainly grow bald in the distance.
- Nothing is packed into blocks: occlusion beside such a surface map is left out, roughness is not widened by such normals; notes say so.
- **Without BC** (`compress = false`) BC1, BC2, BC3 and BC5 are unpacked into RGBA8 with their mips, by `BlockUnpacker`, 8 times the memory of BC1 and 4 of the others. BC7 is
  not: a scene refuses it by name there. The card itself unpacks otherwise by up to 5 of 255 (RTX 4080).
- **180 files of 2048² in BC3, 960 MB**, from the disk's cache to the scene of a running `ProstorApp` at 120 Hz: 0.7 to 1.3 s on the RTX 4080, turns of the thread of frames up to 7 ms,
  up to 28 when others keep the machine busy; 90 files on the Steam Deck: 0.7 s and 3 to 6 ms (`LoadingBenchmark`, 2026-12-23). It was 45 to 130 ms, and copies on the GPU had no part
  in it: the garbage collector had a gigabyte of arrays, all cores copied files from one arena to another, and the driver made blocks of 256 MB.

2048², one thread of a Ryzen 5950X, ms (`ImageBenchmark`, half of the rounds to warm up; others used a fifth of the machine):

| Decode | | Mips | | Encode, all levels (level 0) | | File | |
|---|---|---|---|---|---|---|---|
| JPEG, by the file | 71–107 | colour, data | 34, 32 | BC7 | 1048 (784) | KTX2 write | 2.2 |
| PNG | 81 | cut-out | 50–62 | BC7 on 8 threads | 162 | KTX2 read | 0.4 |
| | | normals, surface | 46, 49 | BC5 | 42 (31) | | |

## Threads and the cache

- Work is cut into jobs of like size: a mesh, an image to decode, a strip of 256 rows to encode (libktx gets one thread; its tables are made under
  a lock, so the first calls may meet). `ImportJobs` is a stack: a job may push others and never waits; an image begun is finished before the next
  is decoded. The largest meshes begin first. A surface map is pushed by its normal map, whose spread it takes.
- **The caller's thread works too**, so any executor does: one that runs nothing or refuses, `Runnable::run`, the one the call runs on. Helpers:
  processors − 1, no more than jobs; one leaves when the stack is empty and is called again when a job has pushed more. They are called between
  jobs only: `Runnable::run` inside of a job would hold its image while all others are made.
- **A failure or an interrupt** empties the stack, waits for the jobs already begun, then throws: the first failure, or `InterruptedException`. The
  caller may close its arena at once. Scratch of jobs is closed with `ScratchArenas`. An interrupted helper leaves, the caller goes on.
- **`ImageCache`**: a folder of KTX2 files, one for each prepared image, named by the SHA-256 of the version of our code, the format of the result and
  the whole `ImageUse`: the bytes, or size and texels, of **all** its sources (surface, occlusion, normal) and its numbers (factor, scale, strength,
  threshold). A hit costs no decoding. The same name is `TexelImage.content`, with a cache or without. `ImageCache.version` must grow when texels change, with a new
  native library too: a test holds the digest of a few images. Written beside and renamed; a file that does not read is a miss; one that cannot be written costs a note.
  A checksum of each level stands among the texts of the KTX2 (`prostorSeal`). Engines from before it read our files and write some without: those are used, and
  written once more with it.
- **What preparing meshes costs**: 3.4 s for the 1.26 million triangles of `coast_rocks_02` (Ryzen 5950X, one thread, the JVM warm, others at work: equal vertices
  0.05, tangents 0.64, nine LODs 1.0, their errors 1.3, order 0.4), 0.2 ms for one of 120.
- **One mesh is one job**: `coast_rocks_02`, which is one mesh, takes 3.4 s on any number of threads.

Whole models without `ModelCache`, seconds (`ModelBenchmark`, the best of three rounds, others used a third of the machine):

| | Threads, the caller among them | All | Images from the cache | `compress = false` |
|---|---|---|---|---|
| made: 1.0 million triangles in 4 meshes, 10 images of 2048² | 1 | 12.2 | 2.5 | 3.6 |
| | 8 | 2.0 | 0.7 | 0.8 |
| | 16 | 1.1 | 0.7 | 0.9 |
| `FlightHelmet`: 95 000 triangles in 6 meshes, 15 images | 1 | 10.7 | 0.5 | 2.4 |
| | 8 | 1.6 | 0.15 | 0.45 |
| | 16 | 1.0 | 0.15 | 0.4 |

The first call of a JVM takes a second longer. 400 rounds over a small model leave the process at 634 MB from the 100th on, 16 over
`coast_rocks_02` at 1.45 GB from the 4th on.

- **Classes** over natives: `MeshoptCalls` (sizes checked), `BlockEncoder` (a level into BC7 or BC5, `encodeStrip(i)` from any thread), `KtxTexture`,
  the only **`AutoCloseable`** of them, closed by its maker, `BlockEncoder` or `KtxTexture.write(image, file)`. A call given our address ends with
  `Reference.reachabilityFence`: natives get a bare address, which does not keep an `ofAuto` segment alive. Meshes: the steps above, `VertexGatherer`,
  which copies vertices for them. Images: `ImageDecoder` gives `Pixels` (RGBA8 in an arena); `MipChain.make(source)` asks a `MipSource` what its
  texels mean: `ColorMips`, `DataMips`, `NormalMips`, which also fills a `NormalVariance`, and `SurfaceMips`, which takes it; `CutOutCoverage` goes
  over the levels of a cut-out. `TexelFile`: a file with blocks, opened by `DdsReader` or `Ktx2Reader`: both ours, over a `MemorySegment`, since libktx accepts spoilt files and gives offsets outside its data (the
  664th copy crashed the JVM). They refuse with `IllegalArgumentException` and the name of the image; `ImportRefusals` makes it a `ModelException`.
  Joined: `ModelImport` over `MeshJobs` and `ImageJobs`; `MaterialMaps` turns a `Material` into its `ImageUse`s and back; `MipSources` decodes them.

## Prepared models

At first there was no baked model, for images took most of the time. Once they came from the cache the rest was meshes: four models with 1.4 million triangles and 29 images
took 5.4 s, and nothing streams at that price. A `PackedModel` gives them in 0.12 to 0.17 s, to the last bit the same, and in 0.34 to 0.40 when
it is the first load of a program (`PreparedModelsBenchmark` of `prostor-engine`). On the Steam Deck `FlightHelmet` takes 0.12 s and not 5.1, 0.41 as the first.

- **`ModelCache(folder)`** has `folder/models` and `folder/images`. A model is named by the way from the folder to its source, by its key, by its `ImportSettings` and by the version of the engine, so **an edited
  model takes the place of the one before**; a folder that moves together with its sources stays good.
- **`ImportSettings` is one value** for `ModelImport` and all calls of the cache; `loading` makes it in one place, `SceneImport`. As separate parameters a tool prepared without meshlets for an app that wants them. The limit of bytes is not in the names: it changes no model.
- **One thread makes a file at a time** (`FileTurn`): two cars of one file and two colours were prepared twice, side by side. Who waits looks for the file again, may be interrupted, and a `ForkJoinPool` gets another thread for it meanwhile. Between processes there is nothing: both make it, and who finds it there when done takes that one.
- **A file may become another one, or go, between two looks at it**: programs of two versions write it in turns. So `open` gives what it has written and never looks for it by its name again; who then reads other pieces than its head
  tells is refused by their checksums and opens it anew; `discard` deletes a file only while its pieces are those of the head that was read. Before, one program deleted the good file of another, which ended with a `NoSuchFileException`.
- **`ModelSource`** joins the file, the key and the version of a reader with the reader, so that a loader, a world, a tool and a test name one model in the same way. The version is inside of the prepared file and not in its name: a reader that
  changes each day would leave a file a day. A model of a file by a reader of the engine has an empty key and is named as before there were keys. Left: the name of the class of `read`, or a hash of its code, in place of the version: a lambda has
  another name in each run, and what it calls is not in it.
- **It is used while each file it was read from is what it was**: glTF, buffers and images are known by their SHA-256. Hashing 100 MB takes 50 ms, so a file whose size and times
  have not changed since is not read: `.stamps` beside the model keeps them. The time of the last change of any kind (`ctime`) is among them, which no copy and no `touch` sets back;
  Windows does not tell it, and there an edit that keeps both size and time of a file is not seen. A file younger than 2 s is hashed every time.
- **The file**: a head with its checksum (nodes, materials, sizes of meshes, names of images, sources), then the streams as they lie in memory, in pieces with a checksum each: a piece is
  one version of one mesh, the vertices that no coarser one has and its indices. Pieces go by the error of who does without them, the largest first, so **a beginning of the file is all
  meshes at about one error**. Images are files of `ImageCache`; KTX2 begins with its smallest level.
- **A part of it** is read by `packed.readLevels(packed.levelsFor(grain), images, executor)`: of each mesh the versions that are fine enough, of each image the small levels. The head tells for it what they do not know themselves: box, sphere
  and `seenArea` of each whole mesh, the largest `scale` it is drawn at, and **metres a texel** of each image, where it takes the most: 95 % of the area of that mesh is stretched no more. `ModelUses` finds them.
  Pieces that are not wanted are not read, nor checked; an image is read up to its largest wanted level, and the seal has a checksum for each. That the vertices of a coarse version are among those it is given is seen by `Mesh`, as for a whole
  one. `cache.open(source, executor)` gives the `PackedModel`.
- **Nothing in a file is believed**: the size is compared before memory is taken, then checksums, then `Mesh` looks at every index and place, before a shader can. What is wrong costs
  a note in `Model.notes` and the model is made anew. It is read, not mapped: a mapped file that is cut short kills the process. No `fsync`: a file half written before the power
  went is one that is spoilt.
- **`PackedModel.version` must grow when the same file gives other meshes, materials or nodes**, by a change in `prostor-gltf` too: a test holds the digest of three models. A change
  of the fields in the head is seen without it: codecs are derived from the classes (`PackedCodec`), and a print of their layout is in the name. So engines of two versions share a folder, a file each.
  A number that `Material` came to refuse needs no new version: such a file cannot be read, and is made anew.
- **The disk is bounded by `maxBytes`**, 20 GB if nobody says another number (`cacheBytes` of `ProstorApp`). There is a file for each source, `compress` and version of the engine, as large
  as its meshes are on the card, and an image for each content; two copies of a project in two folders have models each and share images. Beyond the bound `cache.trim()` deletes what was used
  longest ago, down to 15/16 of it. The engine calls it on its executor once nothing is being loaded, then with each 1/16 of the bound that was used more; a tool calls it itself. To list 100 000 files takes 0.4 s of one thread.
  - **What this run has used stays**, whatever the bound; if that alone is more, `trim` says so once. A world larger than the bound works, but its later runs prepare again what did not fit: give it a larger one.
  - **When a file was used is its time of modification**, set to now when it is more than a day old: many systems do not keep the time of access. So a model counts a day older than it is, or
    it could outlive its images. An engine from before the bound sets no times: what only it uses goes as if unused, and it makes that anew.
  - **Only files of the cache are deleted**: those right in `models` and `images`, no links, with a name of ours **and** our mark inside, the first bytes of a model or the seal of an image with its
    own name in it; what a killed program left half written goes by its name after a day. So an image of an engine that wrote no seals is not deleted till a newer one has used it. A home or a project
    given by mistake loses nothing.
  - **Programs that share a folder** need not agree: the least bound counts. A file that is deleted while another reads it is read to its end on Linux; on Windows by the documents too, for Java opens files
    with `FILE_SHARE_DELETE`, but until it is closed no new one can take its name: `WrittenBeside` tries for a second, then it costs a note. One that cannot be deleted stays. What is missing is made anew.
- Rejected: names by the content of the source, for each edit would leave a file for ever; one file with its images, for they would repeat; a check of times alone, for a copy
  may set them back.

## Tests

- Prepared models: all comes back as it went in; cut or spoilt at 1200 places, refused; lies under a right checksum refused by name, 4000 random heads; each kind of source changed, its time
  set back; 8 threads load one model while its file is spoilt, or load and trim. In `prostor-engine`: the light of a frame is that of the glTF to the last bit.
- Parts of prepared models: each is the end of the whole one to the last bit; spoilt pieces that are not read; a head that lies about the vertices of a coarse version.
- LODs: errors do not decrease and agree with a search through all triangles; a slid texture, a turned normal, a lost face each give the error that is
  said above; bevels are kept or their loss is an error; seams stay closed; loose quads keep 0.85 of their area and never give an empty version; a
  flat-shaded sphere gets a chain; no triangle reaches over a break of uv or a step of colour.
- Foliage: a renderer of its own in the tests compares each version with the first where a pixel is as large as the error, from eight sides: cover, brightness, pixels missed;
  twigs sparse and dense on their squares; versions nest; one-sided leaves show as much from each side; slats, windows, tubes, a wall with a few
  leaves, sheets as large as the whole keep the bytes they had; leaves without area, in one place, of a micrometre or 1000 km.
- LODs that came with a mesh: the same triangles and errors come out, each with the tangents it would have alone.
- Tangents: against derivatives of uv, mirrored ones too; those of `NormalTangentMirrorTest`, if the files are fetched.
- Degenerate meshes (no area, one place, no uv, wild uv, vertices not used): no crash, no NaN. The same bytes on every run.
- Decoding: 21 small files against Pillow and OpenCV, 3000 spoilt ones. BC7 and BC5: 40 dB on a photograph and on a normal map, by a decoder in the
  tests that agrees with Pillow on random blocks of all modes; 5 × 7 down to one pixel; strips give the bytes of the whole. 20 000 spoilt KTX2 files, as many DDS.
- Blocks: BC1 to BC5 against Pillow, and against the card in `prostor-scene`; files that Pillow has written; every byte of every level through an import.
- Mips: a black and white chequer gives 0.5 of light; coverage, as a sampler shows it, within 3 % down to 8 texels, within 2 % once encoded; a flat
  normal map changes no roughness, a rough one widens the lobe to that of the sum of lobes within 10 %. `make.py` in the resources makes the files and
  prints the numbers.
- The same bytes from one thread, 16, `Runnable::run`, a full queue, an executor that runs nothing or refuses, and a call from its own thread. A
  spoilt image, or an interrupt, beside a helper held in its work: thrown when it is done, and the arena is closed at once.
- A `RawImage` gives the bytes that the PNG of its texels does.
- Cache: a file that cannot be decoded comes out of it; cut, spoilt or foreign ones are made anew; each part of a use changes the name; 8 threads
  write one name while others read it.
- Fetched models of Khronos: whole, sound, no notes of ours.
