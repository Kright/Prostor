# bench: how it measures

For who changes it or doubts a number; how to use it is in `README.md`.

## Pictures

A scene is told if one bit of one pixel is another one, in the light (`app.picture.resolved`) or in what the display is given, or if a number of its frame is: passes
with their draws, dispatches and bytes, triangles, objects, versions in a switch, memory. `target/bench/<scene>.png` has it before, after, where they differ, and the
place of the worst difference enlarged.

- **A scene that differs is drawn once more.** If it differs from itself, that is told instead: a bug of the engine or of the scene, whatever was changed.
  `--twice` does so with every scene, `--png` writes `target/bench/<scene>.png` of those that are as they were too.
- Scenes whose picture is the same and whose numbers are not are told after the others, those with the same numbers together: 64 KB more in each is one thing to explain.
- Each scene is an app of its own, so none depends on those drawn before it, and none uses the cache of the engine: a change of the import is seen. A world that comes and goes cannot be without one: such scenes share a folder that is empty when the run begins and gone when it ends, so `--twice` compares what is made with what is read, too.
- The three of the harbour take some 40 s in a whole run, most of it the land to the horizon, made once for all of them.
- One after another: the loader of Vulkan does not survive several apps on threads (`vulkan/DESIGN.md`).

## Times

Two programs, of the sources and of the commit, hold the same scene open and draw it by turns, 12 pairs of 60 frames. What else the machine does slows both alike.

- Both run with the options of Java in `tools/program.jvm`, ZGC among them, as programs of the engine do. They are given at the start, not kept with a tree that is built, so an older commit gets them too; `BENCH_JVM` adds others for both.
- Of a turn the lower quarter of the times counts, for each pass: others only add to a time.
- Of the 12 ratios the median is the change, the second lowest and the second highest are its bounds, wrong once in 160. Told is what has zero outside of them **and** is
  over 2 % and 5 µs or 10 % and 2 µs (the CPU: 10 % and 50 µs) **and** is seen again by new programs, started twice more in turned order: who opens a scene first gets other
  memory, and by it the same code differs by up to 1.3 % of a frame on three displays and 2 µs of a pass, in all turns alike.
- A pass that is not in every frame, as maps that are kept, is timed over the frames that have it, and compared if every turn has it: how often it comes is not seen.
- `±` in a table is half the distance of the bounds: a smaller change could not be seen by this run.
- The clock of the GPU stands beside each number. A Deck with little to do lowers it: numbers at different clocks are not compared, turns are.

**With `--meshlets`** both programs are of one tree: one opens `street-meshlets`, the other `street`. By turns, for the clock of a laptop wanders by more than pieces win; `±` and what is told are as ever. A turn begins 400 frames after the scene is opened, so what is behind other
things is settled. Equal counts of triangles are told, for then nothing was cut or left out, and the times say nothing. In the journal such a scene has the change against the one without.
`objects` of its facts counts commands: each run of pieces is one.

## A large world

6 GB of 432 tiles of 250 m, made by a seed: fields, a town, a wood, a road, 10 224 lamps, zero 64 km away. Each tile has images and meshes of its own beside those that many share. Three ways through it on three displays:
`drive` at 80 m/s, `flight` at 250, `jump` of 10 km in one frame. Without names all three go.

- **What is told**: how long each frame was shown, median and longest; for the worst of those shown again, whether the loop or the card held them up, and which part of it; memory by time; tiles within 500 m of the eye that are not there.
  It leaves 1 if a frame stood over twice the median, a tile was late, a file was not loaded, or the memory went over the budget.
- **How it is measured without a window**: a grid of refreshes, 120 a second or `--hz`, that waits for nobody. A turn of the loop begins with a refresh. A thread of its own waits for the ticket of each frame and notes when the card is done;
  the frame is shown by the first refresh after that, one a refresh. So a long turn, a long pass and a long queue all count alike, and an even time of the card hides nothing.
- **What that leaves out**: the window system, `acquire` and `present`, the compositor, the display. The end of a frame is noted when a thread has woken, a little late.
- **The budget**, `--budget`, 3072 MB, is `VulkanNeeds.heapBytes`. The memory it refuses does not fail at first: VMA puts buffers and images into the memory of the computer and nobody is told, so what lies there is
  counted too, and over 256 MB is `OUT OF ROOM`. `--unheld` only judges by the budget, to see what a program would take.
- **It works in real time**, so others on the machine spoil it, unlike `times`: it tells their share of the processors. A bad result of a busy machine is to be repeated on a quiet one.
- `--spoil` puts a sleep of 30 ms into the loop and copies of some 30 ms on the card, at frames 300 and 450: both have to be told by their names.
- **What it gave**, 3 GB, 120 Hz, each the median of the runs and in brackets the best and the worst, for others use the machine: the longest frame shown, ms; refreshes with nothing new; the loop's turn that 99 of 100 stay under, ms.

| | `drive` | `flight` | `jump` |
|---|---|---|---|
| whole models within 600 m by `app.load`, prepared before | 46 (42 to 50); 3.1 % (2.4 to 3.8); 14.3 | 29 (25 to 33); 3.1 % (2.8 to 3.4); 14.1 | 21 (17 to 25); 0.4 %; 1.6 |
| no shared arena closed on the loop | 42 (33 to 83); 3.0 % (1.8 to 8.2); 14.4 | 33 (33 to 33); 3.7 % (3.6 to 3.8); 16.4 | 17 (17 to 17); 0.3 %; 2.5 |
| the same with lamps beside the loop | 33 (25 to 58); 0.3 % (0.2 to 1.5); 3.7 | 25 (17 to 33); 0.3 % (0.2 to 0.4); 3.9 | 50 (33 to 50); 1.1 % (0.9 to 1.3); 2.8 |
| **the `WorldStreamer`**, others at 21 % of the processors at most | **17** in each of 4; 0.01 %; 2.1 | **8** in each of 4; 0 %; 2.4 | 17 to 25, 3 runs each; 0.2 %; 4.7 |
| the same, others at 23 to 48 %, or the card held by them | 25 (17 to 42); 0.4 % (0.03 to 1.6); 5.1 | 25 (25 to 33); 6 % (2.3 to 40); 4.7 | 25; 0.9 %; 6.6 |

  The second row changes nothing here, where the loop closed 35 such arenas in a flight, 8 ms in all. It is for models that are prepared meanwhile (`vulkan/DESIGN.md`, "Lifetime").
  The third row had others at 5 to 37 %; its best machine, 5 to 6 %, gave 33, 25 and 50 ms. The median of the streamer's loop is 0.7 to 1 ms.
  **What is left of long turns** is `draw` in the frame of the jump, 10 to 17 ms on a quiet machine, one or two refreshes by luck: in the two that were traced 5.8 and 8 of it were `LampMaps.plan`, 2.3 and 2.6 the culling for maps of lamps, 2.1 their drawing. The
  streamer itself takes up to 4 ms once in some runs, for a model that gets finer: 2.3 in the traced ones, a tree at 427 places.
- Who brings the tiles is a `WorldHolder`: `TilesStreamed`, by the `WorldStreamer` of the engine, or with `--by-hand` `TilesByHand`: `app.load` of whole models within `--radius`, 600 m. In 3 GB 1000 m fit too; with `--radius 2000` 1.4 GB of the flight lie beside the card.
- **Its models are prepared before the first run**, in a cache of its own beside its files: the one that programs share is bounded, and a world would push their models out. So every run measures later loads, never the first.
- The scene `world` of `pictures` is four of its tiles with small images, made in memory: 5 s.

## What is kept where

| | where | why |
|---|---|---|
| pictures | `~/.cache/prostor/bench`, by device with driver, each once by its hash | 7 to 130 MB a scene, 0.6 GB in all, right for one device and driver only, and a commit draws its own again on demand. Over 6 GB the trees used longest ago go, none of the last hour: another run may compare with it |
| which tree has drawn them | the same, by the hash of the sources without Markdown | what was drawn before a commit serves after it; a text changes no picture |
| built trees | the same, jars of the last 12 | sources may be edited and compiled while a run goes on |
| the journal of times | `bench/`, ignored by git, or the file of `BENCH_JOURNAL` | a line is small and read years later. Its numbers are of one card, so a pull request must not bring them. Where git keeps one, a line is committed with what it measured, `git blame` names the commit, and `merge=union` in `.gitattributes` joins the lines of two branches. No file named `journal.tsv` counts as a source: a new line builds nothing anew |

A commit is checked out and built in the cache, not in a worktree: nothing appears in this repository. One without this module cannot be compared with.

## Traps

- What no scene draws is not seen: 8 in place of 16 for the anisotropy of the maps of own materials passed, until `own-materials` had such a map.
- A change of the scenes, of `examples` or of the models in `scene/src/testkit` changes pictures as one of the engine does.
- It is no suite of ScalaTest: those run on any device, and pictures belong to one.
- Memory counts of buffers the largest of each label: how many lists hold one of their own depends on how soon the GPU was done. So does which one of a pool a list gets: one that doubled was larger or not by the run, and 69 888 bytes made scenes `NOT THE SAME TWICE`
  until sets of draws took what is asked and no more (`ScratchBuffer.fit`). Blocks of structures for rays, 4 MB each, are left out of it.
