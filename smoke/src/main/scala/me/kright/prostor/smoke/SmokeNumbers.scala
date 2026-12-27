package me.kright.prostor.smoke

import me.kright.prostor.glsl.GlslPiece


import scala.collection.immutable.ArraySeq

/** Numbers that the code and the shaders are to have alike. */
private[smoke] object SmokeNumbers {
  /** as many as the masks of the shaders hold */
  val mostPuffs = 4096
  val mostCabins = 2
  /** cells of a level along x and z, and up */
  val levelSide = 64
  val levelHeight = 16
  /** texels of the noise in each direction */
  val noiseSide = 64

  val glsl: GlslPiece = new GlslPiece("smoke_numbers", ArraySeq.empty,
    s"""// gives: const float smokeAlbedo; const int smokeMostCabins; const int smokeNoiseSide; const int smokePuffWords; const vec3 smokeHue; const vec3 smokeLevelSize
       |// what `SmokeColor.white` gives back
       |const float smokeAlbedo = ${SmokeColor.white.g};
       |// The extinction of red, green and blue, that of `SmokeHue.fine`: soot and rubber are finer than the waves of light, and what lets less through is not grey
       |const vec3 smokeHue = vec3(${SmokeHue.fine.red}, 1.0, ${SmokeHue.fine.blue});
       |const vec3 smokeLevelSize = vec3($levelSide.0, $levelHeight.0, $levelSide.0);
       |const int smokeMostCabins = $mostCabins;
       |const int smokeNoiseSide = $noiseSide;
       |// a bit for each puff
       |const int smokePuffWords = ${mostPuffs / 32};
       |""".stripMargin)
}
