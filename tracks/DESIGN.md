# prostor-tracks: how it is made

For who changes the module; how to use it is in `README.md`. Stands on `prostor-scene` and has no shader and no pass of its own.

## 1. Strips, and why
A track is a strip of a live mesh whose material is a `MaterialState.Marking`: drawn in the pass of colour over the ground, biased in depth, blended, lit by the shaders of the ground. So light, shadows, displays and mirrors come by themselves, and no layer flickers at 200 m.

| Way | |
|---|---|
| strips, taken | sharp at any distance; the price is by what is seen; 4000 m in 0.7 MB; many layers where a car goes round and round |
| a layer of a texture around the viewer | one layer whatever was driven; 3 cm a texel is 0.2 GB a square kilometre or fades 100 m away; every ground needs a material that reads it. Right for ruts and snow, where the ground itself changes: the calls of `TrackSource` would feed it as they are |
| decals by depth | fall on wheels and kerbs too, read the depth of MSAA, one more pass |

## 2. A piece
- **32 sections across, 64 vertices, a mesh made once** and hidden until it is taken. Pieces are a ring: the one taken the longest ago is taken again. Its indices never change; sections after the last one lie in it, so they are triangles of no area.
- **Written on the CPU, copied by `select`**: only pieces that have changed. One that is done costs what an ordinary mesh does.
- **Pieces meet bit for bit**: the last section of one is the first of the next, places are multiples of 1/4096 m and a node stands at whole metres, so both sums are exact. The picture goes on because `v` loses whole turns only there.
- **Short strokes share a piece**: between two sections of the strength 0 nothing is seen. A gap over 12 m takes a new one, for the bounds of a piece are what culling sees.
- 4 mm over the ground: the bias of a marking is enough for the plane itself, and this is for a ground whose triangles are not those of the physics.

## 3. A section
- The last one goes with the wheel. It stays after 0.5 m, or after 0.1 m where the way bends by 0.08 rad, the strength changes by 0.15 or the ground turns: 1 cm from the arc at worst.
- **A bend** turns the last section to the mean of both ways, so it is no wider and has no hole. **A corner** over 60° begins anew from the same place with an edge of its own: a mean would be a spike.
- Strength goes from nothing to all in 40 cm at the fastest; at the end it is taken back over the last 40 cm.
- A step under 3 cm changes nothing: a wheel that trembles on its place draws no knot.

## 4. Old ones
- The opacity of a section is its strength, times what its turn in the ring leaves, times what its age leaves. The turn is told for the first and the last section, and the first one has that of the piece before: strips thin out without a step at a joint.
- The age is of the section and not of the piece: with one age for all of it a new stroke brought back a dry one in the same piece.
- A change under 1/32 is not painted, and at most 8 pieces are painted a frame.

## 5. Colours beside a dry road
Chosen on asphalt of colour 0.1, `roughness` and `diffuseRoughness` 0.9, by day, in the low sun and by headlamps from behind them, from before them and aside.
- Rubber is 0.75 rough, 10 % or more off the road in each of these views. At 0.62 its shine towards a high sun is what such a road gives there, 4 % between them; at 0.8 it is lost towards headlamps instead.
- Dust has the `diffuseRoughness` of the road. With 0 it is as bright as the road by one's own headlamps.
- Water is smooth: dark from most sides, bright towards a lamp, and between the two there is a side where it is as the road.
  Its edge is soft and goes in waves of 10 to 30 cm: one broken each 3 cm was a saw where water shines, for the eye sees it at a few degrees.

## 6. Measured
RTX 4080, three displays of 2560×1440, MSAA 4, on a machine at work, 2026-12-24.

`TrackBenchmark` of the tests, µs, the lower of two rounds:

| | `select`, CPU | culling | colour |
|---|---|---|---|
| a road | 19 | 5 | 238 |
| 1000 pieces that lie still | 23 | 8 | 285 |
| 1000 ordinary meshes of 64 vertices, smaller to the eye | 9 | 8 | 252 |
| 1000 pieces, four wheels slide on | 53 | 8 | 257 |
| 1, 10, 40 strips 3 m wide over each other before the eye | 11, 15, 24 | 5, 6, 8 | 251, 484, 1337 |

- A piece at rest costs 13 ns of `select` more than an ordinary mesh: live meshes are asked whether they have changed. It holds nothing for each frame in flight. 1000 pieces are made in 50 to 150 ms.
- `tracks-worn` of `bench`, 4 km in one ring, some six layers: the pass of colour takes 3.5 ms, and 1.0 with the ground clean.
- Allocation: a new piece takes some 600 bytes, one in 15 m; else nothing.

## 7. Not done
- Reflections by rays: a marking is left out of them (`raytracing/DESIGN.md`).
- A bound of layers in one place, for the 2.5 ms above: a grid of cells that counts the strength laid in each, and nothing new where it is full. With a bound of four layers it would save less than half there, and it has to be kept as pieces go.
