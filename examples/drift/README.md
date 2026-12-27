# drift

A square to slide on and a street round a block, `Town`: it leaves the square ahead of the start, turns to the right three times and comes back from the right, 450 m. `SlidingCar` is all of the physics: two axles whose tyres
hold only so much, and three balls of the body that an `Obstacle`, a house, a tree or the foot of a lantern, pushes out; the speed into it is lost. The road, the pavements and the lawns are of one height, for the car knows no kerb.
The lanterns come by `tools/models Lantern`; without them magenta boxes stand there, and a line says so. How to drive: `examples/README.md`.
A frame at 21.6 h, 1280×720, takes an RTX 4080 1.15 ms on the square and 1.26 ms in the street, medians.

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

In code: `Roadster` moves the nodes, `RoadsterLamps` lights the lamps, `BodyLean` is how it leans, `DoorMirror` turns the left mirror by the arrows.
