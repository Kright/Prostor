# Prostor: rules for agents

A graphics engine in Scala 3.9+ on Java 25+ over Vulkan 1.3. A library of bricks, not a framework. Goals: `README.md`.

A developer may keep notes of their own in a folder `private` and in `AGENTS.local.md`: neither is published. If there is `private/README.md`, read it first.

**Read first:** `docs/architecture.md` (modules, a frame), `docs/decisions.md` (do not reopen one silently: say why and ask),
`README.md` of the module you touch, `docs/wishes.md` (what a game may want and where it is), `docs/faults.md` (what to open when a picture is wrong or slow).
**Before you write code: `docs/code-style.md`**, the rules of code and API, whatever model you are; its list at the end is gone through before a commit.

## Documents
- The document comes first, the code follows it. A change of design changes the document in the same commit.
- The essence only: what a reader cannot get from signatures. No history, no plans of plans, no repeating, no lists of what is not used.
- A module has two files; read both before a change. **`README.md` is for who uses it**, as short as it can be, with no fixed limit: examples compiled by a test, calls with defaults, units, the price and how to lower it, traps, what may be replaced.
  A large subject that stands alone may have a page beside it, as `nature/ROADS.md`, of the same kind.
  Listings that begin with "```scala signatures" are checked against the code by `ReadmeNamesSuite`. **`DESIGN.md` is for who changes it**: how it is made and why, what was measured.
- What was tried and rejected stays, in one line with its number.
- **What grows old by itself stays out of a `README.md`**: on which computers it was run and when, by whom, versions of drivers. Say what it works on, and where trouble may be.

## Checks
- Say what was run and what was not: `Run:` and `Not run:` in every report and commit.
- **Run the suites of the modules you touched**, for `vulkan` those of `glsl` too, where its suites with GLSL are, and `EngineGlslSuite` with new GLSL. Ask the person you work for before a long run: all suites of `engine`, all pictures or times of the bench.
- **The run of all suites and pictures is made once, after a merge, by the one who merges**: `tools/whole-run [<commit>]`, in lanes side by side. Only its 0 is a pass; after 3 look at the pictures it names. A module that opens windows is named in it, any other gets there by itself.
- Do not follow `master` while you check: name the commit you stand on. Mutations are for new logic that is intricate, not for all.
- **llvmpipe draws on the processor**: beside a card its tests are cancelled, for they are slow. `PROSTOR_SOFTWARE=1 sbt …` asks it too: do so for new GLSL or a new use of Vulkan, with the suites that touch it. A fault that only it shows is a fault.
- What touches a picture or the time of a frame: `tools/bench pictures <scene>…` and `tools/bench times <scene>…` of the scenes you touched, before the commit (`bench/README.md`); all of them are a long run. Look at the load of the card (`nvidia-smi`; elsewhere `gpu_busy_percent`) before you measure time.
- A helper of tests lies in `<module>/src/test`, and in `<module>/src/testkit` once suites of another module use it (`docs/architecture.md`, Modules).
- A test without a device is cancelled, never green; without a card that other suites of the run had it fails.
- A Steam Deck has one small display and is weak: nothing is tested or measured there with several displays. `tools/deck` runs suites and programs on one.

## On somebody's computer
- **No window on the desktop of the person at this machine**: it takes the focus while they type. Tests open none unless `PROSTOR_TEST_DISPLAY` names a display: without it suites of windows are cancelled.
  `tools/hidden-display sbt test` runs them on a display nobody sees, and so any program with a window, `tools/hidden-display java …`.
- Stop a process by its pid, after a look at `/proc/<pid>/cwd`: it must be yours. No `pkill`, no `killall`: a pattern also fits the runs of others.
- No search over the whole disk or home: no `find /`, `find ~`, `grep -r` from there. Look where the thing can be, or ask.
- A job in the background has an end of its own (`timeout -k`) and is looked at when it should be over; a mutant may never end. See that no JVM of yours is left.
