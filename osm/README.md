# prostor-osm

A real place as a region of `prostor-region`: it fetches a map of OpenStreetMap and heights of the ground, keeps them on the disk, understands the tags, and guesses what the map does not tell. What a cell holds, and what can be made of it, is in `region/README.md`.
How it is made: `DESIGN.md`, for who changes this module. **Experimental**: its calls may still change.

```scala
val place = Place.read("50.0865,14.4114", size = 2000)                      // or a link, a box, a file, a name
val region = OsmRegion.open(place, cache, told = println(_))                // seconds to minutes the first time, then half a second
val cell = region.cell(RegionCell.at(GroundPoint(0, 0)))                    // on any thread
for (house <- cell.buildings) build(house.shape, from = cell.heights.land(house.foot.x, house.foot.z) + house.minHeight, walls = house.eaves - house.minHeight)
```

## A place
```scala signatures
Place.read(text, size = 2000, told = _ => ()): Place      // what is wrong in it is an OsmException in words
Place.suggest(text, most = 6): ArraySeq[String]           // what `read` knows and begins so, for a list under a field
Cities.named(text): ArraySeq[City]                        // all of that name, the largest first: where each lies, its country, how many live there
Place(name, middle, halfX, halfZ, file = null)            // up to 300 km wide
OsmRegion.open(place, cache, told = _ => ()): OsmRegion
OsmRegion.refresh(place, cache, told = _ => ()): OsmRegion // the same with the map as it is today
region.day: LocalDate | Null                              // of that map
region.frame: GeoFrame                                    // degrees to metres of the region and back
```
- **`text`** is a name of `Places` (`prague`, `rothenburg`, `manhattan`, `suburb`, `dubrovnik`, `venice`, `rio`, and two whole cities, `belgrade` and `moscow`); a city of the world; `50.0865,14.4114`; a link of openstreetmap.org with `#map=15/50.0865/14.4114`, a marker or a `bbox` in it; a box `west,south,east,north` in degrees; or a file `.osm`, `.json`, with `.gz` too, or `.osm.pbf`. `size` is for those that tell a middle alone.
- **7000 larger towns are known by name, without a net**: `Place.read("Köln")`, `"koln"`, `"Cologne"` or `"Кёльн"`, in a dozen languages, without regard to capitals and accents. Of several of one name it is the largest, and `told` says how to write the others: `"London, Canada"`; a country, its code or a region goes behind the comma, `"Springfield, Illinois"`. For a misspelt name the exception proposes near ones.
  **The middle is a point of the town and not always its heart**: mostly within 1 km, but 3 km in Rio, 5 km in Jeddah and 9 km in Mumbai. For a certain square take a link or coordinates, or a larger `size`.
  A disputed place is written with its region, `"Sevastopol, Crimea"`, and found by the country of either side. The first call takes some 0.3 s, for the list is read; `Cities.all` on another thread does it before.
- **0, 0 is the middle of the place**, in one plane for all of it: `GeoFrame`.
- **A cell is a pure function of what lies on the disk**: ask for as many as you have cores, each call reads and lays out anew, 2 ms as a mean of a whole city, up to 100 ms where it is dense. Sixteen threads read Moscow, 4700 cells, in 1.4 s, one in 11 s; more than sixteen gain nothing. Beyond the place it is empty.
- **A large place** takes time by its size only when it is opened first: an island in 220 × 130 km 40 s, out of an extract that is there, with a heap of 4 GB. Later it opens in 0.1 s, and what is held does not grow with it: cells, heights and bridges are read when somebody asks. Leave out cells that are `isOpenSea`, two thirds of an island, and ask `region.groundMap`, here out of a file, and `region.heights.coarser(step)` for what lies far away. On the disk it takes 6 kB a cell of land, two thirds of it heights.

## Where the map comes from
- **First from the disk**, whatever place it was fetched for: an extract that has all of the new place, or answers of Overpass that have it together. No server is asked then, and no net is needed.
- **Nothing is fetched twice by itself, however old it is.** `region.day` and a line of `told` say of what day the map is. `OsmRegion.refresh` fetches a place anew and throws the old away when the new is there; heights stay. Close the place first where it is open.
- **Up to 25 km²** from a server of Overpass, in seconds, by whole squares of a grid of 0.01° by 0.005°: one question for 4 km, four for 5 km. A place moved by 100 m, or a larger one, asks only for the squares that are not there yet.
- **More** from a ready extract, `.osm.pbf`: the smallest city of [BBBike](https://download.bbbike.org/osm/) or region of [Geofabrik](https://download.geofabrik.de/) that holds all of the place, or a larger one that is loaded already; two regions where a border goes through its land. One whose border reaches the place over the sea alone is left out, by the heights, and `told` names it. `told` says the size before and the share as it goes. After a break, or a minute without a byte, it goes on from there by itself, and so does the next start.
- **Without a net** `OsmRegion.open` says so at once, in an `OsmException` that names the `Places` that the disk has. Servers that are busy are asked once more after a minute.
- **A file of yours**: `Place.read("belgrade").copy(file = path)`, and nothing is loaded.
- **Then it is cut into cells, once**: a city of 1200 km² in 7 s out of its own extract, 14 to 20 s out of one of 850 MB, on 16 threads, a minute on one. A heap of 1.5 GB is enough for it, 3 GB is quicker. On the disk it takes 0.1 MB a km² of a city.
- **Extracts stay in the cache**, `cache/extracts`: 20 to 300 MB for a city, up to 1 GB for a region, some GB for a whole country. The folder may be deleted at any time: cities that are cut need it no more, but new places near by are then asked of servers again.

## What the map tells, and what it does not
- **`OsmId.of(id)`** of anything in a cell is `way/123`, by which openstreetmap.org shows it, and its `tags` are all that the map tells, for a program.
- **What the map does not tell is guessed**, always alike: a height by the levels, else by houses near it that are like it in kind and size, else by the kind. Such a guess is off by a storey or so in an old town and by more among towers; a width by the lanes, else by the class. Look into `tags` for what is known.
- **A roof that is not told** is as those that are told in the cell, where they are more than eight, else by the custom of the land where the cell lies, `RoofCustom.at(place)`, which knows the usual storeys too: gabled tiles in the middle of Europe, low ones by the Mediterranean, terraces from Morocco to India, felt on the rows of San Francisco. It knows a house alone, houses in rows and blocks of flats.
- **A house with `building:part`** comes as its parts with one `whole`. Pavements and crossings that the map has as lines of their own are streets of the kinds `Sidewalk` and `Crossing`; the paint of a crossing is by `crossing:markings`.
- **Heights of the ground** are of radar and lasers, a point every 30 m, smooth over as much. The map tells no heights of bridges: `OsmRegion.open` reckons them for the whole place.

## The land around
`region.overview` has 10 km on each side of the cells, joined and simplified, 5000 to 25 000 points in all; it ends where the cells begin, where a border may be 25 m off from that in the cell.
- **It comes with the region**: `OsmRegion.open` waits for it, for all that is seen from afar and kept is made with it. The first time an extract on the disk that has all of it is read, or the answer for a place near by, else Overpass has one more question, some seconds. If no server answers within a minute the place stands alone, `overview` is null, and the next opening asks again.
- **Houses** are counted by the map in squares 2 km apart and more, and even between them. `isBareTown` is true around New York, whose map has no area for its quarters.

## Manners
- **The picture shows `OsmRegion.attribution`, always**: the data are under the ODbL. Who gives the fetched map itself away with a game gives data under that licence, and not a picture alone. Heights ask for `attributionOfHeights`, on a page of the program or in its README.
- Nothing is asked of a server twice but by `refresh`: answers lie in `fetched` and `extracts` of the cache.
- **No data of OpenStreetMap goes into a repository**, not for a test either: draw a map by `MapSketch` of the test kit, or take one of `InventedTowns`.
