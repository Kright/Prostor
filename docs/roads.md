# Roads: a design of what is not built

`prostor-nature` has roads: a line on a `Land` that the ground is levelled to and painted by, with tilt in bends, bridges, and rails and lanterns beside it: `nature/ROADS.md`. This is a design of what they lack: corners where two meet, tunnels.
Nothing here exists but what that page tells, and nothing here is a promise.

**How sure a thing is.** **K**: known from practice. **T**: tried by numbers for this page. What has no mark is thought, not tried; **G** marks a guess that much hangs on.

## 1. A first day
**An island with a river**: a road, a bridge, a side road.
```scala
val land = Land(Lands.island(half = 2500, high = 300, seed = 7), water = 0).withRoads(
  Road.asphalt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(180, 0, 20), Pga3dPoint(480, 0, 90), Pga3dPoint(700, 0, 80)),
    bridges = ArraySeq(Bridge(from = Pga3dPoint(310, 0, 40), to = Pga3dPoint(355, 0, 60)))),
  Road.dirt(Array(Pga3dPoint(180, 0, 20), Pga3dPoint(200, 0, -60), Pga3dPoint(150, 0, -200))))   // begins on the first one: a junction, by itself
```
A road without any of it is written, drawn and paid for as today.

## 2 to 5. Line, bridge, what is a mesh, things beside a road
Built: `nature/ROADS.md` and `nature/DESIGN.md`, 12. What holds for the rest too: **a road on the ground stays painted**, with no second surface that flickers, floats or sinks; **a mesh is only what no height at a place can say**.

## 6. Where two roads meet
**By themselves**, as now, by the order of roads: the earlier is the main one, the later is levelled to it. A junction is where an end of a later road lies on an earlier, or where both cross on the ground; a bridge makes none.
- **Round corners**: `corner = 6` metres of a `Road`, the radius of its corners with earlier ones. No mesh: near both edges the distance to the asphalt is that of a rounded union, one formula of the two distances **G**, and grass, kinds and picture follow.
- **Lines that stop**: the later road has none within `corner` metres of the earlier; one that ends there gets a line across its half. The earlier keeps its middle line and loses that of its edge where the other comes in. For it the windows keep one byte more, metres to where the lines end, 2.4 MB.
- `land.junctions`: which roads, and how many metres along each, for signs, lamps and drivers.
- **A roundabout** is a small closed road with others that end on it. A road that leaves at a flat angle, a slip road, gets a long thin corner: to be looked at **G**.

**A game's, not ours**: lanes, who may go from which to which, arrows, traffic lights, right of way. The asphalt of a junction comes first: such a graph alone shows nothing on the road **K**. From `place(along, aside)` and `junctions` a game makes its own.

## 7. A tunnel
`Tunnel(from, to, high = 5)` in `tunnels` of a `Road`; `floor` needs nothing new. The rest is the dearest part of all **K**:
- **A hole in the ground**, by a mark in the windows, only within some 3 m of each mouth. Along the whole tunnel the hill became clear as glass **K**.
- **Its ragged edge lies between two rings of the mouth** 2 m apart, joined by a face; the frame is as high as the hill on each side; walls and a ceiling all along, lower than the hill is anywhere above them **K**.
- **Far off**, where a cell is wider than the road, the hole is closed and the mouth is a dark pane.
- **Its light is missing in the engine**: the sky would shine on everything within (decision 23). Walls may be darkened by their material, a car may not. So a tunnel waits for a way to keep the sky out of a place, and is no part of the first steps.

## 8. Whose they are
**In `prostor-nature`**: line, tilt, decks and corners are heights of a `Land`, and a wheel asks for them where there is no picture. `Roads`, which draws, is one more part beside `Ground` and `Grass`, that nobody pays for who does not make it. No module of its own: nobody would take it without a land, and it brings no dependency.

**What an editor would need**, and has by this: a `Road` is a value, so undo keeps the one before; the line can be laid without a picture; `grade`, `radius` and `floor` say what to show. **What is missing for it**: `ground.land = …`, that fills only what has changed. Nothing else is to be prepared.
For an editor of roads **K**: moving a point and lifting it are two tools; a handle is taken where it is drawn, by pixels; a height that was given can be given back; numbers can be typed.

## 9. In which order, and the price
How many games want it, and what one person looks at when it is done. All prices here are guesses, until `bench` has a scene of a junction. For the scale: its scene `ground-road` takes 0.77 ms on an RTX 4080 and 11.9 on a Steam Deck, 1280 × 720, with sky and clouds.

| | Wanted by | To be seen | A frame |
|---|---|---|---|
| 4. Corners, lines that stop | all with two roads | a side road, a crossing, a roundabout, from the seat and from above | under 0.02 ms, 0.2 on the Deck |
| 5. `Tunnel` | few, mountain roads | in, through and out, at noon and at night | not known; first the light |

Each stands alone: after any of them one may stop.

**Checked** by a search for the hard place in a real land, a deep valley, a steep slope, and a table over the border: road, ground, deck each half metre. A made-up hill showed no fault that the real one had **K**.

## 10. Not planned
- Streets of a town with pavements and crossings; lanes that begin and end; a road built of strips. An outline along a line is as far as it goes.
- A road that finds its own way from A to B, with hairpins. It would give points, so a game may have one.
- Ruts, holes and wear that grow; puddles belong to rain. Dashed lines: they need metres along the road in the windows, 4 to 8 bytes a texel **G**.
- Bridges that move or break, arches and cables: a model, over a `Bridge` with `isDrawn = false`.
