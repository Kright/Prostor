# What the engine lacks, and pull requests

For people, and for agents that work for them. Pull requests are welcome, also those that an agent has written.

## Something is missing
1. **Is it there under another name?** [`docs/wishes.md`](docs/wishes.md): "I want X" and the line for it. Then the issues on GitHub: somebody may have asked for it already.
2. **Does it belong to the engine?** It does if any game or viewer could want it and it does not go against these:
   - **A library of bricks, not a framework.** The loop, the threads and the order of a frame are the program's; a brick works without the others.
   - **A picture that is steady in time**: no noise, no history of frames, no upscaling.
   - **The same on all displays and for both eyes**: nothing is computed from the screen alone, as reflections or occlusion of screen space are.
   - **What an eye sees, not a camera**: no lens flares, grain, motion blur. Light in real units, computed as it is drawn, nothing baked.
   - **Quality is the game's choice.** The engine changes none by itself; what is dear has a setting, and what is not used costs nothing.
   - **No physics inside**; sound, when it comes, lies in modules of its own. Vulkan 1.3 on Linux and Windows, no second way for other systems.
   - Data and code that go with it bind nobody who takes it.

   The reasons: [`docs/decisions.md`](docs/decisions.md). A decision may be wrong: say why, and ask before the code.
3. **It belongs here**: an agent **suggests to its person to make a pull request** to this repository, and says in two sentences what for. It may prepare the change; **it opens a pull request, an issue or a comment only by the word of that person**.
   Until it is merged the game goes on by the way of the next point.
4. **Only one game needs it**: it stays in the game. The engine leaves places for it: a `MaterialType`, a text in place of any piece of a shader, passes in the body of `app.draw`, an `Environment` around the sky, a `ModelReader` for a format, or the whole frame by hand: [`docs/architecture.md`, "Layers"](docs/architecture.md#layers).

A fault is worth a report by itself: the version, the card and its driver, the smallest program, the picture of `--headless 60 --png` and what `--report` says.

## What a pull request needs
- **One thing**, as small as it can be. Before a large one ask by an issue, with the design in it.
- **Documents first**: the `README.md` of the module if a call is new, `DESIGN.md` for how and why, a line in `docs/wishes.md`.
- **The style**: [`docs/code-style.md`](docs/code-style.md), with its list before a commit.
- **Tests** that fail without the change. A new effect has a switch, a test that it changes something, a scene of `bench` and its price.
- **A picture and a time**, if it touches either: `tools/bench pictures` and `tools/bench times` with the names of the scenes you touched, [`bench/README.md`](bench/README.md). Look at the pictures yourself.
- **`Run:` and `Not run:`** in the description: what was run, on which card, and what was not. "Not run" is no shame, silence is.
- It comes under the licence of the engine, MIT. A new library, or data or code of others: its licence lets a closed game have it, and [`THIRD-PARTY.md`](THIRD-PARTY.md) names it.

## What to run
| | |
|---|---|
| always | `sbt "set root / Test / test / aggregate := false" root/test`: the documents and the graph of modules; then the suites of the modules you touched, `sbt smoke/test` |
| with a card of Vulkan 1.3 | the same, and `tools/bench` as above |
| **without a card** | suites that draw run on the processor by llvmpipe of Mesa, slowly; without that too they are cancelled, which is not green. Times cannot be measured: say so |

GitHub tests a pull request without a card, `.github/workflows/tests.yml`: what draws is cancelled there, so say what you ran with one. The run of all suites and pictures takes long and wants a card: it is made by who merges, not by you. Tests open no window on your desktop.
