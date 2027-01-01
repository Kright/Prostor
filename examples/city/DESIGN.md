# city: how it is made

For who changes it. How it is used: `README.md`; how a city is drawn: [`prostor-scenery`](../../scenery/DESIGN.md).

**One turn of the loop is `CityProgram.fly`**: the eye, the pad, a place that was opened beside the loop, the menu, the sky, then the `ShownCity`: its camera, and its `Scenery`. The city that is shown stays until the scenery of the next one is made, and for good if that throws.
- **The flight by itself** (`CityTour`) goes over houses of more than 40 m and not between them: over Manhattan at some 400 m, over Prague at 200.
- **The view street** weighs places along forty streets by how far the nearest wall is (`CityViews`): two metres from a house a pane was half of the picture.
- **Who walks** goes by `scenery.ground`, a push and two floors a frame, and stays where he is until its cell is read. Who comes down gets the best place by one sum of metres (`PavementFinder`): the way to it, what is missing to 30 m of free sight, 16 for looking back; it is sought beside the loop. He stands by the houses, not by the kerb: of 32 places in four cities two had leaves before the eye there.
- **What fails** in a window is told, by `app.tell` or in the menu, and the flight goes on; without a window it is thrown.
- **In the tests**: `measureCity` flies over a city without a window and tells the times; `measureViews` leads the program, full screen, through its views, settings and a flight, or tells its times while you lead it (`only=watch`); `greenShot` draws one picture from any place. `compareCity` is behind `tools/city-pictures`.
