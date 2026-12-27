package me.kright.prostor.light

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.light.lamp.{LampNumbers, PackedAreas}
import me.kright.prostor.light.shadow.ShadowTile
import me.kright.prostor.light.sun.SunMap

import scala.collection.immutable.ArraySeq

/** Numbers of the code that the shaders are to have alike. */
private[light] object LightNumbers {
  val glsl: GlslPiece = new GlslPiece("light_numbers", ArraySeq.empty,
    s"""// gives: const float lensExponentsBelow; const float mostShadowReach; const float sunDepthInWidths
       |// gives: const int beamTextureBits; const int hardwareShadows; const int lampPlaceBits; const int lensAreaBits; const int longLampList
       |// gives: const int penumbraShadows; const int shadowInAir; const int shadowOnSurface; const int shadowPageSide; const int shadowTileBits
       |// gives: const int shadowTileLeast; const int shadowTileLevelBits; const int tent5Shadows
       |// `ShadowSampling.kind`, a `ShadowFilter`; another one is `Tent7`
       |const int hardwareShadows = ${ShadowFilter.Hardware.ordinal};
       |const int tent5Shadows = ${ShadowFilter.Tent5.ordinal};
       |const int penumbraShadows = ${ShadowFilter.Penumbra.ordinal};
       |// texels from a place to the farthest one that any filter reads
       |const float mostShadowReach = ${ShadowFilter.values.map(_.reach).max}.0;
       |// where in the `samplings` of a list that of common maps is, and after it that of maps of precise boxes
       |const int shadowOnSurface = ${ShadowSampling.onSurface};
       |const int shadowInAir = ${ShadowSampling.inAir};
       |// how many times as deep as wide a map of the sun is
       |const float sunDepthInWidths = ${SunMap.depthInWidths}.0;
       |// `LampMapRow.tile0` and the others: x and y by the least side, the level, the texture above them
       |const int shadowTileLeast = ${ShadowTile.leastSide};
       |const int shadowTileBits = ${ShadowTile.pageLevel};
       |const int shadowTileLevelBits = ${ShadowTile.levelBits};
       |const int shadowPageSide = ${ShadowTile.pageSide};
       |// `LampRow.picture`: the texture, the sampler above it
       |const int beamTextureBits = ${BeamPictures.texture.count};
       |// `LampRow.lens`: so many bits for each axis, the exponent above them, with so much added
       |const int lensAreaBits = ${PackedAreas.bits};
       |const float lensExponentsBelow = ${PackedAreas.exponentsBelow}.0;
       |// a cell of a grid: where its lamps are, and above that how many; so many or more are told before the first of them
       |const int lampPlaceBits = ${LampNumbers.placeBits};
       |const int longLampList = ${LampNumbers.longList};
       |""".stripMargin)
}
