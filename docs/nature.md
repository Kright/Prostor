# Nature: what is not built

`prostor-nature` is there: `nature/README.md`, and `nature/DESIGN.md` for how it is made.

## 1. Not at first
- Tunnels, for which a mask in the windows would drop vertices, the cave being a model, and what else roads lack: `docs/roads.md`.
- Rivers and a lake above the sea, which need lines with a slope, as roads.
- Digging, which needs a grid of changes in `Land`, asked by other threads meanwhile; tracks that stay; trees that fall.
- A kind of plant from a file, `PlantKind.of(file)`.
- More than one viewpoint: each needs windows of its own.

## 2. Tried, and not taken
The ground as a `HeightMap` in tiles: 10 km in cells of 1 m are 400 MB of heights before the first mesh. It is right for 2 km, and rays and picks see it.
