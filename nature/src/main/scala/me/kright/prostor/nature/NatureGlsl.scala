package me.kright.prostor.nature

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.nature.ground.{PlotRim, RoadPaint, WindowLevel, WindowReaches}
import me.kright.prostor.nature.plant.CrownMap
import me.kright.prostor.scene.SceneGlsl
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** Functions for a `MaterialType` of your own, among its `uses`. */
object NatureGlsl {
  /** `heightAt(view, p)`, `normalAt`, `fromRoad`, `coverAt` of the land, as it is drawn: `view` is a [[GroundWindows.address]] in the parameters, `p` x and z in the world */
  val ground: GlslPiece = new GlslPiece("nature_ground", ArraySeq(GpuStruct[GroundView]),
    s"""const int groundLevels = ${WindowLevel.count};
       |const int groundSide = ${WindowLevel.side};
       |const float groundFinest = ${WindowLevel.finest};
       |const float groundReach = ${WindowReaches.nominal(0)};
       |const float groundSlides = ${WindowReaches.slides};
       |const float groundSlid = ${WindowReaches.slid};
       |const float plotGap = ${PlotRim.gap};
       |const float crownTexel = ${CrownMap.texel};
       |const float crownSide = ${CrownMap.side}.0;
       |""".stripMargin + GlslPiece.resource(getClass, "ground.glsl"), SceneGlsl.push, SceneGlsl.sampling)

  /** `skyUnderCrowns(view, p, height)`: 0 to 1 for the `occlusion` of what stands in a wood; `view` and `p` as for [[ground]], `height` over the sea */
  val underCrowns: GlslPiece = new GlslPiece("nature_under_crowns", ArraySeq.empty, GlslPiece.resource(getClass, "under_crowns.glsl"), ground)

  /** `windAt(view, p)`: metres a second along x and z, with gusts; `view` is a [[Wind.address]] in the parameters, `view.at[0].seconds` the time for what sways */
  val wind: GlslPiece = new GlslPiece("nature_wind", ArraySeq(GpuStruct[WindView]), s"const float windPeriod = ${Wind.period}.0;\n" + GlslPiece.resource(getClass, "wind.glsl"))

  /** which kind of ground lies where, and its mean colours: of the ground and of what goes over into it */
  private[nature] val kinds: GlslPiece = new GlslPiece("nature_kinds", ArraySeq.empty, GlslPiece.resource(getClass, "kinds.glsl"), SceneGlsl.sampling)

  /** how a picture of the ground is read near and far, and where it is wet */
  private[nature] val pictures: GlslPiece = new GlslPiece("nature_pictures", ArraySeq.empty, GlslPiece.resource(getClass, "pictures.glsl"), SceneGlsl.sampling)

  /** the look of asphalt, of the ground and of the decks of bridges */
  private[nature] val asphalt: GlslPiece = new GlslPiece("nature_asphalt", ArraySeq.empty, GlslPiece.resource(getClass, "asphalt.glsl"), kinds)

  /** `groundSurface(at, row, paint)`: the look of the land at a place for a mesh of your own, as a [[Plot]] has at its border, `paint` being the `at[0]` of a [[Ground.paint]] in the parameters;
   * `groundMixed(land, own, share)`, from it to a look of yours */
  val paint: GlslPiece = new GlslPiece("nature_paint", ArraySeq(GpuStruct[GroundPaint]),
    s"""const int roadRuts = ${RoadPaint.Ruts.code};
       |const int roadAsphalt = ${RoadPaint.Asphalt.code};
       |const int roadLined = ${RoadPaint.LinedAsphalt.code};
       |const float roadRut = ${RoadLine.rut};
       |""".stripMargin + GlslPiece.resource(getClass, "ground_paint.glsl"), SceneGlsl.surface, ground, kinds, pictures, asphalt)
}
