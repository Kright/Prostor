package me.kright.prostor.bench

import me.kright.prostor.engine.*
import me.kright.prostor.view.{ClearNoon, Environment}
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.scene.{MaterialType, SceneLimits}

import scala.collection.immutable.ArraySeq

/** A program without a window whose picture is the same each time, and the cost of whose frame is known.
 *
 * @param shows    what no other scene does
 * @param displays side by side in the picture
 * @param frames   how many are drawn before the one that is kept: in the dark an eye sees the light from the third on
 * @param sceneLimits for a world that comes and goes, the same on any card; it has the cache of [[BenchModels]] too. Null for none
 * @param hasRays  whether what is marked mirrors the world by rays
 * @param hasMeshlets whether its meshes are cut into pieces, see [[withMeshlets]]
 * @param isTimed  measured when no scene is named
 * @param isUsual  drawn when no scene is named
 * @param open     puts things into the app and returns what each frame does between `nextFrame` and `draw`: moves them, and looks */
final class BenchScene(val name: String,
                       val shows: String,
                       val width: Int = 960,
                       val height: Int = 600,
                       val displays: Int = 1,
                       val frames: Int = 8,
                       val settings: AppSettings = AppSettings(),
                       val types: ArraySeq[MaterialType[?]] = ArraySeq.empty,
                       val shaders: ArraySeq[GlslReplacement] = ArraySeq.empty,
                       val sceneLimits: SceneLimits | Null = null,
                       val hasRays: Boolean = false,
                       val hasMeshlets: Boolean = false,
                       val isTimed: Boolean = false,
                       val isUsual: Boolean = true,
                       val environment: BenchModels => Environment = _ => ClearNoon())
                      (val open: (ProstorApp, BenchModels) => () => BenchView) {
  /** The same of meshes that are cut into pieces, drawn only when it is named.
   *
   * @param areCulled false: all pieces are drawn */
  def withMeshlets(areCulled: Boolean = true): BenchScene =
    new BenchScene(BenchScene.withMeshlets(name), s"$shows; of meshes in pieces", width, height, displays, frames, settings.copy(cullsMeshlets = areCulled), types, shaders, sceneLimits, hasRays,
      hasMeshlets = true, isTimed = false, isUsual = false, environment)(open)

  override def toString: String = name
}


object BenchScene {
  /** the name of the scene that has them */
  def withMeshlets(name: String): String = s"$name-meshlets"
}
