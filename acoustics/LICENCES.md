# What is inside `prostor-acoustics-natives`

One library of Steam Audio 4.8.1, commit `0da18255cca520771f363ee01f100572b39a308e`, of https://github.com/ValveSoftware/steam-audio, **changed** by `tools/acoustics-natives.patch` and compiled by the script `tools/acoustics-natives` of Prostor.
Each file that was changed says so at its head. `sources.txt` has all files that the compiler has read, `compilers.txt` the versions of the compilers. Of Intel IPP, FFTS, Embree, Radeon Rays, TrueAudio Next and MySOFA, which Steam Audio can be built with, there is nothing here.

| What | Holder | Licence | Text |
|---|---|---|---|
| Steam Audio | 2017–2023 Valve Corporation | Apache 2.0 | `Apache-2.0.txt` |
| `prostor_shadow`, `prostor_flight`, `prostor_late` and `prostor_flush`, added by us | 2026 Igor Slobodskov | Apache 2.0 | the same |
| Spherical Harmonics Library, in Steam Audio | 2015 Google Inc. | Apache 2.0 | the same |
| FlatBuffers, its headers | 2014, 2017 Google Inc. | Apache 2.0 | the same |
| the measured head: subject 124 of the CIPIC HRTF Database, in Steam Audio; its bass is levelled by us | 2001 The Regents of the University of California | free for any use, with its notice | `cipic.txt` |
| PFFFT, and FFTPACK in it | Julien Pommier, Hayati Ayguen, Dario Mambro; the University Corporation for Atmospheric Research | BSD-like, 3 clauses | `pffft.txt` |
| Linux: what GCC links of libgcc and libstdc++ into each library | Free Software Foundation, Inc. | GPL 3 with the GCC Runtime Library Exception, which lets a library of any licence hold them | `COPYING3`, `COPYING.RUNTIME` |
| Windows: libgcc and libstdc++, linked in whole | the same | the same | `gcc.txt` |
| Windows: the runtime of MinGW-w64 and winpthreads | the mingw-w64 project, Lockless Inc. and others | ZPL 2.1, MIT, BSD, public domain, file by file | `mingw-w64.txt` |
