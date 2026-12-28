# town

No program: the old town that `drift` goes through, all of it made in code. 18 blocks with 233 houses, a square with a fountain, a church, two gates, an avenue round it and hills.

A `ProstorApp` with `types = Town.types` shows it:
```scala
val lights = Town.build(app)
// in each frame
lights.show(hour)
```

`Town.obstacles` is what a car does not go through, `Town.ground.height(x, z)` what its wheels stand on.

## Another town
**`OldTown` is all of the plan**: crossings by their places, streets by the crossings on their way, blocks by those around them. A block is convex. Streets have a `StreetKind`, by which houses, pavements, lanterns and trees are chosen;
a side of a block that no street goes along is refused. `HouseLook` has the colours, roofs and heights that a house is picked from, `ShopSigns` the names of shops, each with its `Trade`.
**After a change raise `Town.version`**: the models are kept on the disk, for they take some ten seconds to make, and are found there from the second start on.

| | |
|---|---|
| `TownPlan`, `Outline` | kerbs and fronts, by the streets around a block; heights of the ground |
| `House`, `HouseLook`, `HouseModel` | a block cut into houses, wall to wall; what one looks like; its walls, windows, shop, roof |
| `Landmarks` | the church, the gates, the fountain |
| `StreetThings`, `Furnishing` | lanterns, trees, tables, benches, tubs, bicycles; where they stand, and where flags hang |
| `Surfaces`, `Mason`, `Wall` | faces, mouldings and holes in a wall by metres along it, up and out |
| `FacadeMaterial`, `PavingMaterial`, `WindowMaterial`, `TownPictures` | plaster with a grain and the streaks of rain under sills, stones that wheels have polished, windows; pictures, drawn at the start |
| `TownLights` | what is lit at which hour |

## The windows
A window is one rectangle. `WindowMaterial` finds for each pixel where its ray would meet the walls of a room behind: wallpaper, a lamp, curtains. The number of the room, in the colour of the vertices, decides all of it and the hour when somebody
goes to bed, so nothing is kept for a window and it is the same in each frame. By day the pane mirrors the sky, and with rays the houses across the street.
**A shop** (`ShopWindow`) has flat things in layers, each at its own distance behind the glass: what its `Trade` shows, a counter or tables with guests, lamps, shelves on the back wall. They shift against one another as the car goes by. A new trade is
one more of `Trade`, and its things in `shopGoods`, for rows of small ones, or in `shopPiece`.
**No lamp stands for a window**: what a room gives is seen, and lights nothing. The light on a pavement is of lanterns and of the small lamps under the awnings, which cast no shadows. In a ray a window is dark.
