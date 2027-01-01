# examples

Programs to run, to read and to copy from, a folder each, not published: clone and run. They need JDK 25, sbt and a driver of Vulkan 1.3.

## To look at, in this order
| Folder | Command | What it is | What to learn from it |
|---|---|---|---|
| [`islands`](islands/README.md) | `sbt islands/run` | **what the engine can do, to be tried**: a flight over an archipelago while the sun sets. Tab opens a menu of sights and of what makes them, F1 the keys | a whole game: steps of physics, a camera, a menu, a sea, a ground, a forest, lamps, an engine and a propeller to be heard |
| [`drift`](drift/README.md) | `sbt drift/run` | a roadster whose tyres smoke and leave black tracks, in an old town: a square to slide on, a street ahead to a church, one back to a gate, lanes and an avenue round it. W spins its wheels, S brakes, A and D steer, the space bar locks the rear ones, Shift is the clutch, to rev the engine alone; the mouse and the wheel turn the camera round it, C goes over the views: behind, the seat, where the arrows turn the left mirror, aside. **Or by a gamepad**, whose buttons the list on the screen names; F1 hides it. It is 21.6 by itself, just after sunset, when windows light up; words before the options: another hour, `13`, `23`, after it a cover of clouds, `13 0.8`, and `seat`, `aside`, `norays` for no ray tracing, `billows` for harder smoke | smoke that lamps shine through, tracks on the ground, street lamps, a car read from a file: its wheels, lamps, dials, mirrors; a camera that comes back; a car that houses and posts stop, without an engine of physics; keys and a gamepad at one steering wheel; **a car that is heard**, engine, tyres and wind by numbers; Tab, or Start of a gamepad, is for headphones, volumes and the way out |
| [`editor`](editor/README.md) | `sbt "editor/run examples/yard/blockout.jsonl"` | looks at models and builds scenes that a game reads in one line; a program may open it with readers of its own formats | a larger program: panels, undo, files |

## To read
Each shows one thing and is there for its code; the picture is plain.

| Folder | Command | What it is | What to learn from it |
|---|---|---|---|
| `viewer` | `sbt "viewer/run model.glb 3"` | a model on one to three displays, with the camera of Blender: the middle button and the wheel, the numpad (5: no perspective), Home; `--laptop` for who has neither. The right button and the arrows turn the sun, a click names what is there; with `--remote` an agent may ask what is drawn and why, `remote/README.md` | loading, several displays, what is under the mouse |
| `landscape` | `sbt landscape/run` | an island of 5 km with mountains, woods and beaches, to fly over, and a road with leaning bends, a rail, lanterns that burn at night, and a bridge over an arm of the sea, before which it begins: W, A, S, D, the mouse, Shift is faster, or a gamepad: the left stick flies, the right one turns, the right trigger is faster. **B goes on to the next place to see the bridge from**, or the word `view=seat`, `end`, `below`, `bend`, `far`. Other words: `at=-300,900,60` for x, z and metres over the ground, `look=-90,-6`, `hour=18`, `go=100` flies by itself, `lamps`, `grass=cards` or `none`, `density=0.5` and `end=45` of it, `trees=none`, `water=none`, `mirror=0` for a sea of the sky alone, `plain` for a weak card. G changes the grass, L is for headlamps | a land by numbers, its ground, grass, woods, road and bridge, `prostor-nature`; who stands on a bridge and who under it, by `land.floor` and `land.push` |
| `city` | `sbt "city/run at=50.0865,14.4114 size=2000"` | any place of the Earth as a city to fly over and walk in, from OpenStreetMap: [`city/README.md`](city/README.md). `at` is also `prague`, `rothenburg`, `manhattan`, `suburb`, `dubrovnik`, `venice`, `rio`, the whole of `belgrade` or `moscow` (an extract of 233 or 82 MB is loaded once), a link of openstreetmap.org, a box or a file `.osm`. Maps © OpenStreetMap contributors, under the ODbL | cells in three forms that come and go, a world of 40 km, layers of one's own, an environment over another |
| `yard` | `sbt yard/run` | a yard with lanterns, written by hand in [`yard/yard.jsonl`](yard/yard.jsonl): change a line and save while it runs, and only that thing changes; a mistake is printed with its line; a model that is exported again is read again. It wants `tools/models Lantern` and `tools/models island_tree_01` once. `sbt "yard/run examples/yard/blockout.jsonl"` is a street of shapes with the car of `drift`, any file with a thing `start` will do | a scene from a file |
| [`town`](town/README.md) | | no program: the town of `drift`; who copies that takes this folder and `street` too | a town from a plan of a page, houses by numbers, windows with rooms behind them and light by the hour |
| [`street`](street/README.md) | | no program: plain houses, trees and lanterns along a street, which `bench` draws, and the sky of `drift` | models made in code |
| `sounds` | | no program: what `drift` and `islands` share, most of it their sound. Rows of a menu, headphones or loudspeakers, walls or none and the volumes, kept from run to run; the list of keys that F1 hides; numbers of a sound to be dragged by ear; `--wav` | who listens and how loud: `DemoSound`, `SoundRows`, `KeyList`, `TuningRows`; a program that is heard without a sound card: `WavRun` |
| `small` | below | programs of a file or two | one thing each |

| Of `small` | What it is |
|---|---|
| `sbt hello` | the program of the first page, 28 lines |
| `sbt "evening .tools/models/Lantern"` | the program of [`docs/guide.md`](../docs/guide.md): lanterns that light up as the sun goes down, a box that jumps by the space bar and goes by the arrows; after `tools/models Lantern` |
| `sbt handles` | three boxes that are moved, turned and scaled as in Blender, by the mouse at the handles or by G, R, S: `G X 2 Enter`; Ctrl goes by steps, Shift finely, Esc gives the place back. A click chooses, Shift and a click one more, `,` takes the axes of the box or of the world, Ctrl+Z takes a step back |
| `sbt gallery` | ten paintings of 2048×2048 and a way through them, made for seconds beside the loop with a panel that tells how far they are; N makes others while these are seen: `Hall`, `Gallery` |
| `sbt screens` | what a screen can show, and the charts to set it by: brightness, HDR, places of monitors; F11 goes over three of them |
| `sbt bell` | **to be heard**: a bell goes round you, nearer and farther; the arrows up and down are the volume, the space bar a pause. Its line says how loud it is at the ears, and why if you hear nothing: `Bell`, `MadeSounds` |
| `sbt siren` | to be heard: a siren drives by, higher as it comes and lower as it goes, with music that is decoded from a file, or `sbt "siren path/to/music.ogg"`; C sits down in the car, M is the music |
| `sbt headphones` | to be heard, **with headphones**: a small plane flies round you, over you and behind you, slowly, and a line tells where it is. H, or any button of a gamepad, takes the measured head away and gives it back. `sbt "headphones --wav round.wav"` writes a round into a file and opens nothing, `--speakers` beside it the same without the head: `Headphones`, `PlaneRound` |
| `sbt walls` | to be heard, by headphones best: a car drives by and somebody knocks, in a field, a street, a tunnel, before a house that the car goes behind, and one rides in it along a wall, posts and a gap. **P, or the first button of a gamepad, is the next place; W, or any other button, takes its walls away and gives them back.** L draws them as they are heard. `sbt "walls tunnel"` begins there, `sbt "walls --wav folder"` writes a file of each place, 9 s with walls and 9 without: `Walls`, `PlaceToHear`, `PlaceSounds` |
| `sbt "fly 50.0865,14.4114"` | any place of the Earth by its latitude and longitude, from OpenStreetMap, in 40 lines: `Fly`, upon [`prostor-scenery`](../scenery/README.md). W, A, S, D, Q, E and the right button fly |
| `sbt "looks prague heights"` | the same with houses that look as the program says, each coloured by its height; `"looks prague brick"`, all of brick and nobody on the streets: `Looks` |
| `sbt "turbines rothenburg"` | the same with a layer of one's own, a wind turbine in each large field: `WindTurbineLayer`, 70 lines |
| `sbt "drive prague"` | a car in the streets of a real town, that others brake for and go round, that houses and rails hold: `Drive`, what physics asks of a scenery. W, A, S, D or a gamepad; `sbt 'drive prague "Čechův most"'` begins at a street of that name |
| `sbt harbour` | a village by the sea that no map has, out of lists of streets, houses, water and fields, without a file or a server: `Harbour`. `sbt "harbour 22"` in the evening, `"harbour 12 street"` from the quay; `far`, `bridge`, `farm` |
| `sbt "quarter suburb"` | a place of the map in which the houses of a district are replaced by the program's own: `Quarter`; `"quarter suburb 22 street"` |
| `sbt spheres` | a pass of one's own without a scene: `SpherePass` |
| `sbt spheresByHand` | the same frame without `ProstorApp`: to be copied and changed by who wants the loop and the order of passes for themselves |

## Good to know
- **To copy one**: its folder, and what the line `dependsOn` of its project in `build.sbt` names; `engine` there is `prostor-engine` for you.
- **Without a window**: with `--headless 120 --png target/drift.png` at the end the picture of its 120th frame is in the file; all but `spheresByHand`.
- **What is heard, without a sound card**: `sbt "drift/run --wav drive.wav seat"` and `sbt "islands/run --wav flight.wav"` write a drive and some flights into a file, and a spectrogram beside it; `headphones` for those. Under `SDL_AUDIO_DRIVER=dummy` a program with a window is silent.
- F1 shows the times of a frame, F2 its graph, F12 saves a picture; in `islands` and `drift` F1 is the list of keys and F3 the times; not in `hello`, `gallery` and `spheresByHand`.
- On a Steam Deck in its desktop mode: `DECK="ssh [options] user@host" tools/deck run drift me.kright.prostor.examples.drift.drift`.
- **A world that repeats** is in none of them. One is in `street/src/testkit`, `buildStreet` and `DrivenCar`, for `bench` and suites: the car goes back by a period, and nobody sees it.
- Models to look at, and the lanterns of `yard`, come by `tools/models` into `.tools/models`; with a word, `tools/models Lantern`, only those of that name.
