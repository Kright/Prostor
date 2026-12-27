# prostor-text: how it is made

For who changes the module; how to use it is in `README.md`. Stands on `prostor-view`.

- `stb_truetype` reads kerning from `GPOS` only if it does not stand in an extension, and says nothing: `tools/cut-font` takes it out. A font of one's own may be drawn without.

## The font
**Inter Medium 4.1** (https://github.com/rsms/inter, `extras/ttf/Inter-Medium.ttf` of `Inter-4.1.zip`), under the SIL Open Font License 1.1, read at the source on 2026-12-24:
`Inter-LICENSE.txt` lies beside it in the resources and in the jar. The licence allows to cut and to bundle it; it names no reserved font name, so the cut one keeps its own. `tools/cut-font` made
it: 477 letters, 52 KB of 417. Noto Sans has the same licence; Inter is drawn for screens.

## Measured
RTX 4080, 2026-12-24, scene `text-three` of `bench`: **50 lines of 38 letters on three displays of 2560×1440 take 0.03 ms of the GPU** and some 0.1 ms of the CPU; letters 5/3 as large
0.04 ms. The letters are 1.6 MB in memory, made in 0.1 s by all cores.

A letter is a map of distances to its edge, 64 texels for its size. Against the exact outline 1 pixel in 100 is off by a quarter at 20 to 30 pixels, 1 in 200 at 180: corners are a little round there.
With 32 texels it was 1 in 60 at 40 pixels, 96 were no better than 64.
