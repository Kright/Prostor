# prostor-stars: how it is made, and where it is from

For who changes the module; how to use it is in `README.md`. Plain data, 305 KB of text, 125 in the jar. It stands on `prostor-sky` for the types `Star` and `MoonMap` alone.

## Origin and licence
**The stars are those of the Henry Draper Catalogue**, Annals of the Astronomical Observatory of Harvard College 91–99, 1918–1924. Annie Jump Cannon told the class of each of its 225 300 stars by eye; Edward C. Pickering led the work and measured the magnitudes with
his observers. Nobody has to name them; the file does. The copyright of the books is over: Pickering died in 1919, Cannon in 1941. The numbers over 225 300, the extension of 1925 and later, are not used.

**The copy is NASA's**, the table `heasarc_hd`, taken on 2026-12-24: <https://heasarc.gsfc.nasa.gov/FTP/heasarc/dbase/tdat_files/heasarc_hd.tdat.gz>, described at <https://heasarc.gsfc.nasa.gov/W3Browse/all/hd.html>. The books were typed in at the observatory of Yale under Dorrit Hoffleit in the
sixties and corrected by NASA's Astronomical Data Center, whose number 3135 it is.
- **What NASA said of it**: "All ADC data are public domain unless otherwise stated in the "ReadMe" file. The data are for scientific use only and have no commercial value" ([questions of the ADC, 2002](https://web.archive.org/web/20021208173013/http://adc.gsfc.nasa.gov/adc/questions_feedback.html)). The
  [ReadMe](https://vizier.cfa.harvard.edu/ftp/cats/III/135A/ReadMe) of this catalogue states nothing otherwise. The second sentence sits ill with the first; we read it as a word on what the data are good for, since what is in the public domain has no terms of use. The page of HEASARC states no terms.
- NASA asks, and does not demand, that a publication names the authors and the center.
- **Not from Strasbourg**: the same table in VizieR comes with a [duty to cite](https://web.archive.org/web/20250126105714/https://cds.unistra.fr/vizier-org/licences_vizier.html), and with rules for trade.

**Two old books fill what the catalogue leaves out**, read by eye from scans; the numbers are in `OldBooks`:
- Lewis Boss, *Preliminary General Catalogue of 6188 Stars for the Epoch 1900*, 1910 ([scan](https://archive.org/details/preliminarygener00carnrich)): the own motion of 49 stars faster than 0.85″ a year, and the range of 13 variable ones;
- Edward C. Pickering, *A Catalogue of 1520 Bright Stars*, Annals 48, no. 4, 1903 ([scan](https://archive.org/details/annalsofastronom00harv)): the range of 21 variable stars, and four magnitudes.

One thing is new: seven temperatures of red giants, from van Belle and others, [2021](https://arxiv.org/abs/2107.09205), table 7.

**Why not** the usual ones:
- Gaia, Hipparcos and Tycho-2: CC BY-NC 3.0 IGO, not for trade.
- Wikidata: it says CC0, but its places and magnitudes are copied from Gaia, Hipparcos and Tycho-2.
- The Bright Star Catalogue of Yale: may not be given away changed.
- HYG: CC BY-SA 4.0, and made of Hipparcos and Yale's.

## The file
A line a star: its number of Henry Draper, right ascension and declination of J2000 in degrees, magnitude, B − V. Made by
```
sbt "stars/Test/runMain me.kright.prostor.stars.fetchStars"
```
which keeps the 11 MB of NASA's table in `target/draper` of the module. A wrong star is mended in `OldBooks` or `StarRules`, not in the file.
- **To a magnitude of 6.6**, which is 6.5 in the band V. A double star is judged by its whole light.
- **Two numbers with one place and one magnitude are the light of both**, and count once. The books mark it with a C, NASA's table does not. For α Comae and γ Coronae Australis, two equal stars each, Pickering has the whole; six fainter such pairs, from 5.2 on, are 0.75 too faint.
- **The fast stars are moved by a hundred years**, from 1900 to 2000. The rest stay where they were: all but one go less than 1.4′ in that time.
- **A variable star is halfway between its brightest and its faintest**, Mira at 5.6; one that is mostly at its brightest, as Algol, is that bright. The catalogue has none of them, only the word "variable".
- **B − V by the class**: to G0 the index the catalogue itself prints; for G5, K and M the temperature of a giant, since the plates of 1910 made them too blue by up to 0.4.
- Nebulae, clusters and novae are left out, and two misprints of NASA's table, 78916 and 62122.

## How right it is
Compared on one machine with modern numbers, of which nothing was taken:

| | median | 95 % | 99 % |
|---|---|---|---|
| place in 2000 | 0.6′ | 1.3′ | 1.7′ |
| magnitude, close stars as one | 0.10 | 0.28 | 0.43 |
| B − V | 0.07 | 0.36 | 0.55 |

- **The places are printed to 0.1 minutes of time and 1′**, and that is the error. It is a pixel at 1.4′ to 2.4′ a pixel; with a zoom of 10 a shape is still right, a close pair is not.
- **The magnitudes are fainter by 0.07**, for the first stars by up to 0.3: Arcturus is 0.24, not −0.05, Betelgeuse 0.92 where 0.5 is its mean. The scale is left as it was printed. All stars together are 7 % too faint. The two of a close double star stand in one point.
- **Missing, to V 6.5: 349 of 8866**. 275 are a little fainter than 6.6 in the catalogue. 45 are variable, 18 of them to 6.0: the two books are silent, or the mean is below 6.6, as of χ Cygni and R Hydrae. The other 29 are fainter still there; the brightest is 6.0.
- **Off their place by more than 2.8′**: HD 16187 of 6.2, by 9′, a digit lost in NASA's table, and HD 13445 of 6.3, by 5′, whose motion Boss does not have.
- The 51 brightest are held by `BrightStarsSuite`, from tables anyone knows.

## The face of the moon
`moon.png`, 768 × 768, 328 KB, one channel: the near side and 12° beyond its edge, for the moon sways by up to 11.4°. A texel is 0.23° of the moon; at 260 pixels across the disc, a zoom of 20, there is more in it than is seen, at 1000 it is
a little soft. It is made of brightness without shadows, so craters show at full moon and the edge of the night has no relief.

**Origin**: the wide camera of the Lunar Reconnaissance Orbiter, from the Planetary Data System of NASA, taken on 2026-12-24. Mosaics in the band of 566 nm, brought to one light, 30° aslant, by M. Robinson's team at Arizona State University (Boyd and
others, 2012), data set `LRO-L-LROC-5-RDR-V1.0`, volume `LROLRC_2001`:
- `WAC_EMP_566NM_E300N0450_064P`, and so `N1350`, `N2250`, `N3150`, `S0450`, `S1350`, `S2250`, `S3150`: from 60° south to 60° north, version 1.2 of 2020, 88 MB each;
- `WAC_EMP_566NM_P900N0000_152P` and `WAC_EMP_566NM_P900S0000_152P`: around the poles, version 1.3 of 2025, 347 MB each.

The first is <https://pds.lroc.im-ldi.com/data/LRO-L-LROC-5-RDR-V1.0/LROLRC_2001/DATA/MDR/WAC_EMP/WAC_EMP_566NM_E300N0450_064P.IMG>, the others lie beside it.

**Terms**, <https://lroc.im-ldi.com/about/terms>, read on 2026-12-24: "Data products available through the LROC Data Node of the PDS or through NASA PDS interfaces are in the public domain (see list of URLs below)." `pds.lroc.im-ldi.com` is in that list. The
pictures of the website of the camera are not: "Images available on the LROC website … are copyrighted". Nothing is taken from there.

**Made by** `sbt "stars/Test/runMain me.kright.prostor.stars.fetchMoon"`, which takes 1.4 GB once and keeps them in `target/lroc` of the module:
- A texel is the mean of all that was measured in it. The picture holds the square root, 255 is 3.6 times the mean.
- **The sheets of the poles are darker than the rest**, by one number for each: they are taken 1.179 and 1.186 times, by the mean of half a degree to both sides of 60°. Against the mosaic of the same camera by Hapke's formula, which goes over 60° without a joint, a
  step of 0.6 % is left in the north and 0.1 % in the south.
- Where the sun never shone while it was looked at, near the poles, there is the mean of the texels around.
- **The mean of the full disc is 1**, so the light of the moon stays that of the `Planet`; as it sways it changes by 3 % at most. Its eastern half, lit in the first quarter, is 15 % brighter than the western.

Tried: the mosaic by Hapke's formula, `WAC_HAPKE_566NM`, 1.2 GB up to 70° and nothing beyond. It is the same picture: 0.999 of correlation, the contrast to 0.2 %.
