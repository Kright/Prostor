# bench

Says of a change what an eye and a clock would: which pictures are not what they were, and what the frame costs now. Not published. How it measures: `DESIGN.md`.

```bash
tools/bench pictures     # the sources as they are against the last commit, bit for bit; a minute or two
tools/bench times        # the same for the time of each pass
tools/bench scenes       # what there is
tools/bench world        # through a world larger than the memory: is a frame late, is a thing
```

The first two take names of scenes and `--against <commit>`. They leave 0 if nothing is told, 1 if something is, 2 if it could not be found out. What is told is printed;
pictures and tables are in `target/bench`. `tools/whole-run` compares the pictures of a merge with those of `origin/master`, beside all suites.

| | |
|---|---|
| `--png` | `target/bench/<scene>.png` of scenes that are as they were too; of those told it is always there: before, after, where they differ |
| `--twice` | draws every scene once more: does it differ from itself |
| `--alone` | measures the sources only, for the numbers of a document |
| `--meshlets` | in place of a commit: scenes with their meshes in pieces against the same as they are, all that have both or those named: `tools/bench times --meshlets street` |
| `--journal` | adds a line a scene to a journal of times, `journal.tsv` in this folder, made at the first use. Git ignores it: its numbers are of one card and mean nothing beside those of another |
| `BENCH_JOURNAL=<file>` | another journal, from the root of the sources; one that git keeps grows with the engine |
| `--pairs <count>` | more turns than 12, for a smaller change |
| `DECK="ssh [options] user@host"` | does it on the Steam Deck, scenes of one display only, results in `target/bench/deck` |
| `BENCH_CARD=<part of a name>` | another card than the first |
| `BENCH_LOCK=<file>` | is held while the device is used, not while sources are compiled |

## How to read it
- **A picture is told if one bit of one pixel is another one**, or a number of its frame: passes, draws, bytes, triangles, objects, memory. A bit may be right: look at the png and say why.
- A scene that **differs from itself** is a bug of the engine or of the scene, whatever was changed.
- **A time is told** if it is surely another one, by over 2 % and 5 µs or 10 % and 2 µs, and is seen again by new programs. `±` is half the distance of the bounds: a smaller change could not be seen by this run.
- Others on the machine do not spoil `times`, for both programs draw by turns; they do spoil `world`, which runs in real time: repeat a bad result on a quiet one.
- **On three displays 1 to 2 % of the GPU may be of the place in memory**, not of the change: `town-three` was 1.6 % dearer than a commit, in clearing, colour and resolve, and that commit 1.5 % dearer than it when the two were turned round.
  So before believing such a change ask from the other side: `--against` the new commit in a worktree of the old one.
- The clock of the GPU stands beside each number: numbers at different clocks are not compared, turns are.
- What no scene draws is not seen. Of a town `harbour-far`, `harbour-street` and `harbour-night` show a region out of lists; real ones, out of maps, have `tools/city-pictures`.
- **`--meshlets`**: `times` tells what pieces change of a frame, and the triangles of both. `pictures` is `FAILED` if leaving pieces out changes a bit, or nothing is left out, and `CHANGED` by what cutting does: triangles in another order.
  The scenes, `street-meshlets`, are drawn only by their names, and so compared with a commit as any other.

## A new scene
A few lines in the file of those like it; `BenchScenes` joins the files. It earns its place if something could break that no other scene shows.

```scala
private val alley = new BenchScene("alley", "what only this scene shows")((app, _) => {
  app.build("tree", FlatArray.from(ArraySeq.tabulate(9)(i => Placement.at(3.0 * i - 12, 0, 12))))(StreetModels.tree(new Random(1)))
  val view = app.look(new FlyingCamera(Pga3dPoint(0, 2, 0)).pose)
  () => BenchView(view)
})
```

It is drawn 8 frames, 1/60 s each, all loaded in the first. What moves does so by `app.time` or `app.frameNumber`, never by a clock. `isTimed` if its passes are not
timed by another; it then runs on for thousands of frames and has to stay alike. A world that comes and goes, a `Scenery` too, needs `sceneLimits`, fixed ones. A commit that has not the scene yet makes it `new`: look at its picture once.

## A large world
`tools/bench world`, with `drive`, `flight` or `jump`, goes through 6 GB of 432 tiles on three displays and leaves 1 if a frame stood over twice the median, a tile was late, a file was not loaded, or the memory went over
`--budget`, 3072 MB. The tiles come by the `WorldStreamer` of the engine, with `--by-hand` as whole models within `--radius`, 600 m. `--hz`, 120, the grid of refreshes; `--one-display`, `--unheld` only judges by the budget, `--spoil` puts in two faults that have to be told.
- **On the disk**: `~/.cache/prostor/bench/world`, 12 GB, half of it files and half prepared models, 16 GB at most, refused with less than 24 GB free. Made in 3 to 4 minutes at the first run and whenever its version or seed is
  another, which deletes the one before; a new format of prepared models costs 100 s. Nothing else clears it. **To clear it**: `rm -r ~/.cache/prostor/bench/world`, at any time but while `tools/bench world` runs; the next run makes it again.

Pictures and built trees are kept in `~/.cache/prostor/bench` too: up to 6 GB of pictures, over it those not used for an hour go, and the last 12 trees.
