# prostor-scenery: how it is made

For who changes it. How it is used, and what it costs: `README.md`.

**Packages**: `scenery` is what a program holds, gives and gets, and the layers it may write beside; below it are the themes of how the usual ones are made: `streets`, `houses`, `green`, what grows, stands and moves, and `around`, the land beyond the cells. What needs no card is in `region`: its packages `surface`, `site` and `traffic`.

## A frame and the cells
- **All is one `CellWorld`** (`loading/DESIGN.md`, "Worlds by squares") over the region and 60 km around it: a square of 32 km gives way to four of 16, and so on to 2 km, then to cells of 500 m in three forms: far to 7 km, middle to 2.5 km, near to 500 m (`SceneryReach`). A wider square is there from seven times its side on, some 1000 to 1400 are held at once, whatever the region. `Scenery` asks the layers for what stands in one, and tells the lives what has come.
  Coarser forms are made first, the nearest before the others, and kept in the cache of the engine, the same bytes in each run, for two programs may make one side by side; far cells are 4 × 4 in one model, so few files. Near and middle ones are made anew each time, on a quarter of the cores.
  Far cells everywhere, as it was, were enough for 35 km: 0.3 MB of the card for each of the 40 000 of an island.
- **A wide square** (`WideSquare`) is a net of 64 × 64 on `heights.coarser`, with a picture of 256² texels painted out of `Region.groundMap`, so main roads get thin by themselves, a cloth over its woods, 9 to 17 m high, up to 8 km of side, and the light of its lamps (`LandSurface`). To 2 km it has the houses over 250 m² or 12 m; in 4 km and more roofs are points of the picture. Its water is the alpha of the picture with the shader of far cells, so a coast needs no fine net; beside a square of another size a skirt closes the gap.
  Reading its cells was no way: 32 km have 4096, 40 ms each.
- **The colours are those of the cells**: a wide square paints by `GroundCover` and `GroundPattern` as far cells do and as the shader does. A gap in brightness between two forms shows as a ring that goes with the eye.
- **The sea** is one sheet from square to square and on to the horizon, there before anything else (`SeaSheet`). A square that is all open sea is told empty and never divided. Shores lie in squares, whose own water is at the height of the sheet.
- **Land beside the region is the same squares**: `KnownLand` out of the overview, or `InventedLand` where nobody knows, both a `LandAround`. A square that has both gets both on one net and in one picture, so there is no border between two worlds. Beside the region a square is divided only as far as it can be seen from within, and to cells for who comes near.
- **It stands in `app.world`** and takes the executor of the app: memory is shared out once among it, other sceneries and the parts of the program. So it leaves the rules of that world alone: the sheet of the sea has a rule and a taker of failures of its own, and the 1.5 ms of a frame are those of its `CellWorld`.
  A pool of its own was no better: 2 km of an old town, kept on the disk, were all there after 7 to 19 s with it and after 7 to 21 without, in turn on a machine at work.
  The lives are told by `WorldStreamer.onFollow`, whoever has called `follow`: `arrived` and `left` are of the last one alone, and with two sceneries each lost what had come in the call of the other.
- **Two sceneries of one region in one app share their far models**, for these have one key: the lamps of both shine by who has told them last. Of two regions nothing is shared but trees, cars and things in the streets.
- **Ten tasks make it, not one for each core**: with 30 all of Moscow was there after 52 s and with 10 after 48, Prague after 16 to 17 and 16 to 18; with 6 Moscow took 58. Thirty took heap in pages of 2 MB faster than it grew, and the loop waited 0.3 to 0.6 s for its own page. A low priority for them (`setpriority`) won nothing.
- **A small card** gives up reach: `coarser` of the `CellWorld` draws all forms in, trees of far cells with them; when there is room the reach comes back.
- **A card that is a part of the processor** begins with less (`Scenery.settings`, `Scenery.reachOn`): the low quality of the engine at a scale of 0.85, near forms to 300 m and middle ones to 1200, no shadows of lamps. By numbers: "On a Steam Deck".
- **What fails** is thrown by `follow`, or told to who took `onFailure` and left out: a layer in one cell, a file, a square of the land around. Far forms are kept on the disk, so a gap never goes there: a square of them that fails is made once more with the gap, for the memory alone. A layer that gives a `PartFile` from afar is refused in words. A scenery closes before the card, for its threads still upload.
- **The land around**: to 10 km the map tells what is fields, wood, water and town, and how dense and high the towns are; their houses, streets and trees are invented to fit, with the roofs of that part of the world. Beyond it all is by numbers. Its ground has no bed under water: the net is cut at the true shore and comes down to it as a bank (`LandGround`); a bed on a net of 30 m showed as dark teeth along every river. In the cells beside the region stand plants as in it (`LandTrees.plants`), farther off crowns of 12 corners.
  What is asked of it for a square of 32 km is asked for 262 144 points: towns by a window of 9 × 9 took 50 s for an island; by a table of sums (`PointShares`) all of it is there in 5.
- **Dry lands** (`DrySummer` of `region`): by boxes of degrees, as the side one drives on. A colour is drawn to ochre by its own light, in the shader, in far cells and in wide squares by one table, and 0 leaves each colour the same to the bit. To multiply it kept green fields green and made ploughed ones pink. Trees are others there (`TreeKinds`): pines, olives, cypresses, thorns.
- **Light of streets from afar** is a picture beside that of the ground, for far cells and wide squares, by the asphalt between houses. Where a square has no houses it is four times as bright, for the windows are in it: without that an island was black from 30 km.
- **The sea goes on** beyond what is known straight away from the border and round its corners (`SeaBeyond`), for a map by points each 100 m, for a region without one each 10 m; `InventedLand` lies a metre over it.
- **A region without a map has no straight edge**: what grows at its border goes on beyond it as in a mirror, for 90 to 700 m by a noise, streets and roofs as meadow; fields by numbers from the border on showed it as a square from afar. Not yet as good: a wood there is a cloth of crowns beside the single trees of the region, and a road ends at the border.
- **Haze hides what is not there yet** (`ScenerySky.follow`, `Scenery.madeTo`): it stands at 6 km until all is there in its coarsest form, a few seconds, and clears then. With 3 km the town itself was brown and dull. A run that loads at once has none.
- **Night**: `SceneryGlow` lays the light of a town over the sky of the engine, by the houses a hectare and their height in the middle.
- **Nobody here knows a map or the program**: the modules hold it. A layer is given cells, never changes and holds nothing of a region or an app, but what it was made with, as the customs of a land; what changes is in its `SceneryLife`, one for each region that is drawn, so two may be in one app or one after the other: `LayerSuite`.
- **No address of the card is in a model of a layer**, for far forms are kept on the disk: the light of the houses, the wind of the water, how dark it is are told to the materials when their nodes come, in the frame before they are drawn (`ToldMaterials`). Wide squares and the sheet of the sea are told to the lives as far cells, for they have windows and waves too.
- **How dark it is** the height of the sun tells, one function for street lamps, lights of cars, the glow over the town and the eye (`ScenerySky.nightBy`); windows go by the light on them and by who is still up. By a clock lamps came on at 20.5 h and went out at 5 h on any day at any latitude, hours after the windows of a winter.
- **What is kept on the disk has the versions of its makers in its key**: `GroundLayer.version`, `HouseLayer.version`, `GreenLayer.version`, `LandSurface.version`, `GroundMap.version`, and that of the region. `LayerVersionsSuite` has a hash of what each makes of an invented square kilometre and fails until the number is raised. A hash of the classes themselves made all anew after each build, and missed what lay in classes nobody had named.
- **The level mirror of the scene is one.** `RiverLife` puts it where the nearest water is and takes away only what it has put; of two regions with a river near the eye the last in the frame has it.
- **Whether all is drawn as it was**, to the bit, says `tools/city-pictures <folder> <folder of another commit>`: nine views of an invented town and of two real ones, with an empty cache of models and with a full one, and hashes of the meshes of seven places, layer by layer in each form, which tell what has changed. So a run without a window has to be the same each time: there cells come one by one in an order of their own, and whatever is gone through is in the order it came, never by hashes of objects. The scenes `harbour-…` of `bench` show a region out of lists in each run of all pictures.
- `MadeCity` of the testkit is a town by numbers, `SketchedRegion` a square kilometre with something of each kind. Times are told by programs in the tests of `examples/city`: `measureCity` flies over a town without a window, `measureViews` tells those of the program in its window. A long frame is told with its `LoopTime`: what of it was on a core and what in the queue for one.

## On a Steam Deck
Prague of 2 km, full screen, 1280 × 800, by `measureViews` in the tests: the middle and the worst of a hundred frames of the card, ms, without vsync.

| | tour | street | far | roofs | above | river |
|---|---|---|---|---|---|---|
| at 9 h, all as on a strong card | 21, 33 | 13, 22 | 40, 57 | 21, 34 | 20, 31 | 13, 23 |
| at 9 h, as it begins there | 15, 25 | 9, 16 | 20, 32 | 11, 18 | 15, 24 | 9, 15 |
| at 21.5 h, all as on a strong card | 24, 47 | 22, 28 | 41, 58 | 22, 26 | 22, 28 | 14, 16 |
| at 21.5 h, as it begins there | 15, 22 | 10, 13 | 20, 29 | 12, 14 | 14, 17 | 9, 11 |
| at 21.5 h, the same with shadows of lamps | 22, 36 | 15, 21 | 23, 33 | 12, 14 | 14, 17 | 13, 15 |

- **The loop** takes 3 to 4.5 ms of a core, 99 % under 8. Memory: 2.5 to 3.1 GB of the card, a heap of 0.6 to 2 GB, 4 to 4.5 GB for the process, 5.7 at the very first start.
- **The first start**, its map and heights on the disk already: houses after 23 s, all of the city and the land in some form after 39, all as fine as it is wanted after 162. Later 9, 15 and 24 to 29 s. After a new build far forms and plants are made anew: 12, 15 and 96 s. Before all is fine nothing gives cores back to the loop (`CellWorld.mostTasks`): with a quarter of them from the first whole picture on, the near forms had not come after 104 s.
- **What a setting gives** in the view far by day, from 39 ms: scale 0.85 31, scale 0.7 26, 2 samples 32, no shadows of the sun 31, five levels of them 34, forms to 300 and 1200 m 36, to 150 and 600 m 30; `lodPixels` and smaller maps of the sun nothing. In the view roofs, at some 17 ms, no mirrors win 5. The same setting differs by up to 4 ms from one time to another, with the clock of the card.
- **Far trees stay**: without them the small setting won 1 ms, and the parks within the city were bald in front of woods beyond it.
- **Still over 16.6 ms**: the view of all the city, 20 ms, most of it in the main pass; and frames with new clouds, which take 10 to 15 ms more.
- **A minute of the flight** with vsync (90 Hz): card 14 ms by day and 17 by night, 1 % of the frames over 27; 109 and 133 of 5400 frames over 25 ms, the longest 57 and 54 ms. Only the jump of the view or the hour itself costs more, 0.12 to 0.17 s: the sky and its clouds are made anew at once.
- **Shadows of lamps** gave this flight at night ten to twenty frames of 0.1 to 0.26 s: `lamps/maps/page` took 90 to 220 ms of the card in one frame. Fewer texels a frame (`LampShadows.texelsAFrame` of 1 << 20, maps of 1024) changed nothing, so it is not the texels; what it is in a single map is not known yet.

## Houses
**The way of a house**: `Building` of the cell → `HousesApart` cuts blocks of an old town into rows of houses → `HouseLooks` chooses the style, the stuff of the roof and the colours → `HouseBody` of `region` makes walls and a roof → `HouseMaker` writes them into one `HouseMesh` a cell, with `RoofThings`, `Balconies` and `RowMaker` for walls and fences.
- **A facade is two triangles, and all of it is in the shader**, `house_surface.glsl`: storeys, windows, shops, ledges, stones. A vertex tells it the style, the bay, the storey and the number of floors in 24 bits where the tangent lies, `HouseCode`; u counts windows and v is metres. `WallLayout` gives each wall whole bays, so no window is cut at a corner.
- **One house that is turned** cannot have that number lie in the axes of the world, for a tangent turns with its node: eaves were magenta and chimneys had windows. So `HouseModel` counts it from the face, `HouseCodeFrame`: for a wall from its normal and what is up in it; a level roof has no direction of its own that turns with it, so roofs tell the surface alone, by the height of the tangent. Cells stay as they were, for a round wall has no one normal, and two materials a cell are one draw more.
- **What is smaller than a pixel goes over into its mean**: each line and window is an integral over the pixel and not a step. A facade at 2.5 m a pixel is as bright as at 0.2 m within 8 %, `HouseMaterialSuite`, and has nothing that flickers.
- **Nothing is random**: `HouseChance` draws by lot from the id of the house, so it is the same in all three forms and at each start.
- **What the map does not tell** comes from the land and from the neighbours: `WallCustom` has the walls of some fifteen lands by boxes, as `RoofCustom` of `region` has the roofs, and the share of roofs that slope tells an old town. In one that is dense no modern house is guessed: only a told year after 1945 makes one. Beams show on small houses of Germany, Alsace, Normandy, Denmark and, rarely, England. Colours that mappers write are names and not paints: `calmed` draws them to grey, `weathered` makes copper green dull.
- **A monument without parts** gets a form from `MonumentMaker`: steps, a pedestal, and a figure, a column with one or an obelisk, by its `role` and its height. Not one over 60 m², which is a gate or a wall of names. A tower of a town hall is a tower, with small openings and no chimney.
- **Glass** is a mirror with a tint. From above a tower should mirror the city below, which the picture of the sky has not, so the mirror leans back by as much as the eye looks down.
- **What a pane mirrors in a street** is `acrossStreet`: a row of houses as high as its own, 14 m or 22 m away, drawn where the mirrored look meets it, and the sky only over them. The map of the sky alone put clouds into the shops of a lane 8 m wide.
- **Night**: `HouseLamps` writes one small buffer that all houses read: the share of rooms with light by the hour, and how bright they are. A room has a number, and is lit if that is under the share; far off rooms are taken two by two, four by four.
- **What people come to see is lit from below**: churches, palaces, forts, towers, monuments, walls of a town (`HouseLooks.isSeen`, by `role` and `kind`), the large ones all and of the small ones half. One bit of a vertex tells it (`HouseCode.isSight`, the sign of the tangent), and the shader adds cones of warm light, one each 7 m, that fade upwards. They are no lamps to the engine and throw no light on what stands beside. From dusk to one hour, `HouseLight.sights`. At 5 cd/m² of a white wall they outshone all windows, now it is 2.6.
- **Tiles** are brown in the north and terracotta in the south (`WallCustom.tiles`). A roof that the map tells to be red gets there seven tenths of the colour of the others: as told, single ones shone out of brown towns.
- **Houses stand on `RegionHeights.land`** and reach down to the bed: by the bed a houseboat sank to its windows.
- **Nothing hangs in the air** (`HouseMaker`): a part that others stand on is flat if the map tells no roof, for under a guessed slope they hung over its eaves, a whole cathedral above its terrace; Moscow has 617 such parts with 2991 on them. A house that begins high up with nothing under it nor beside goes down to the next part of it, or to the ground. What stands on a roof reaches into it, below a parapet and a slope.

**One mesh a cell and not instances of like houses.** To a metre of each wall and 3 m of height, houses with four alike in their cell are 3 % in Moscow, 5 % in Prague, 16 % in Belgrade, 18 % in a suburb of family houses: too few to win anything, and a cell in one mesh is one object and one draw. Balconies and things on roofs lie in it too.

| triangles a cell, mean and most | near | middle | far |
|---|---|---|---|
| Prague, 235 houses | 36 000, 63 000 | 21 000, 39 000 | 5100, 12 000 |
| Manhattan, 490 houses | 49 000, 93 000 | 16 000, 18 000 | 5000, 6500 |
| a suburb, 160 houses | 13 000, 23 000 | 7500, 14 000 | 2500, 5200 |
| all of Moscow, 43 houses | 25 000, 49 000 | 3800, 18 000 | 650, 3400 |

- By `houseBenchmark` in the tests, which counts the time of its own thread alone: Prague takes 49, 34 and 16 ms a cell in the three forms, a quarter of it in `HouseBody`. The machine was at work, so it is no less than that.
- **Far** leaves out houses under 70 m² that are lower than 15 m, and corners under 2.5 m; the facade is the same, so towers keep their windows.
- **All of Moscow in one picture**, 4700 cells with some 200 000 houses, by a count of every 72nd cell: 1.3 million triangles of houses in 1283 draws; the frame with all layers takes 5.6 ms of a RTX 4080 at 2560 × 1440, and 3.5 GB of it. `measureCity at=moscow`, beside other programs on the card.

**Ugly still**: a way through the wall of a town is open to the sky, without an arch, windows have no depth beyond some 30 m, a bay window or a corner tower that the map does not tell is not guessed, party walls in a row are blank, letters on shops are bars, the houses that a pane mirrors are not those that stand there, lands end at straight borders, and Paris, Istanbul and Japan have their colours but no forms of their own.

## Ground and streets
**The way of the ground**: `GroundPlan` of `region` cuts a cell into surfaces → `CellGround` gives them heights, kerbs and banks, `BridgeSheet` each deck its sides, vaults and piers, `StreetMarks` the paint and the rails → one mesh of the ground, one of water, one of paint, one of rails a cell.
- **What it is made of is in the shader**, `ground_surface.glsl`, by a number in `uv.x` (`GroundCover`): stones, rows, stains by the place in the world, each going over into its mean when it is finer than a pixel.
- **Nothing may repeat from a hill**: textures of noise are stamps, 41 m wide, seen over kilometres. Two of them take turns by a noise of hashes of whole metres, which has no period. Fields, works and bare earth are made of such hashes alone: `GroundPattern`.
- **Far** is a picture of 128² texels a cell on 390 to 420 triangles. `GroundPattern` paints it by the formulas of the shader, or a field would change its crop as one comes nearer: who changes the one changes the other.
- **Crops** are those of the land around, or the border of the city would be seen.
- **Bare rock** has a formula of its own, `GroundPattern.ofRock`, for it is seen as a wall: dark stripes by the height and the way along the slope where water runs down, more the steeper it is, cracks, and weeds where it is flat. Stripes by the place on the map alone would be drawn out along a cliff.
- **The mirror of the water** (`RiverLife`) is put out over 250 m, where little is seen in it; from 130 m on it fades, or all banks would leave the river in one frame of a flight.
- Rails are no metal to the light: as metal they were black by night and white by day.

| triangles a cell, mean | near | middle | far | ms of one core, near, middle, far |
|---|---|---|---|---|
| Prague | 52 000 | 11 000 | 417 | 324, 33, 21 |
| Manhattan | 29 000 | 7200 | 391 | 208, 19, 15 |

On 16 threads at once a near cell of Prague takes 481 ms of its core, and 16 cells 0.73 s. Most of it are operations of JTS on polygons.

**Ugly still**: a tunnel begins without a portal; a flight of stairs that doubles back within one way is one surface, steep between its flights; some 20 pieces of ramps and footbridges in Belgrade are steeper than 30 %, where the map lets one of an upper layer begin right beside what it crosses; there are no arrows on lanes.

## What grows and stands
`GreenPlan` makes it for a cell from its `RegionCell` alone, by lot from the place of each thing (`Chance`), so a cell needs no other. `GroundUse` holds what the ground is taken by, as distances on a grid of half a metre.
- **Trees that the map has come first**, those of streets, courts and parks fill in where it is silent; where it tells some, none are added beside them. By a motorway they keep 10 m away, on building and railway land they are low and stand in groups.
- **Leaves within a metre or two of a street lamp burnt yellow**: a tree near one is cut back to 2.6 m from it, and a guessed one that has no room so is left out.
- **Lamps on a bridge** stand on its deck, those of the map too, and one that the map has in a lane, for the lanes are a guess, at the side of them that is free of lanes and paved tracks. A lamp of the map over water was once refused and still kept the guessed ones away, so the Charles Bridge was dark.
- **A fountain that is water on the map** has jets, `StreetThing.Jets`, as wide as it is: arcs of cloth, which light goes through. They stand still.
- **No parked car stands in another**: each leaves three circles, and who finds one of them taken is left out. Parkings of the map go before what is guessed along a kerb, which often lies over them.
- **From afar** the trees of 25 m are one body of 18 triangles, and of 6 when it is no more than a pixel; a simplifier took whole bodies away, so the second version is written by hand (`FarCrowns`).
- **What stands or drives darkens the ground** (`ContactShade`): the engine darkens no corners, and in the shade cars and people seemed to float. It is a marking of the colour of a street that no light of the sky falls on. Laid over a street it takes away the light of the sky alone: in the sun and under a lamp, where the true shadow is, it changes nothing, and by night there is no black disc. A patch that is black would be dark twice. It is gone where a pixel is wider than half of it, and stands 2 cm over the ground; 8 triangles. Those of what moves are parts of its model, those of standing things models of their own, in near forms alone and to 220 m: as parts of the parked cars they were 6400 objects of 6700 in a street of Belgrade, now 170 of 430. Price: under 0.03 ms of a RTX 4080 at 2560 × 1440, over a car park with 2900 of them too. `ContactShadeSuite`.
  On paving lighter than a street it is a little darker than it should be, by sun too. Trees, boats and what hangs have none.
- **A far wood is no orchard**: the middle of all trees in a square of 25 m is about the middle of the square, so its body stands by the one tree with the least lot, has half of its colour, and differs in width and height by lot (`CrownGroup.dense`). A few trees of a street keep their mean. The ground under it is as dark as the lower half of a crown (`FarGround`), for each gap was a light spot.
- By `greenBenchmark`, a core at work with other programs: 40 to 100 ms a cell for near and for middle, 4 to 12 for far, by the city.

## What moves
- **What moves** lives around the eye alone (`green`: `MovingTown`): 1500 cars to 750 m, 30 trams at the most, 20 trains to 1.8 km, 500 people to 190 m, 14 boats where a river is 60 m wide, 48 in the canals of Venice. Streets become nets of lanes beside the loop, for five cells to each side, and are made anew as the eye goes on; who drives on what both have goes on. So a net is asked of its `Traffic` and never kept.
  Where all go is reckoned beside the loop and shown a frame later, without a window at once. Those who are far are told one frame of four and cast no shadow (`Herd`).
- **What a program tells and takes** (`near`, `obstacle`, `take`) goes to a list that is copied when a step begins, for the arrays of the `Traffic` belong to the reckoning beside the loop until it has ended; so a car that is taken is hidden at once and leaves the count a frame later. Trams and people stop for it (`Meetings`), and only cars go round.
- **Solids of the ground** (`GreenLayer.solids`): trunks, posts, and what has a shadow under it, benches, parked cars and wagons, as rows of the circles of `ContactShade`. A car of boxes would be exact and a second kind of solid; by circles its corners are open by 0.2 m.
- **Who goes first** (`Crossings`): a turn has a rank, 0 round a ring, then by the kind of the street, and one more over the way of those against it. A car asks for its turn before it comes, and with it for those after it up to a lane that has room for all of it, so nobody stands on a crossing; while it holds one, no other gets a turn that crosses it. Who comes along a lower rank within some three seconds is waited for. After 12 s one goes before all, for all of its turns at once: two that had a part each waited for each other for ever. Where a crossing has lights it is green for one street and then for the other, 18 of 44 s each; the drawn lights do not show it.
  Lanes that run together belong to no crossing, so cars also see the bodies of others on their way (`CarBodies`); who is less far waits, and goes on after 6 s if both do.
- **A ring** (`Street.isRoundabout`): nobody comes into one where cars stand, else it fills and never empties. On it one goes outwards lane by lane, three of four on the outer lane leave by the next street, and who finds no room for 6 s takes another way: by the same lane all round, those within never came out.
  Ten minutes at two cars on 100 m of lanes, before and now, `JunctionSuite`: a ring of four lanes with five streets, seconds within another car in a minute of driving 62 to 118 and 0.05, longest stand 55 to 103 and 173 s; two streets of six lanes that cross, 1.7 to 4.4 and 0, 600 and 65 s, 17 to 19 cars gone through and 809.
- **People** go over a main street where the map has a crossing or a light alone, and by pavements that lie on no carriageway of another street (`Carriageways`); over a square by a crooked net (`SquarePaths`), for the map has no ways there. Of those around Slavija in Belgrade 5.8 % were on a main carriageway at a time and now 1.3 %.
- **Trains** (`green`: `RakeShape`, `StandingTrainPlanner`). They run on tracks without `service`, and stand on seven of ten of the others and on half of those that end in a station, where none comes. A track that ends has a train stop before its end; it is taken away when it is far.
  Mappers cut a track where a platform begins, so ways are first joined from switch to switch (`TrackChain`).
- **A place may have its own cars**: `TrafficCustom`, by boxes of degrees, as `DrivingSide`.
- **Buses and trams have the paint of the town**, a body and a band (`Livery`), by the same table and by lot where nobody has looked; the scale of a place tells which, as it does for cars.
- **Trams keep apart**: 0.9 on a kilometre of track, and none is put within 220 m of one that goes the same way. With 2 on a kilometre and no such rule they stood in Belgrade nose to tail. Of pairs on a loop of track fewer than one in a hundred are nearer than 100 m within ten minutes, `TrafficSuite`.

**Ugly still**: cars do not mind trains at a level crossing, coaches and trams have no light in their windows at night, trains stop at no platform on their way, boats turn before a low bridge, and people from near are plain figures without faces.

## How a piece of land is cut into modules and names: weighed and rejected

| What | Why not |
|---|---|
| `Town`, `City` as names | an island is neither. `Terrain` is the bare ground, `Territory` belongs to a state, `Landscape` is no yard and near to `Land`, `Place` is the question; `RegionView`: a view is an eye here |
| one word for data and picture | `RegionGround`, `RegionLand` beside `Region` would not tell which is drawn. The price of `Scenery`: it stands beside `Scene` in a list of names |
| one module; one more for each of shapes, data, traffic; a region as a part of `nature` | one roof would bring Vulkan and the servers of a map; six names to find; JTS and 8000 lines for who wants hills and grass |
| two grounds in a region, `nature` between villages | a rim around each of hundreds of villages, where heights, fields and each road have to meet; a `Land` goes over all its roads for each question |
| the ground of `nature` everywhere | kerbs are 12 cm with an upright side; a window has a texel of 0.25 m only near the eye |
| cells that grow with the region | a street is as wide on an island: near the eye 500 m is right, and far from it no cell is |
| the land around as a thing apart; heights as an argument beside a cell | a second set of squares with a seam between; a layer that is handed the heights of the whole holds them all |
| a whole cell as a plain `Model`, in one call; a type of point for the frame of a house | the rest wants streets or houses, not both alike; each user would have to turn it back |
| a builder with calls `street(…)`, `house(…)`; tags as the common tongue | lists of values can be filtered and tested; who has a survey would write `building:levels` to be understood |
| `region` with `osm`; `region` with `scenery` | who invents a place takes no reader of maps, no servers, no licence of data; a server, a test, a tool for roofs takes no Vulkan |
| `scenery` with `nature` | an island of hills and grass needs neither JTS nor facades |
| cells of another side than 500 m near the eye | one side serves the data, the cache and the layers; squares wider than that are 1, 2, 4 … 32 km |
