# What is inside `prostor-ktx-natives`

One library of KTX-Software 5.0.0-rc2, commit `16059fa93d834242a0aaed9bb54952d76b143fac`, of https://github.com/KhronosGroup/KTX-Software, compiled by the script `tools/ktx-natives` of Prostor.
`sources.txt` has all files that the compiler has read, `compilers.txt` the versions of the compilers. `external/etcdec/etcdec.cxx`, under a licence of Ericsson that is not open source, is not among them.

| What | Holder | Licence | Text |
|---|---|---|---|
| libktx, dfdutils | Mark Callow, The Khronos Group Inc., RasterGrid Kft. and other authors | Apache 2.0 | `Apache-2.0.txt` |
| Basis Universal, encoder and transcoder; jpgd in it | Binomial LLC | Apache 2.0 | the same, `basis_universal-NOTICE.txt` |
| decoder of ASTC in Basis Universal | The Android Open Source Project | Apache 2.0 | the same |
| astcenc | Arm Limited, Jose Fonseca, Olaf Bernstein | Apache 2.0 | the same |
| Zstandard | Facebook, Inc. (Meta Platforms, Inc.) | BSD, 3 clauses | `zstd.txt` |
| libdivsufsort-lite, in Zstandard | Yuta Mori | MIT | `divsufsort.txt` |
| TinyEXR, in Basis Universal, and code of OpenEXR in it | Syoyo Fujita and contributors; Industrial Light & Magic | BSD, 3 clauses | `tinyexr.txt` |
| tinydds, in Basis Universal | DeanoC | MIT | `tinydds.txt` |
| QOI, in Basis Universal | 2021, Dominic Szablewski | MIT | `MIT.txt` |
| uthash | 2003–2010, Troy D. Hanson | BSD, 1 clause | `BSD-1-Clause.txt` |
| headers of OpenGL | The Khronos Group Inc. | MIT | `MIT.txt` |
| miniz and pvpngreader, in Basis Universal | none | public domain (Unlicense) | |
| Linux: what GCC links of libgcc and libstdc++ into each library | Free Software Foundation, Inc. | GPL 3 with the GCC Runtime Library Exception, which lets a library of any licence hold them | `COPYING3`, `COPYING.RUNTIME` |
| Windows: libgcc and libstdc++, linked in whole | the same | the same | `gcc.txt` |
| Windows: the runtime of MinGW-w64 and winpthreads | the mingw-w64 project, Lockless Inc. and others | ZPL 2.1, MIT, BSD, public domain, file by file | `mingw-w64.txt` |
