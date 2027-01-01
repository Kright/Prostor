# prostor-acoustics-natives: an unofficial build of Steam Audio

**This is not a release of Valve.** It is [Steam Audio](https://github.com/ValveSoftware/steam-audio) by Valve Corporation, changed and compiled for [Prostor](https://github.com/Kright/Prostor), a graphics engine that hears by it.
Faults of these jars are reported to Prostor, not to Valve. Steam Audio is a trademark of Valve Corporation, named here only to say what this is made of.

- **What is left out**: Intel IPP, Embree, FFTS, Radeon Rays and TrueAudio Next, which its own builds have or may have, and MySOFA, by which it reads heads from files.
- **What is changed**, each file with a word on it at its head, all in `tools/acoustics-natives.patch` of Prostor: it is built by GCC for Windows too; tables need not be aligned; numbers next to 0 are taken for 0; its rays are the same in each run;
  the bass of the measured head is as loud in both ears, and no longer upside down; echoes come from four directions of the world and are as loud as a wall makes them, with no leap where a single ray ends near a source, finer in time, without what comes within 10 ms and, if asked, without the images of near walls; the newest of them is never lost.
- **What is added**, of Prostor and no part of Steam Audio: `prostor_shadow` asks how much of a ball is hidden and by what; `prostor_flight` tells what still flies among the walls, and the energies found of a source;
  `prostor_late` levels late echoes in closed places; `prostor_flush` takes numbers next to 0 for 0, which some processors are slow with.
- **Made of** the tag `v4.8.1`, commit `0da18255cca520771f363ee01f100572b39a308e`, by the script `tools/acoustics-natives` in the repository of Prostor.
- **The version** is that of Prostor, whose part these jars are: the library is mostly the same from one to the next.
- **Two jars**, `prostor-acoustics-natives-linux` and `prostor-acoustics-natives-windows`, for x86-64, with a file each and the licences of all that is in it.

**There is no Java or Scala here**, so the jars of sources and of documentation hold only this page and `LICENCES.md`. What the compiler has read is listed in the jar with the library, `sources.txt` below `META-INF/licenses`, and the versions of the compilers in `compilers.txt`.
