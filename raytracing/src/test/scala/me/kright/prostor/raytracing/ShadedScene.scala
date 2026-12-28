package me.kright.prostor.raytracing

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.light.*
import me.kright.prostor.scene.*
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** A scene with rays and the shadows of its sun, whose maps are kept from frame to frame. */
final class ShadedScene(scope: CloseableScope, compiler: ShadercCompiler, environment: Environment, lods: LodRule[?], sizes: SceneSizes, width: Int, height: Int)(using device: VulkanDevice) {
  val scene: Scene = scope(new Scene(compiler, environment, HdrPicture.formats(), lods, ArraySeq.empty, sizes, lighting = LampLighting, reflections = RayReflections))
  scene.prepare(ShadowImage.formats)
  val rays: SceneRays = scope(new SceneRays(compiler, scene))
  private val culler = scope(new ShadowCuller(compiler))
  private val maps = scope(new SunMaps(scene))
  private val pictures = ArraySeq.tabulate(2)(i => scope(new HdrPicture(s"test/$i", width, height)))
  private val lamps = new FrameLamps

  /** a frame, and the same one with all its maps drawn anew */
  def frame(viewpoint: Viewpoint): (kept: HdrTestPixels, anew: HdrTestPixels) = {
    val fresh = new SunMaps(scene)
    try {
      device.queue.run("test/frame") { list =>
        val seen = scene.select(list, viewpoint)
        rays.follow(list, seen)
        for ((sun, picture) <- ArraySeq(maps, fresh).zip(pictures)) {
          val draws = culler.begin(list, seen)
          sun.plan(list, seen, draws)
          culler.cull(list, draws)
          sun.draw(list)
          sun.write(list, seen)
          lamps.write(list, viewpoint, count = 0, sun = sun)(_ => throw new IllegalStateException)
          val seenDraws = scene.prepass(list, seen, picture)
          scene.opaque(list, seenDraws, lamps)
          scene.blended(list, seenDraws, lamps)
          picture.resolve(list)
        }
      }.await()
      (kept = HdrTestPixels.of(pictures(0)), anew = HdrTestPixels.of(pictures(1)))
    } finally fresh.close()
  }
}
