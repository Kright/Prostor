# islands

**What the engine can do, to be tried**, 3400 lines: a plane that flies as an I-16 over an archipelago, takes off and lands, the sun that sets and villages that light their lamps, all made by numbers.

```
sbt islands/run                 # in a window; F1 has all keys
sbt "islands/run demo"          # it flies the race by itself
sbt "islands/run runway"        # on the strip, ready to take off
sbt "islands/run landing"       # in the air before it; with `demo` too, and it lands by itself
sbt "islands/run demo --headless 3600 --png target/islands --every 600"      # without a window: a minute of it in pictures
```

- **Tab opens a menu**: noon, long shadows, the sea, sunset, a flight above the clouds, a village at dusk, moonlight, stars and reflections. Each is told in plain words, and what makes it (shadows, clouds, bloom, eye adaptation, MSAA,
  render scale, ray tracing, the skin of the plane, HDR, haze) is switched there, with the ms of the frame before and after beside each other; the panels of the engine open from there too.
- `sbt "islands/run village"` begins over a village at night: the time stands, the camera is free, by the keys or by a gamepad, both sticks, L1 and R1 down and up, R2 faster (`CameraSticks`), Start for the menu. On a Steam Deck without Steam hold Options for half a second first.
- **The plane is heard**, all of it by numbers, and a run without a window is silent. The menu has two rows for it, reached by Start and the cross of a gamepad too: headphones or loudspeakers, the usual ones at the first start, and the volumes, kept in `~/.config/prostor/islands-sound.txt`.
  Its voices are those of [`prostor-voices`](../../voices/README.md) by the numbers in `PlaneSound`: nine cylinders, 4.5 firings in a turn, two blades, sharper the nearer their tips come to the speed of sound, three wheels and the wind; `Shaft` tells the turns by throttle and speed, for the ear alone. The wind grows with the airspeed, the wheels rumble on the strip and squeal at the touch, `Knocks` has a crash and a splash.
  In the free camera you stand still: the plane is late from afar, and lower once it has gone by. `PlaneSound` puts it together, 2 % of a core of a desktop; `sbt "islands/run --wav flight.wav"` writes a take-off, a flight past you, a landing and a crash, `ScriptedFlight`.
- **A race goes through ten rings**, in turn. The next one shines, and a number over it tells how far it is; the others are dim. When it is out of the picture, an arrow at
  the edge tells where to turn. A ring counts from either side, so who has missed it turns round; it is gone when it has counted, and one that is not the next is told so. R begins anew.
- **A strip of 850 m lies on the eastern island**, to be seen from the start of the race on the left. To take off: all of the throttle, Q and E to keep to the line, a look a little higher at 150 km/h; it lifts off after 7 s and 350 m.
  To land: come at 200 km/h with a quarter of the throttle, so high that of the four lamps on the left of the strip two are white and two are red; over its edge close the throttle, raise the nose slowly and let it sink, then B. A line on the screen tells it at its time.
  A touch under 2 m/s is good; up to 4 the legs bear it. The tip of a wing, the tail or the belly scrapes at less than 3 m/s and ends the flight at more, and so does water. Trees, houses and hangars are flown through.
- To copy: this folder is all of it, but for `examples/sounds`, `physics1d` and `pga3dphysics` of KrightGameTools, `prostor-engine`, `prostor-stars`, `prostor-sound`, `prostor-voices` and `prostor-acoustics`, as `build.sbt` has them for `islands`.

## Keys
| | |
|---|---|
| 1 | the plane flies to where the mouse has turned the camera, as at the start; a key held takes its own axis from the mouse; the right button held only looks around |
| 2 | the mouse turns the camera alone, the plane is flown by the keys |
| W S, A D, Q E | pitch, roll, yaw; Shift and Ctrl the throttle |
| B held | the brakes of the wheels |
| P, Pause or 0; − and = | pause; the world twice slower, twice faster |
| C | the camera free of the plane and back: W A S D, Q E and the mouse move it, Shift ten times faster, in a pause too |
| the wheel, Z | the camera from 7 to 100 m behind the plane, in the free one its speed; zoom |
| R | begin anew; the take-off or the landing, if the flight began with one, and the menu's "begin anew" gives the race |
| [ and ] held | an hour earlier, later in a second; the hour stays by hand until the menu gives the evening back |
| L | the lamps of the plane; they light by themselves in the dusk |
| F1 | the list of keys, there at the start |
| **M** | the screen: a window, full screen or three monitors, the field of view, their size, angles and frames, where your eyes are. It is the first line of the menu too |
| Tab, F2, F3 | the menu, in which the plane flies on by its last goal; the graph of the frame; the panels of the engine |
| F11, F12 | full screen, then three monitors where they stand in a row, then a window again; a picture into `pictures` |
| Esc, a click | the mouse let go, taken again; the menu, panels and another window let it go too, and only the first two give it back by themselves |

- **It does not wait for the display**, to show how many frames the card can draw, so a picture may be torn and the card is at full load: "vertical sync" among the settings, or `vsync = true` in the file of the next line.
- **What M is told is kept** in `~/.config/prostor/islands.txt`, `%APPDATA%\prostor` on Windows, for each desk, with how far the window goes over it; delete the file to begin anew. Other lines of settings may be written into it
  by hand, `samples = 2`. What the menu switches ends with the flight, and a run without a window neither reads nor writes it.
- **The physics and the pilot's law are those of Dragonfly**, a simulator by the author of this engine: `gitlab.com/Kright/Dragonfly`, MIT, © 2024 Igor Slobodskov.
  `FlightSuite` holds forces, moments, the law and half a minute of flight to numbers its code gave. One thing is another: there the moment that keeps the nose to the wind has the density of the air twice, `5 · density²`; here it is `6.1 · density`, the same by the sea and more higher up.
- In numbers: 113 m/s at the most, a climb of 21 m/s, 21 s for a full turn at 55 m/s, 19 s for a loop of 340 m. With the stick drawn and no engine it slows to 28 m/s and falls by the nose, 30 m/s down. The ten rings take 80 to 95 s.
- **A wheel is a ray and two springs** (`Wheel`): the ray goes down the leg and tells how far the ground is, by that the leg is pressed in and pushes; the tyre is bent along and aside by the way it went, holds the plane like a spring and slips over 0.7 of its load.
  So the plane stands still on a slope with its brakes on, for as long as one likes. The side forces of the two main wheels are held beside the centre of mass and not before it: a true plane with a tail wheel turns round as soon as its pilot sleeps.
  `RunwaySuite` lets a pilot of numbers, one of keys and one who only looks land.
- The times in the menu are the card's for whole frames, a mean of a second: of the same picture in a pause. A card with little to do lowers its clock, and other programs on it count too, so compare a difference and not a time.
- **Reflections by rays** are on at the start, on a card that has ray tracing and is a discrete one; the menu switches them, and its look "reflections" stands where they are seen: beside and below the plane. The lacquer mirrors 4 % of the light and more aslant, the other skin of the menu, polished aluminium, 91 %: the shore, the hills and their shadows are plain in it, and without rays its underside mirrors a sky that is not there.
  RTX 4080, 7680×1440, the plane 12 m away: 0.3 to 0.35 ms, 18 MB; off they cost nothing. The world is there as soon as without them; the very first time the plane comes 2 to 6 s later on a busy processor, for the driver compiles its paint twice, and later no more. Trees are left out: with them it was 68 000 things in place of 1650, 0.45 to 0.55 ms and 95 MB.
  A ray does not run the shader of the ground, it meets `LandPicture`, 1024² of its colours from above, made of the same constants.

- **Its parts move**: the propeller, the ailerons, the elevators and the rudder turn about hinge lines of their own on the bones of one model, 0.07 s behind the stick, and the wings rise by their load, 1.5 cm at the tip for each weight of the plane.
  In each frame this costs 0.003 ms of the GPU and 2 µs of the loop (RTX 4080), and 0.03 ms more where rays are on, for the structures of the wings are refitted; the propeller alone, turned as a node, cost 0.3 µs.
  All but the wings, which bend, could be nodes for less.

## Where to copy from
| | |
|---|---|
| a ground of grass, rock and sand; its picture for rays, or a map | `GroundMaterial`, `LandPicture` |
| the sea of `prostor-nature` at a ground of meshes of one's own | `IslandsWorld.sea` |
| hills by numbers, a forest and villages on them | `Archipelago`, `Props`, `Noise` of `prostor-nature` |
| a race: steps of physics apart from the picture, a pause, what is on the screen | `Race`, `WorldTime`, `IslandsGame` |
| a thing repainted while it stands in the scene | `PlaneSkin`, `IslandsWorld.paintPlane` |
| a menu, a list of keys on the screen, places and hours to jump to | `DemoMenu`, `KeyList` of `examples/sounds` with `FlightKeys`, `Sight` |
| the numbers of a player's desk, kept from run to run | `KeptDesk` |
| things of the picture switched by hand, with what the frame takes in each way | `Comparison`, `Comparisons` |
| lamps seen from one side alone, a lens that glows apart from its beam | `PlaneLamps` |
| an engine and a propeller, wheels on a strip, a crash, to be heard | `PlaneSound`, `Shaft`, `Knocks` |
| a trail of smoke behind a plane, smoke that goes with the time of the world and is given up at a jump | `PlaneTrail` |
| a body of `pga3dphysics` in flight: its forces, its engine, the air | `Flight`, `Airframe`, `Engine`, `Atmosphere` |
| wheels with springs, brakes and tyres that slip; what else of a body meets the ground | `Wheel`, `Undercarriage` |
| level ground in hills by numbers, with a strip, its paint and its numbers; hangars, a windsock | `Runway`, `FieldProps` |
| lamps that have another colour from another side: a slope to land by, a threshold | `Airfield` |
| a pilot of numbers that takes off and lands, words that help a player do it | `FieldPilot`, `FieldWords` |
| a plane that flies after the mouse or by keys, a camera behind it that can go free | `Pilot`, `Hands`, `PlaneCamera` |
| a machine of one model whose parts turn about hinges and whose wings bend, by bones | `PlaneBones`, `PlaneModel`, `PlaneShape`, `Hinge` |
| asphalt, a pavement, plaster and bark, dry and rough: brighter by one's own lamps; a soil that is so only where it is not wet | `StreetModels` of `examples/street`; `GroundMaterial` |
| a picture before the world is there: work beside the loop, a panel of loading | `islands`, the `main` |
