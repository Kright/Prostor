package me.kright.prostor.sky

import me.kright.prostor.glsl.GlslPiece


import scala.collection.immutable.ArraySeq

/** Numbers that the code and the shaders are to have alike. */
private[sky] object SkyNumbers {
  val transmittance: TableSize = TableSize(256, 128)
  val scattered: TableSize = TableSize(128, 32)
  val seen: TableSize = TableSize(256, 128)
  val mirrored: TableSize = TableSize(64, 32)
  val illuminance: TableSize = TableSize(32, 16)
  /** of a slice, without the column that repeats the first one */
  val aerial: TableSize = TableSize(32, 32)
  val cloudAir: TableSize = TableSize(3, 1)
  val slices = 32
  val slicesAcross = 8

  /** metres after which clouds repeat */
  val cloudTile = 24_000.0
  /** of the thin layer: longer, and its streaks are wider */
  val cloudHighTile: Double = cloudTile / 0.35
  /** texels of the map of clouds */
  val cloudMapSide = 1024
  /** texels of half the directions in the table of near clouds all around */
  val cloudSphereSide = 64

  val glsl: GlslPiece = new GlslPiece("sky_numbers", ArraySeq.empty,
    s"""// gives: const float cloudHighTile; const float cloudMapSide; const float cloudTile; const float moonMapHalfWidth
       |// gives: const int cloudSphereSide; const int skySlices; const int skySlicesAcross
       |// gives: const ivec2 cloudAirSize; const ivec2 skyAerialSize; const ivec2 skyIlluminanceSize; const ivec2 skyMirroredSize; const ivec2 skyScatteredSize; const ivec2 skySeenSize; const ivec2 skyTransmittanceSize
       |const ivec2 skyTransmittanceSize = ${transmittance.glsl};
       |const ivec2 skyScatteredSize = ${scattered.glsl};
       |const ivec2 skySeenSize = ${seen.glsl};
       |const ivec2 skyMirroredSize = ${mirrored.glsl};
       |const ivec2 skyIlluminanceSize = ${illuminance.glsl};
       |const ivec2 skyAerialSize = ${aerial.glsl};
       |const ivec2 cloudAirSize = ${cloudAir.glsl};
       |const int skySlices = $slices;
       |const int skySlicesAcross = $slicesAcross;
       |const float moonMapHalfWidth = ${MoonMap.halfWidth};
       |const float cloudTile = $cloudTile;
       |const float cloudHighTile = $cloudHighTile;
       |const float cloudMapSide = $cloudMapSide.0;
       |const int cloudSphereSide = $cloudSphereSide;
       |""".stripMargin)
}
