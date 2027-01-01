# city

**Any place of the Earth as a city to fly over**, from OpenStreetMap: houses with their roofs, streets, water, trees, cars, trains, boats and people, and fields to the horizon.

![New Belgrade from above, blocks along wide streets, two rivers behind](../../docs/pictures/city-above.jpg)
*Belgrade, `at=belgrade`. Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright); heights: [Terrain Tiles](https://github.com/tilezen/joerd/blob/master/docs/attribution.md) by Mapzen on AWS, of SRTM, 3DEP, EU-DEM and other sources.*

```
sbt city/run                                    # Prague; hands off, and it flies round by itself. Tab is the menu, F1 the keys
sbt "city/run at=rothenburg hour=17.5"          # manhattan, dubrovnik, venice, rio too, and suburb: Hampstead in London
sbt "city/run at=48.8583,2.2945 size=3000"      # latitude, longitude; metres along a side
sbt "city/run at=belgrade"                      # a whole city, and moscow: 233 and 82 MB are loaded once
sbt "city/run at=32.2,34.5,34.7,35.75"          # a whole island, Cyprus: 38 MB are loaded once
sbt "city/run view=above --headless 6 --png target/city.png"      # without a window
```

- **`at`** is a name, `latitude,longitude`, a link of openstreetmap.org, a box `west,south,east,north` in degrees, or a file with a map ([`prostor-osm`](../../osm/README.md)). In the menu it is typed or pasted, up to 300 km along a side, and the city that is shown stays until the new one is there, or for good if that one cannot be shown.
- **The first time a place is fetched** from a public server, some 10 to 40 s for 2 km, then it lies in `~/.cache/prostor/osm` and opens without a net, and so does any other place that is within what was fetched. It stays as it was that day until the word `refresh` fetches it anew. For more than 25 km² the program finds a ready extract of that city or region by itself, says how many MB it has, loads it once and keeps it beside.
- **While a city is being made** one flies already: haze hides the land until all of it is there to the horizon, coarse at first, which takes seconds for a town and for an island; a line at the bottom tells what comes and how much of it is there.
- **`hour=8.6`** is that of the sun over the place, 12 is noon. `day=172` is of the year, `clouds=0.12` to 1.
- **`view=`** is one of above, far, roofs, street, river, tour, or `view=-40,120,1.7>30,80,1.7`: metres to the east, to the south and over the ground, of the eye and of what it looks at (in quotes, for `>`).
- Other words: `window=2560x1440`, `menu` to have it open, `count` for a table of what the map has and no picture. What is wrong is told in words; without a net at once, with the places that are on the disk.
- **The picture shows "© OpenStreetMap contributors"**: the data are under the ODbL, leave it there. The heights have a line of their own in the menu.

## Keys
| | |
|---|---|
| left button | drags the ground |
| right button | turns the view round what is in its middle |
| wheel | to what is under the mouse, and away |
| W A S D, Q E, Shift | flies, the faster the higher; down and up; four times as fast |
| G | down to the pavement or path nearest to what the view looks at, on foot, along it; again up. Houses, trunks and water stop you |
| Tab, F1 | the menu, the keys |
| gamepad | the sticks fly and turn, the triggers go down and up, RB is Shift, Y is G, Start the menu |

After 45 s without a hand on it the camera flies round the place by itself.

## To copy from it
The program is a camera, a menu, a flight by itself and the choice of a place; all that is drawn is [`prostor-scenery`](../../scenery/README.md), where one reads of other layers, other looks and what it costs.
**To begin with something smaller**: `sbt "fly 50.0865,14.4114"`, a real place in one file, `sbt "looks prague heights"`, `sbt "turbines rothenburg"` ([`examples/README.md`](../README.md)).

| | |
|---|---|
| `City`, `CityOptions`, `CityCount` | the command line, and the table of what a map has |
| `CityProgram` | the loop: one place after another, opened beside it; what goes wrong is told and the flight goes on |
| `ShownCity` | a `Scenery` with its camera |
| `CityCamera`, `CityEye`, `CityGlide`, `PavementFinder` | over a map that has heights, by mouse, keys and gamepad; on foot |
| `CityTour`, `CityViews` | the flight by itself, and places to look from that any town has |
| `CityMenu` | places, hours, clouds, quality |

How it is made: `DESIGN.md`.

- **A machine at work makes long frames**: the loop then waits for a core or for the driver of the card. The first ten seconds have some of 0.1 to 0.2 s.
- **On a card that is a part of the processor** most views of Prague keep 60 frames a second, not the one of the whole city. The menu gives back the quality and the shadows that it begins without.
- Cheaper: a smaller `size`, the switches of the menu for mirrors and for traffic, the quality there.
