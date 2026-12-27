# editor

Shows how a model comes into the engine, and puts models into a scene that a game reads in one line. Its keys and its mouse are those of Blender, which it does not replace. A program to run,
and a call for one of yours, section 5. How it is made: `DESIGN.md`; its design: `docs/editor.md`.

```
sbt editor/run                                  # a new scene; the menu File opens any other
sbt "editor/run car.glb"                        # a model that is looked at
sbt "editor/run yard.jsonl --models props"      # a scene, a new one if there is no such file; what Shift+A offers is in the folder `props` and below it, else beside the scene
sbt "editor/run yard.jsonl --remote"            # with the door for an agent open from the start, section 4
sbt "editor/run yard.jsonl --laptop"            # no middle button, no numpad: Alt with the left button, and digits
```
**Begin with the menus along the top**: they have every command, with its key at the right. What is grey cannot be done now, and says why under the mouse. A first scene without a key:

1. **Add**, "box": it hangs under the mouse, a click puts it.
2. A click on a thing chooses it; its arrows move it, or **Object**, "Move": then the mouse moves it, a click keeps it, the right button gives it back. "Rotate" and "Scale" are the same.
3. **Sky**: drag the hour, the day, the latitude. A line there tells how high the sun is: far in the north a night of June is never dark.
4. **View**: "From" a side, "Viewport shading", the panels. The middle button of the mouse goes round, the wheel nearer; the axes at the top right do it too.
5. **File**, "Save", which asks a new scene for its name. **Edit**, "Undo" names what it takes back.

**F3** looks for a command by a part of its name; "All keys" in Help is the whole list, the mouse too. A key of Blender for what is not here, as Tab, does nothing and says where it is.

**Another file, by File or its keys**: New (Ctrl+N), Open (Ctrl+O), Open recent (Ctrl+Shift+O), Save as (Ctrl+Shift+S), Collect into a folder. In the window of files a double click or Enter opens; type a part of a name, or type or paste a whole path; a click on a
folder in the way at the top goes up; Esc goes back. Models are opened there as well as scenes, and a scene let go over the window is opened too. What is not saved is asked about first. The last twelve files are kept in
`~/.local/state/prostor/recent-scenes`, a path a line, or where `XDG_STATE_HOME` says. The list says `model` or `scene` of each, and either word typed there leaves those.

## 1. The camera and the picture
| | |
|---|---|
| middle button; with Shift; the wheel | round, aside, nearer |
| numpad 1, 3, 7; `.`; Home; 5 | from the front, the right, the top; to what is chosen; to all; without perspective, as a view along an axis is until it is turned, and with it again |
| the axes at the top right | a click on a ball looks from there, once more from the other side; a drag goes round. The lens and the hand under them, dragged: nearer, aside; the last button, clicked: perspective |
| Shift and the key left of 1 | flies by W A S D, E, Q; a click stays there, Esc goes back |
| Z | how it is drawn: lit, or numbers in place of light: triangles, versions, normals, overdraw, texels a metre |
| Shift+Alt+Z | what is drawn over the picture: the grid of the floor, lines at 1, 10 and 100 m, x red, z blue; in a scene the marks of places and lamps, boxes and cones of the chosen. No click takes what has only a mark while they are off |
| `[`, `]` | the sun an hour earlier, later. At night there are the stars of the real sky, but not without perspective: there the sky is one colour |
| N | the panel at the right |
| F1, F4, F11, F12 | the panels of the engine: times, memory, settings; the graph of the frame, which is F2 in other programs; full screen; a picture into the folder `pictures` |

## 2. A model
It stands on a grey slab under a clear sky. **Export it from Blender again, and it is read again**: the eye stays where it is. A file that is half-written or broken leaves the model as it was; the panel says why, and the
file is read again once it is written. A `.gltf` with its `.bin` and its images works as a `.glb` does. In a scene it is the same, for all things of the model.
- **Another file let go over the window** by the mouse of the desktop is looked at in place of this one.
- **Colours may be judged by the slab**: from 7 to 17 h it is as grey and as light, whatever the model. A game may show the same model darker, warmer, or with softer shadows.
- **What the loader has to say**: what of the file was left out or changed. Read it first when a model looks wrong.
- **Size**, and from which y to which it goes. Up is y, the front looks along +z: an export of glTF turns the axes of Blender by itself.
- **Versions**: the import makes coarser meshes for a distance. The triangles of each, and how far it is off the first. Z and "Versions" shows which is seen now.
- **Materials**: their numbers, and their maps with what each takes on the card.

## 3. A scene
| | |
|---|---|
| Shift+A | adds: a shape, a lamp, a model of the scene, a file, or a place without a model, a start or a trigger for the game. It goes with the mouse over ground, tables and roofs, its lowest point on them; a click puts it, with Ctrl on whole metres, where lines of the grid cross, a shape by its sides. A lamp hangs 3 m above, and lights what is there at once |
| files from the desktop, let go over the window | the same for each model: it stands where the mouse is, several side by side, chosen, one step of undo. Until they are read a magenta box stands there, and Esc gives them up |
| click; again; with Shift | chooses; takes what is behind; one more |
| a drag, or B; with Shift, Ctrl | by a rectangle all that touches it, behind others too; one more, less |
| G, R, S | moves, turns, scales all that is chosen by the mouse. Then X, Y, Z for an axis, **y is up**; digits for so much; a click or Enter keeps, Esc gives back |
| S X, S Shift+Y; the balls on the sides | stretches a shape along an axis, across it; pulls one side, with Ctrl to whole metres, and the opposite one stays |
| the ball on the edge of a lamp's cone | opens it, with Ctrl by 5° from edge to edge |
| Shift+D, Alt+D; X, Delete | a copy that is moved at once: it shares the model, with its materials and lamps, and has a place, a size of a shape and numbers of a lamp by itself for its own; away |
| Alt+G, Alt+R, Alt+S | to the middle of the world, unturned, size 1 |
| End | down to what is below its middle, or up out of it |
| F2; M; Shift+G | another name; into a group, a label for you and the game; chooses all of its group |
| H, Shift+H, Alt+H; / | hides, hides the others, shows all; the chosen alone, and with all again |
| L, Alt+L | locks: no click takes it; unlocks all |
| Shift+Space; `,` | which handles there are; whose axes they have |
| Ctrl+Z, Ctrl+Shift+Z; Ctrl+S; Ctrl+Q | back, again; saves; ends |

- **A scene in the rough, of shapes alone**: Shift+A, `cube`, Enter, a click with Ctrl, then S X 12 Enter, S Y 2.4 Enter: a wall. Shift+D copies it, and the copy is stretched for itself. A "plane" is a thin box, a ramp a road up or half a roof; all are of a metre at first. Their grid is lines a metre apart, from the lower edge up, so sizes are counted at a glance.
- **A lamp** is a disk in the colour of its light, as large from afar, with a dash to where it shines; behind a wall it is seen faintly and clicked too. Chosen it shows its cone, 3 m long: the edge, the ring where the light begins to fall, the axis as far as it reaches. A new one
  is seen at evening, `[` and `]`. **S** does nothing to one lamp, which has no size; several go apart. In the panel: strength in candela with the lux 3 m away; warmth in kelvin or a colour; the whole angle of the cone, from edge to edge as "Spot Size"
  of Blender, and the one within which the light is full: in the file, and for an agent, both are half of that, radians from the axis; the reach, a shorter one is cheaper where lamps are many. The lamps of a model are there too, once for all its things.
- **Hidden and locked are for who edits**: the file has nothing of either, a game shows all. Flat boxes of 20 m and more are ground, a lawn or a way, and locked at the start; the first view and Home are of what is
  not locked.
- **The panel**: the numbers of a thing, its group, and shut under them what there is to know of its model. The numbers are dragged, or typed after a double click; Tab goes to the next. Of several things they are those of the last one, and with "a number is for all" they are given to all, "mixed" where they are not the same. A shape has its width, height and depth there, colour, roughness, metal and its grid.
- **Nothing is lost without a question**: at the end with changes, and when a save would go over what another program has written. A file that is written by hand or by git while there are no changes is read by itself;
  Ctrl+Z has what was before.
- **A dropped file stays where it lies**, nothing is copied: the scene has the way to it from its own folder, `../../Downloads/car.glb`, and the line at the bottom says so. **Save as into another folder** is the same: the ways are written
  anew from there, and the models stay where they are. What lies on another drive of Windows is not taken, and a scene is not saved there.
- **To give a scene away, or put it into the repository of a game: File, "Collect into a folder…"**. It copies the scene as you see it, saved or not, and each file that its models need, with the `.bin` and images of a `.gltf`. Type the name of a new folder, or go into one and press Enter.
  What lay beside the scene has the same place there, all else is in `models`, by the name of its folder. The open scene stays open, its file is not written. You go on working; a small window has "Stop".
  A folder that is not empty is asked about, once your hand is free: a new one in it, or among what is there, with how many files would be written over. An error or a stop leaves nothing of it there.
- **A model that cannot be read** is told in the panel, magenta boxes stand for it, and its things may be moved, copied and saved.
- **The line of a model stays** when its last thing is deleted, for the next Shift+A. To be rid of it, delete the line in the file.
- What the file is and how a game reads it: `scenefile/README.md`. Materials of models are changed there by hand yet.

## 4. An agent beside you
**Edit, "Remote, a door for an agent"** opens it and shuts it; `--remote` opens it at the start. A window has the line for Claude Code, `claude mcp add …`, with a button that copies it: once, for the address never changes.
While the door is open `● remote` stands at the right end of the menus, and any program of this machine may come in; a click there shows the window again. Shut, as at every start, nothing listens.

Then to Claude Code: "Look at the scene that is open in the editor, and build a shed with a gable roof by the gate, 3 × 4 m."
It has the tools of `remote/README.md`, of which `picture` shows it your view or any other, and these for the scene that is open:

| Tool | |
|---|---|
| `layout` | the lines of the scene, all or by a part of a name, a group or around a point, there with where each reaches in the world; 200 things at most; the sizes of models, and the files it may put |
| `change` | puts lines, new or in place of those of the same name, and takes things away, all or nothing. How lines look it is told by the tool itself |
| `undo` | takes back the last step, or does it again |
| `select` | what you have chosen, for "make this one taller"; it chooses too, to show you what it means |
| `save` | as Ctrl+S; the name of a new scene is yours to give |
| `collect` | as "Collect into a folder…", into a new folder beside that of the scene; another place is yours to give |

- **Each change is one step**: the line at the bottom has its name, "agent: a shed by the gate", and Ctrl+Z takes it back.
- **Your hand comes first**: while you drag, type or have a menu open a change waits, and after 15 s it is given up and the agent is told so. What you have changed since it looked is not written over. Your steps are not undone unless it names them.
- It puts only models of the scene and of the folder of `--models`, and saves over nothing that another program has written.
- You may open another scene: the door stays open, the agent changes nothing there until it has looked.

## 5. With a format of your own
A program opens the editor with its readers in its own `main`, by `me.kright.prostor.editor.Editor` of `prostor-editor`. It is not at Maven Central: `sbt 'set ThisBuild / version := "0.1.0-mygame"' publishLocal` in a clone gives it.
In the `build.sbt` of the first page it replaces the engine, which it brings: `libraryDependencies += "me.kright" %% "prostor-editor" % "0.1.0-mygame"`.
```scala
@main def editBoxes(options: String*): Unit =
  Editor.run(options, readers = ArraySeq(boxes), types = ArraySeq(wetRoad))   // `boxes`: loading/README.md, "A format of your own"; `wetRoad`: scene/README.md, 3
```
```scala signatures
Editor.run(options, readers = ArraySeq.empty, types = ArraySeq.empty): Unit   // returns when it is closed
```
Then `sbt "runMain editBoxes yard.jsonl --models props"`; the options are those above. A `yard.boxes` is opened, added, dropped, told to an agent and collected as a `.glb` is.
- **`types`** are for materials that a reader makes with a `slot`: without its type one is drawn as the standard one, and the panel says so.
- **Without the reader** the same scene opens, with a magenta box for the model and a word in the panel, and is saved whole.
- **To collect a scene each such file is read whole**, for only its reader knows what lies beside it: seconds for gigabytes, beside your work.

## Without a window
`sbt "editor/run car.glb --headless 60 --png target/car.png"` leaves a picture of the 60th frame.
