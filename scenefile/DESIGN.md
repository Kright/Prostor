# prostor-scenefile: how it is made

What an editor does with it: `docs/editor.md`, 3 and 4. How it stands in a scene: `engine/DESIGN.md`, 6.

## Classes
| | |
|---|---|
| `Layout` | the value: a sky and two sorted trees, of models and of things |
| `LayoutLine` | what is a line of the file: it keeps the text it was read from, and writes itself when it is asked for the first time |
| `LayoutThing` with its `LayoutShape`, `LayoutModel`, `LayoutSky`, `LayoutMaterial`, `LayoutLamp` | the lines and what is in them; each refuses what cannot be |
| `JsonText` | JSON of somebody else, checked and kept as it is |
| `LayoutReader`, `LayoutException` | the file line by line; the refusal |
| `LayoutJson`, `ThingLine`, `LayoutRounding`, `LayoutChecks` | the form of a line; that of a thing, where the name of a field tells the shape; numbers of a hand that puts; what is refused by all |
| `EditHistory` | undo |
| `CollectedLayout` of `CollectedFile`, `CollectedWays`, `MadeFiles` | a scene with all its files and how it is copied; where each file goes; what a run has made, to be taken away again |

## Why so
- **The text belongs to the line.** A thing read from a file holds its letters, a changed one is another object without them: so an untouched line cannot change, whatever becomes of the form of writing.
- **Numbers are rounded by `moved` and never by writing**, and a number that changes by less than the rounding stays: a drag along x leaves a yaw of 1.5708, and a z of 2.000000001 typed by hand. To put a thing where it is gives the same object.
  Half a turn is always 3.14159 and never −3.14159; what looks straight up has a yaw and no bank.
- **The size of a shape is in the line of its thing**, for in a scene in the rough each wall is as long as its place asks. Rejected: a line `model` for each, by which 60 boxes are 120 lines and a copy is stretched together with the first;
  a model that is a box, which was the first way: two ways to write one wall, and only one of them can be stretched by a side in the editor (it went, and the lamps that such a model could have with it);
  three scales of any thing, for `Placement` has one throughout the engine, and a stretched car is never wanted; `"shape":"box","size":[…]`, two fields that say what one does. What many share is found by the value (`engine/DESIGN.md`, 6).
- **A lamp by itself is a field of the thing and the same value as in `lamps` of a model**, so one codec, one reader and one panel serve both. Rejected: a line `"lamp":"name"` of its own kind: place, turn, group and all that an editor does with things would be there twice; a model without a mesh
  for each lamp, two lines for one. A `scale` is refused, for it would say nothing. `kelvin` and `color` together are refused: neither would win by itself. Angles go from the axis, as in glTF and in `Beam.cone`; Blender tells the whole cone, and so does the panel of the editor.
- **The version stayed 1 with shapes and with lamps**, and when `box` of a model went: no line of before means another thing, an older program refuses the new field and asks for a newer one, and that `box` is refused with the line to write instead.
- **Written without exponents and needless zeros**: `0.00001`, `40`. Both are read.
- **A double name within a line is refused as well**, a field, or two materials of one name: JSON lets the last one win in silence.
- **A thing whose model has no line is refused by the reader**, not left to the scene: it comes of a merge, where the right answer is known to a person alone.
- **Not UTF-8 is refused**: a save would put other letters in the place of those.
- Git merges by neighbours, so two changes in lines side by side are a conflict. Rejected: an empty line after each thing: it helps where both change, not where both add, and doubles the lines.
- **Collected, the tree stays as it was**, and only what lay outside is given a place: a scene that is in order comes out the same, and once more collected it does not change. *Rejected*: a folder a model, by which textures that two of them share are twice there;
  all files in one folder with new names, for then the URIs within a `.gltf` would have to be written anew.
- **What a model needs is asked by a function**, `filesOf`: the module stays without glTF, and another format is another function.
- **Copied aside and then moved**: a disk that is full in the midst leaves the older copy there whole. It needs the room for both while it goes on. Moves that fail half-way, a folder nobody may write into, leave files that were gone over as the new ones.
- **Rejected**: a tree of the whole text by a parser of JSON, for it loses spaces and `1.50`; a list of lines with an index, for each step of undo would copy all of its references, and a sorted tree shares them.
- `readFromStringReentrant` for JSON within JSON: jsoniter keeps one reader a thread, and a read inside of a read spoils it.

## Measured
`LayoutBenchmark` of `engine`, 100 000 things of 20 models, 8.2 MB, 2026-12-24, RTX 4080, the processor busy with others, three runs; ms (it has shapes in the lines today, not measured):

| | the first time | warm |
|---|---|---|
| read | 440 to 620 | 200 to 260 |
| write, all of it | 23 to 35 | 18 to 24 |
| `moved` | 0.4 | 0.002 |
| memory of the value | 0.36 KB a thing | |

How long it takes to show: `engine/DESIGN.md`, 10.
