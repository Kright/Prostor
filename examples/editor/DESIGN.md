# editor: how it is made

An example of a larger program on `prostor-engine`: classes with one role each, all of a frame in `Editor.turn`. The design of the whole, and why: `docs/editor.md`. What a program of somebody else calls is `Editor.run` alone; all else is for the package itself.

| | |
|---|---|
| `Editor`, `OpenedDesk` | the order of a frame, which file is open, the question before it is left; the desk with its table of keys, bar and help, all anew for another file |
| `EditorDesk`: `ModelDesk`, `SceneDesk` | what it is open on, with keys of its own; closed, it leaves nothing in the app |
| `FileWindow` of `FolderEntry`, `RecentFiles` | where a file is chosen; the list of the last ones |
| `SceneCollector` of `CollectStep`, `CollectWindow` | a scene with its files on the way into a folder: where, what is asked; the finding of the files and the copying, beside the loop; how far it is, with "Stop" |
| `KeyTable` of `MenuPart` of `KeyRow`, `KeyChord` | each command once: `EditorCommand` is run by the editor, `EngineKeys` is what a brick of the engine reads by itself. The bar, F3 and `KeyHelp` are made of the same rows; `AbsentKeys` are those of Blender for what is not here |
| `EditorBar` of `EditorMenu` | the menus along the top |
| `AgentDoor`, `DoorWindow` | a `RemoteServer` that is opened and closed; its line, to be copied |
| `ChoiceMenu` of `MenuChoice` | one menu for all lists to choose from, all questions and all names that are typed |
| `EditorCamera`, `EditorViews`, `StatusLine`, `SidePanel` | an `OrbitCamera` that shows a box whole; the views of Z; the line at the bottom; the window of N |
| `LookedModel`, `ModelLight`, `ModelPanel` | the file on its slab, a `Layout` that is never saved; the hour, and the exposure and the white of a grey card; the panel |
| `ModelFacts`, `ModelSheet` | what there is to know of a model, counted once; its text, for both desks |
| `EditedScene` | the file, the steps of undo, what stands: `put` is a step, `preview` is none |
| `SkyFields`, `SceneEye` | the hour, the day and the latitude in a menu; the `AppEye`, used at once to another hour |
| `ChosenThings`, `ThingStates`, `ThingSight` | names of what is chosen; what is hidden, locked, or aside while a few are alone; where things are in the world and in the picture |
| `ModelKinds`, `FileNames` | which files are models, and what each is made of, by the `ModelReaders` of the app: nothing else here knows a format; files by their names, and one as a model of a layout |
| `DroppedFiles`, `DroppedModels` | files from the desktop: which are taken, and why not; their things in a scene |
| `SceneTools`, `SceneLines`, `ToldLines` | the tools of an agent; the scene as it is told; which lines it knows |
| `AfterOwner`, `ShownAnswer`, `CollectedAnswer` | answers that wait: for the hand of the owner; for the picture; for the copying |
| `ChoosingMouse`, `ThingHands`, `HangingThing` | whose the mouse is: a click or a rectangle, `PlaceHandles` for several things, a new thing |
| `ThingEdits`, `ThingDrop`, `ShapeShelf`, `LampShelf`, `PropShelf`, `ScenePanel`, `ThingNumbers`, `LampNumbers`, `ChosenBoxes`, `LampMarks` | what keys do to all that is chosen; End, by `Scene.pick` for an eye that looks down; what Shift+A offers; the panel, its numbers of a thing and of a lamp; boxes and marks |
| `PanelNumbers` | a field of the panel or of the menu Sky that is under way is a preview, and at its end one step |

- **A frame**: the files are looked at, then a menu that is open has all keys; else the camera, the table, and the desk with the mouse; then lines and panels, then `draw`. While something `isBusy` the table is not asked:
  the X of G X does not delete.
- **A line of the bar is run a frame later, in the place of its key**, so it has nothing of its own to go wrong: the button is up by then, and no click ends the motion it begins. *Rejected*: at once, within the panels: the picture that "Save a picture" writes had the menu in it.
- **A motion from the bar begins with the mouse beside the thing**, `mouseAt` of `PlaceHandles`: turn and scale go by the way from the middle to the mouse, and from the bar a pixel would be next to nothing. The pointer is
  held until the end, for the bar lies at the edge of the window. What is added needs none of it: it goes to where the mouse comes.
- **What cannot be done says why in the row**, `unless`: the bar shows it grey, a key and F3 tell it at the bottom. So the things that do it need not ask.
- **A drag of the hour is seen in the light of its hour**: an eye gets used to a night after noon in 5 s, black until then, so `SceneEye` jumps, at most each 0.15 s, for a jump holds the picture up.
- **The stars are read beside the frames**, 50 ms, and come into the sky when they are there.
- **Names and not nodes** are kept of what is chosen, hidden and locked: undo makes other nodes, the names stay.
- **Under way is no step**: nodes are moved by `Scene.move`, which a layout leaves alone until its line has another place, and the end of it is one `put`. So Esc has nothing to undo, and undone to the start the file is the
  first one to the letter. With a shape among them all go by `preview`, for its size is in its line and its mesh is made by that.
- **A lamp's cone is opened by `preview`, and moved by `Scene.move`** as all else: its angle is in its line. `LampNumbers` knows no thing, only a lamp and how a change of it goes into the scene, so it serves the lamps of a model too.
- **The mark of a lamp is three dots of `Lines`**, whose lines without a length are round: no image, no pass. `lines.hidden` is 0.3, so marks and cones are seen through walls. The cone ends 3 m along its edge and not at the reach: 28 m of it for the first lamp would hold nothing but itself; the axis goes there. Marks of 1000 lamps cost under 0.5 ms of the CPU, the cones of 1000 chosen ones 12.
- **S on one lamp is refused with a word**, not made its strength: candela are typed or dragged in the panel, and a scale of 2 that is twice the light is no size.
- **A new shape is of 1 m each way**, so what is typed after S X is its metres. Its sides come to whole metres and not its middle, `HangingThing.onMetres`: a box of 1 m and one of 2 m would leave half a metre between them.
- **Dropped models are a preview until all are read**, for a row goes by their boxes: the desk is busy, a placeholder stands at the place, and the one `put` has only what was read. A file from Shift+A that is broken is
  kept, in magenta; one that is thrown in is not, for nobody has put it anywhere yet. The first stands as by Shift+A, each other one goes down as by End.
- **Another file is another desk**, made at the beginning of the next frame: who asked for it, a menu or the old desk itself, is done by then. A file that cannot be read never closes what is open: it is read before the question, and once more after it, for the
  answer may be to save into this very file. The `AppEye` is one for all desks, its images are freed with the app alone. Measured by opening three scenes and a model in turn: nodes, lamps and bytes of the scene come back to the number.
- **After the owner has opened another scene an agent changes nothing until it has looked**: "take away the box" was said of the one before. `SceneTools` is one for all desks, so a client that asked for the list of tools keeps it.
- **The panel N is given its width in each frame**, a half of a narrow window at most, and what ImGui makes of it by a drag of the edge is kept. *Rejected*: to give it once, `FirstUseEver`: a window that was 96 px wide at its first frame had a panel of 200 px for good.
- **The window of files has the keys by ImGui**, for its field is one of ImGui, with a clipboard. What ImGui takes the input of the app has not, and a key that closes the field would go down there a frame later: Enter would answer the next question.
  So `holdsKey`: no menu and no command until it is up. *Rejected*: a dialog of the system, a dependency that the Steam Deck in full screen and hidden tests cannot show.
- **The list of recent files is state and no cache**, by the XDG rules: nothing can make it again. One list for scenes and models: who goes to and fro between a model and its scene looks for what was open last, not for its kind. Its file is `recent-scenes` still, for the lists there are. An editor of a program with readers of its own has the same one, so what this one cannot read is left out of the menu and not of the list. `Editor` has no default for it, so no test writes into the home of who runs it.
- **What is collected is what is seen**, unsaved changes too: the older state of the file would be a surprise for who has just moved a tree, and to save on the way would write a file that nobody asked to write. *Rejected*: to go on in the copy, as Save as does: the next change would be in the
  folder that was given away, and models exported again go on coming to the first one.
- **The copying has `LoopWorks` of its own** and not `app.work`: by `app.loading` the camera of a scene just opened waits for its models, and so does an agent for its picture; gigabytes would hold both. 6.3 GB took 3 s on one SSD, and no turn was longer than 11 ms (RTX 4080, 2026-12-25).
- **What files a model has is asked of its reader**, which reads all of it for that, beside the loop: a track may have gigabytes. So a missing file and a folder that is not empty are told when the files are found and not in the window of files; the question waits until nothing is in hand.
  "Stop" while a reader is at it waits for nobody: what it finds is thrown away. **Of glTF the JSON tells them**: 1.5 ms for `coast_rocks_02`, 36 MB in five files, and 90 to 400 by a whole reading, at each collecting. It also names buffers that no mesh uses, which a reader does not open.
- **It belongs to the editor and not to the desk**: another scene may be opened meanwhile. At the end of the editor it is asked about, and an end all the same takes away what is half there.
- **An agent names a folder and gives no path**, by the rule of `RemoteTool`: beside the folder of the scene, for in it Shift+A would offer each model twice. The window of files begins there for the same reason.
- **`Editor.run` takes `readers` and `types`, and no app**: the editor chooses the sky, the inspector and the rays of its app, and would have to check another one. It has no list of texts of GLSL in place of the engine's, as `ProstorApp` has, until somebody asks.
- **A file that ends with `.jsonl` is a scene**, whoever has a reader for it.
- **A drop is refused rather than guessed**: a scene among other files; several models where one is looked at; a folder, which may have hundreds; anything while a menu is open.
- **Where a drop is**: X11 tells the place by `XdndPosition` and Windows with the drop, but neither lets the mouse in before, so `GlfwWindow` does. On Wayland GLFW 3.5 leaves the place out (`dataDeviceHandleMotion` is empty): the
  desk waits half a second for the mouse to come in. Read in its source and played by a script, not seen on Wayland or Windows.
- **A real mouse is tested** on the hidden display: `FileDragger` and `ScreenMouse`, processes with a `Robot` of AWT, drop files and click through the bar. All in `EditorWindowSuite`, for suites run side by side and a display has one mouse. A held pointer sees nothing of a `Robot`: GLFW reads raw motion then.
- **A handle that is pressed and let go is a click on what lies under it**: arrows of a thing cover it from afar, and the second click would never come to what is behind. All handles at once hide a thing of a metre, so at
  first there are the arrows alone.
- **A rectangle is held against the corners of the box of a thing in the picture**, `PixelTouch`, not against what is drawn: a tree is taken by its empty corner too, and one behind a wall. Blender takes what is seen; for that
  the pick would have to answer for many pixels.
- **Hidden and locked are not in the file**: they would be a change in git for each look behind a wall, and a game would have to know of them.
- **An agent waits for the owner rather than being merged into what is under way**: a drag began with the lines of before, and a menu for a name holds a thing that a change may take away. Both ends are then ordinary steps, in their order.
  *Rejected*: to carry a drag over to the new scene, for three hands (`ThingHands`, `HangingThing`, `DroppedModels`) would each have to know how.
- **An agent writes over a line only as it knows it**: its line is a whole, so a new colour with an old place would take back what the owner has moved. `ToldLines` has the text of each line it was told or has put; a refusal tells the line of now, so the next try is right.
- **`change` answers when nothing loads any more**, so the next `picture` has no magenta boxes, 10 s at most.
- **A model of an agent is of a file that Shift+A offers**: else a line would be a way to open any file of the disk.
- **`ChoiceMenu` reads `FrameInput` and not ImGui**, which only draws it: a script of `HeadlessRun` plays through it as a person does. A click on a line is ImGui's. For the fields of the panel and for the bar tests give ImGui its events: `BarHand` finds a line by its name with the mouse.
- **On llvmpipe a turn of a test is drawn when somebody looks, and each 16th**, by `EditorHand`; on a real card each is, under validation. The sky, the scene and the tone were 55 of the 60 ms of a turn, and a menu is searched by 3000 of them: all tests of the editor went
  from 636 to 131 s, with four JVMs in place of two. Who asks for the light over time says `hand.watch()`.
- **A key with two meanings ends the program at its start**, `KeyTable`; a row without a test fails `EditorKeysSuite` or `SceneKeysSuite`, which go by the rows.
- **A file is looked at four times a second** by `readChanged` of `StandingLayout`, which costs some microseconds. Not when the window gets the focus: Blender may write longer than the way back to the editor takes, and with two displays there is no way back.
- **The slab goes to the model, not the model to the slab**: a model whose zero is not at its bottom is to be seen as such, its numbers are in the panel.
- **The exposure is that of a grey card in the light there is, and no eye that follows the picture**: by `AppEye` alone the slab, most of the picture, was shown as 18 % grey, brown by the morning sun, and a dark model was lost
  in it. The light of the sky on the card, a share of that of the sun for each colour, was found by the slab: it is within 9 of 255 of grey from 7 to 17 h; at 6 h, towards the sun, 16 off.
- **A small model has a precise box**, wider by 6 cm, for a box takes over from the common shadows in its first 5 cm: without it a car of 7 cm had no shadow at all. From a ball of 10 m on the common maps are as fine.
- **The ground of the sky is as grey as the slab**, so the floor has no edge.
- **The grid of the floor is at y = 0 in a scene and at the bottom of a model**, where a post of 25 m, exported in a wrong unit, is seen to be one. Shift+Alt+Z takes away all that is drawn over a picture, as in Blender: the marks and boxes with it.
- **F4 is the graph of the frame**, F2 in other programs: in Blender F2 is a name.
