package me.kright.prostor.stars

/** What the Henry Draper Catalogue leaves out, read by eye from two other books of its time, by its numbers. */
object OldBooks {
  /** Seconds of right ascension and seconds of arc a year, for whatever is faster than 0.85″: Lewis Boss, Preliminary General Catalogue of 6188 Stars, 1910. */
  val motions: Map[Int, (rightAscension: Double, declination: Double)] = Map(
    1581 -> (0.2723, 1.166), 2151 -> (0.7015, 0.323), 4614 -> (0.1390, -0.522), 4628 -> (0.0500, -1.144), 6582 -> (0.3921, -1.556),
    10700 -> (-0.1195, 0.856), 13974 -> (0.0925, -0.246), 16160 -> (0.1208, 1.463), 19373 -> (0.1292, -0.080), 20766 -> (0.1947, 0.677),
    20794 -> (0.2824, 0.748), 20807 -> (0.1924, 0.692), 22049 -> (-0.0657, 0.013), 26965 -> (-0.1484, -3.435), 39091 -> (0.0905, 1.072),
    48915 -> (-0.0366, -1.206), 61421 -> (-0.0466, -1.030), 63077 -> (-0.0205, 1.691), 69830 -> (0.0191, -0.991), 82328 -> (-0.1026, -0.549),
    100623 -> (-0.0533, 0.813), 102365 -> (-0.1327, 0.387), 103095 -> (0.3405, -5.801), 114710 -> (-0.0604, 0.875), 115617 -> (-0.0754, -1.084),
    124897 -> (-0.0781, -2.003), 128620 -> (-0.4874, 0.729), 128621 -> (-0.4874, 0.729), 131977 -> (0.0742, -1.754), 136352 -> (-0.1631, -0.276),
    142860 -> (0.0210, -1.297), 155885 -> (-0.0351, -1.142), 155886 -> (-0.0366, -1.122), 156026 -> (-0.0361, -1.123), 156384 -> (0.0959, -0.179),
    157214 -> (0.0099, -1.053), 165341 -> (0.0169, -1.102), 168723 -> (-0.0376, -0.699), 182572 -> (0.0494, 0.630), 185144 -> (0.1057, -1.754),
    190248 -> (0.1924, -1.146), 191408 -> (0.0360, -1.565), 192310 -> (0.0933, -0.192), 201091 -> (0.3523, 3.242), 201092 -> (0.3511, 3.073),
    209100 -> (0.4818, -2.591), 211998 -> (0.2865, -0.694), 219134 -> (0.2522, 0.296), 224930 -> (0.0622, -0.986))

  /** Stars that change, to a mean of 6.5: Edward C. Pickering, A Catalogue of 1520 Bright Stars, Annals of the Harvard Observatory 48, 1903; and Boss where
   * that one is silent. */
  val ranges: Map[Int, BrightnessRange] = Map(
    14386 -> BrightnessRange(1.7, 9.5), 19058 -> BrightnessRange(3.4, 4.2), 19356 -> BrightnessRange(2.1, 3.2, isBrightMostly = true),
    25204 -> BrightnessRange(3.3, 4.2, isBrightMostly = true), 29712 -> BrightnessRange(4.8, 6.8), 42995 -> BrightnessRange(3.2, 4.2),
    52973 -> BrightnessRange(3.8, 4.3), 56096 -> BrightnessRange(3.4, 6.2), 92055 -> BrightnessRange(4.5, 6.3),
    132742 -> BrightnessRange(5.0, 6.2, isBrightMostly = true), 156633 -> BrightnessRange(4.6, 5.4), 161592 -> BrightnessRange(4.4, 5.4),
    164975 -> BrightnessRange(4.3, 5.1), 173819 -> BrightnessRange(4.8, 7.8), 174638 -> BrightnessRange(3.4, 4.1),
    174694 -> BrightnessRange(3.8, 5.2), 175865 -> BrightnessRange(4.0, 4.7), 187929 -> BrightnessRange(3.7, 4.5),
    205730 -> BrightnessRange(5.0, 6.7), 206936 -> BrightnessRange(4.0, 5.0), 213306 -> BrightnessRange(3.7, 4.6),
    // Boss
    1760 -> BrightnessRange(5.2, 6.3), 17463 -> BrightnessRange(6.4, 6.4), 31964 -> BrightnessRange(3.0, 4.5, isBrightMostly = true),
    45412 -> BrightnessRange(5.0, 6.0), 57167 -> BrightnessRange(5.9, 6.7, isBrightMostly = true), 84810 -> BrightnessRange(3.7, 5.2),
    110914 -> BrightnessRange(5.6, 5.6), 122250 -> BrightnessRange(5.5, 6.5), 134453 -> BrightnessRange(5.9, 5.9),
    141527 -> BrightnessRange(6.0, 13.0, isBrightMostly = true), 168608 -> BrightnessRange(5.8, 6.6), 188727 -> BrightnessRange(5.6, 6.4),
    198726 -> BrightnessRange(5.5, 6.5))

  /** Pickering as above: Sirius and Canopus, which NASA's table has by later measures, and two pairs of equal stars, whose light would be halved. */
  val magnitudes: Map[Int, Double] = Map(48915 -> -1.58, 45348 -> -0.86, 114378 -> 4.47, 177474 -> 4.26)
}
