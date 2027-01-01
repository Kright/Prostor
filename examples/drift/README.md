# drift

An old town to slide through, [`town`](../town/README.md): a square, a street ahead to a church, one back to a gate, lanes, and an avenue round it all, 1.2 km. `SlidingCar` is all of the physics: two axles whose tyres
hold only so much, and three balls of the body that an `Obstacle`, a house, a tree or the foot of a lantern, pushes out; the speed into it is lost. `WheelStand` lifts the car over kerbs, which do not slow it.

## How to drive
| Keys | A gamepad | |
|---|---|---|
| W, S | right trigger, left trigger | go; brake, and then back |
| A D | left stick | steer |
| space | A | lock the rear wheels |
| Shift | LB | the clutch: the engine turns alone |
| mouse, wheel | right stick | look round, nearer; it comes back by itself, 1 s after the stick, 3 s after the mouse |
| C | Y | another view: behind, the seat, aside |
| arrows | the cross | the left mirror, from the seat |
| Tab | Start | headphones or loudspeakers, volumes, the way out |
| F1 | Back | the list of keys, there at the start; it names the buttons if there is a gamepad |
| F2, F3 | | the graph of the frame; times, memory, settings |

- **Whoever was moved last drives**, `DriverHands`; while the menu is open a gamepad moves only that.
- **The clutch**: to rev the engine of a car that stands and hear nothing else. Pressed, it leaves the engine to the throttle and the wheels to the road; the brakes then hold and do not take the car back. Let go with the throttle down and high revolutions, it spins the wheels up faster than a usual start, and they smoke.
- **A stick asks for a part of what the tyres hold**, so at 25 m/s half of it is under a degree of the front wheels; its last fifth makes them slide, and all of it is the same as a key. A trigger is fine at its beginning.
- On a Steam Deck without Steam hold Options for half a second first; its triggers are then pressed or not, for GLFW does not see how far. In Steam they have all of their way.

| ms of an RTX 4080, 1920×1080, medians | 13 h | 23 h |
|---|---|---|
| the square, from behind | 1.38 | 1.75 |
| the street to the church, from the seat | 1.76 | 2.34 |

## What is heard
All of it is made by numbers, by 11 sources, for 3.4 % of a core of a desktop; a head and the walls of the town add 4 to 8, rays and all, and on a Steam Deck, where they are coarser, 6; no sound card is no error, and a run without a window has no sound. Tab, or Start of a gamepad, opens headphones or loudspeakers, walls or none and the volumes, kept in `~/.config/prostor/drift-sound.txt`.
**The first start has loudspeakers**: plain stereo in headphones is what everybody knows, while a measured head heard by loudspeakers is coloured and has no sides.

- **Its voices are of [`prostor-voices`](../../voices/README.md)**, `CarTuning` has their numbers and `CarSound` leads them: `EngineSound.four`, the intake at the bonnet, the exhaust at the pipe, brighter behind the car than ahead of it; the gears, which whine a little, and a low rumble of the floor, both for who sits in it; four tyres, each by the slip of its axle, by what it bears as the body leans, and by the ground under it (`TownGround.surface`);
  the wind at the head of who rides, as loud as in a real open car: at 50 km/h as the tyres, at 100 it is 85 dB(A) and drowns an engine that does not pull.
- **To tune it by ear**: Tab, "tune the car by ear". Four engines to choose from, and each number of engine, tyres, gears, wind and of the sides of the exhaust to be dragged while you drive, or with Shift held at any revolutions. "copy all numbers" gives them as text: put it into a file, and `sbt "drift/run tuning=car.txt"` begins with it. So do `six`, `eight`, `diesel` and single numbers, `engine.exhaust.silencer=1800`, one after another.
  **Too much wind?** Its volume is in the menu, beside those of the engine, the tyres and what the walls answer; `wind.levelDb`, 91.5, is among these numbers.
- **`Gearbox`** has revolutions and six gears for the ear and for the dial, without sound too; the car is driven without them, but for a clutch that is let go. With the clutch pressed the engine is at its limiter in 0.7 s, where the fuel is cut at once and let in again, nine times a second and 10 dB deep, falls to an idle in 1.5 s, and no gear is changed. The needle comes a tenth of a second after the engine, as one with a weight does.
  `GearWindow` shows the gear in the window of the rev counter, R on the way back and N when the car stands and nobody asks for the throttle, or the clutch is pressed.
- **Three views, three pictures of sound**, `CarSound`: in the seat, for the car is open, all is as bright as outside, only the tyres are 16 dB softer, for the sills are between, `sillsDb` of the tuning, and walls get them without that; the wind is at the ears; behind, the exhaust is nearest, the tyres are as loud as they are outside, from about 60 km/h on louder than the engine, and of the wind there is little, as in a microphone with a fur; who stands aside hears no wind, all of it late, and higher as it comes than as it goes. Each has its `fullScaleDb`, as an eye has its exposure. Where all is louder, in a tunnel and in the wind of a fast ride, a slow `Compressor` over all of it turns it down within a second: from about 100 km/h on the seat gets duller and no louder.
- **`TownWalls`**: the houses, the church and the gates as plain boxes, 2000 triangles. The streets answer the engine, and who stands aside hears the car dull until it comes out from behind them.
- `sbt "drift/run --wav drive.wav seat"`, `aside` or neither, `headphones` for them, `nowalls` for an open field: `ScriptedDrive`, three gears in the street of the gate, a long slide on the square, a stop. The words of a tuning go here too. With `rev`, 12 s of the engine alone on the square: taps, a slow rise, the limiter.

## The roadster

`roadster.glb` is a car of the author of the engine, Igor Slobodskov, under the MIT licence of the project. It is made by scripts of theirs in Blender 5.3, with no model or picture of others in it:
the shapes come at full detail, what nobody can see is left out, the rest is simplified with the normals of the fine surface kept, and written as 16-bit numbers. 2.4 MB, 104 thousand triangles.

Metres, y up, the front along +z, its left side at +x; zero is on the ground in the middle of the wheels. `sbt "viewer/run examples/drift/roadster.glb"` shows it, and any viewer of glTF.

| Nodes | What they are for |
|---|---|
| `sprung` | all but the wheels and their brakes is under it: it leans about its zero |
| `body` | what does not move in it |
| `wheel_fl`, `wheel_fr`, `wheel_rl`, `wheel_rr` | at the hubs: they roll about x, the front ones steer about y |
| `hub_fl`, `hub_fr` | the brakes of the front wheels: they steer and do not roll |
| `steering_wheel`, `needle_rpm`, `needle_speed` | they turn about their z; the dials go to 8000 turns in a minute, 0.03° for each, and to 240 km/h, 1.25° for each |
| `mirror_left`, `mirror_right`, `mirror_cabin` | glasses of mirrors, of the type `mirror` |
| `lamp_left`, `day_left`, `fog_left`, `tail_left`, `stop_left` and the same with `right`; `stop_middle`, `reverse`; `marker_fl`, `marker_fr`, `marker_rl`, `marker_rr` | lenses that glow; the light goes along their z |
| `beam_left`, `beam_right`, `plate_light` | places without a mesh, from where the road and the number plate are lit |

The paint is a smooth dielectric, not `KHR_materials_clearcoat`, which the engine does not read. It, the glass and the chrome name the type `ray` in `extras`: houses are seen in them by ray tracing. It is on where the card has it and is a discrete one; `sbt "drift/run norays"` is without.

In code: `Roadster` moves the nodes, `RoadsterLamps` lights the lamps, `BodyLean` is how it leans, `DoorMirror` turns the left mirror, `GearWindow` puts the figure of the gear, a mesh made by numbers, under `sprung`, `DriverControls` is what a driver asks for, by keys or by a gamepad, `DriveKeys` tells it to `KeyList` of `examples/sounds`.
