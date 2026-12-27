# examples

Programs to run, to read and to copy from, a folder each, not published: clone and run. They need JDK 25, sbt and a driver of Vulkan 1.3.

## To look at, in this order
| Folder | Command | What it is | What to learn from it |
|---|---|---|---|
| [`islands`](islands/README.md) | `sbt islands/run` | **what the engine can do, to be tried**: a flight over an archipelago while the sun sets. Tab opens a menu of sights and of what makes them, F1 the keys | a whole game: steps of physics, a camera, a menu, a sea, a ground, a forest, lamps |
| [`drift`](drift/README.md) | `sbt drift/run` | a roadster whose tyres smoke and leave black tracks, on a square to slide on, and a street with lanterns, houses and trees that goes round a block and comes back: ahead from the start. W spins its wheels, S brakes, A and D steer, the space bar locks the rear ones; the mouse and the wheel turn the camera round it, C goes over the views: behind, the seat, where the arrows turn the left mirror, aside. It is 21.6 by itself, just after sunset; words before the options: another hour, `13`, `23`, after it a cover of clouds, `13 0.8`, and `seat`, `aside`, `norays` for no ray tracing, `billows` for harder smoke | smoke that lamps shine through, tracks on the ground, street lamps, a car read from a file: its wheels, lamps, dials, mirrors; a camera that comes back; a car that houses and posts stop, without an engine of physics |
| [`editor`](editor/README.md) | `sbt "editor/run examples/yard/blockout.jsonl"` | looks at models and builds scenes that a game reads in one line; a program may open it with readers of its own formats | a larger program: panels, undo, files |

## To read
Each shows one thing and is there for its code; the picture is plain.

| Folder | Command | What it is | What to learn from it |
|---|---|---|---|
| `viewer` | `sbt "viewer/run model.glb 3"` | a model on one to three displays, with the camera of Blender: the middle button and the wheel, the numpad (5: no perspective), Home; `--laptop` for who has neither. The right button and the arrows turn the sun, a click names what is there; with `--remote` an agent may ask what is drawn and why, `remote/README.md` | loading, several displays, what is under the mouse |
| `yard` | `sbt yard/run` | a yard with lanterns, written by hand in [`yard/yard.jsonl`](yard/yard.jsonl): change a line and save while it runs, and only that thing changes; a mistake is printed with its line; a model that is exported again is read again. It wants `tools/models Lantern` and `tools/models island_tree_01` once. `sbt "yard/run examples/yard/blockout.jsonl"` is a street of shapes with the car of `drift`, any file with a thing `start` will do | a scene from a file |
| [`street`](street/README.md) | | no program: the houses, trees, lanterns and the evening sky of `drift`; who copies that takes this folder too | models made in code |
| `small` | below | programs of a file or two | one thing each |

| Of `small` | What it is |
|---|---|
| `sbt hello` | the program of the first page, 28 lines |
| `sbt "evening .tools/models/Lantern"` | the program of [`docs/guide.md`](../docs/guide.md): lanterns that light up as the sun goes down, a box that jumps by the space bar and goes by the arrows; after `tools/models Lantern` |
| `sbt handles` | three boxes that are moved, turned and scaled as in Blender, by the mouse at the handles or by G, R, S: `G X 2 Enter`; Ctrl goes by steps, Shift finely, Esc gives the place back. A click chooses, Shift and a click one more, `,` takes the axes of the box or of the world, Ctrl+Z takes a step back |
| `sbt gallery` | ten paintings of 2048×2048 and a way through them, made for seconds beside the loop with a panel that tells how far they are; N makes others while these are seen: `Hall`, `Gallery` |
| `sbt screens` | what a screen can show, and the charts to set it by: brightness, HDR, places of monitors; F11 goes over three of them |
| `sbt spheres` | a pass of one's own without a scene: `SpherePass` |
| `sbt spheresByHand` | the same frame without `ProstorApp`: to be copied and changed by who wants the loop and the order of passes for themselves |

## Good to know
- **To copy one**: its folder, and what the line `dependsOn` of its project in `build.sbt` names; `engine` there is `prostor-engine` for you.
- **Without a window**: with `--headless 120 --png target/drift.png` at the end the picture of its 120th frame is in the file; all but `spheresByHand`.
- F1 shows the times of a frame, F2 its graph, F12 saves a picture; in `islands` F1 is the list of keys and F3 the times; not in `hello`, `gallery` and `spheresByHand`.
- On a Steam Deck in its desktop mode: `DECK="ssh [options] user@host" tools/deck run drift me.kright.prostor.examples.drift.drift`.
- **A world that repeats** is in none of them: the street of `drift` is as long as it is. One is in `street/src/testkit`, `buildStreet` and `DrivenCar`, for `bench` and suites: the car goes back by a period, and nobody sees it.
- Models to look at, and the lanterns of the street, come by `tools/models` into `.tools/models`; with a word, `tools/models Lantern`, only those of that name.
