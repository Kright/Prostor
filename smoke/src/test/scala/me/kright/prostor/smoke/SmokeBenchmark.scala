package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The times of the passes of smoke on the GPU, ms, medians of 50: tools/deck run smoke me.kright.prostor.smoke.smokeBenchmark 1 0.0085 48 --headless
 *
 * @param displays one of 1280 x 800, or three of 2560 x 1440 */
@main def smokeBenchmark(displays: Int, texel: Double, slices: Int, options: String*): Unit = {
  val scope = new CloseableScope
  try {
    val instance = scope(new VulkanInstance("smoke", VulkanValidation.Off))
    given device: VulkanDevice = scope(new VulkanDevice(instance))
    val compiler = scope(new ShadercCompiler)
    println(s"${device.physical.name}, $displays displays, a texel of $texel, $slices slices")

    val scenes = ArraySeq[(String, Int, Double, Pga3dPoint)](
      ("a car after 20 s, seen from 25 m", 1, 45, Pga3dPoint(0, 2, -25)),
      ("two cars, the eye in their smoke", 2, 45, Pga3dPoint(9, 1.2, -9)),
      ("four burnouts around the eye", 0, 45, Pga3dPoint(0, 1.2, 0)))
    for ((name, cars, amount, eye) <- scenes) {
      val motion = new SmokeMotion(4096)
      val drifts = Array.tabulate(cars)(i => new TestDrift(motion, radius = 12 + 5 * i, amount = amount))
      val tyres = if (cars > 0) ArraySeq.empty[SmokeSource] else ArraySeq.fill(8)(motion.source(SmokeKind.tyre))
      for (_ <- 0 until 1200) {
        drifts.foreach(_.tell(1.0 / 60))
        for ((tyre, i) <- tyres.zipWithIndex) {
          val angle = Math.PI / 2 * (i / 2) + 0.15 * (i % 2)
          tyre.emit(Pga3dPoint(5 * Math.cos(angle), 0.05, 5 * Math.sin(angle)), Pga3dVector(-3 * Math.cos(angle), 0.3, -3 * Math.sin(angle)), amount)
        }
        motion.advance(1.0 / 60)
      }
      val below = new PlainEnvironment(Radiance(4000, 5000, 7000), Radiance(2000, 2000, 1800), DirectionalLight(Pga3dVector(0.5, 0.6, 0.4).normalizedByNorm, Illuminance(80_000, 76_000, 70_000)))
      val environment = scope(new SmokeEnvironment(motion, below, lamps = null, compiler))
      environment.settings = SmokeSettings(texel = texel, slices = slices)
      val viewpoint = if (displays == 1) TestSmoke.display(eye) else TestCameras.cockpit(Pga3dTranslator.addVector(eye - Pga3dPoint(0, 0, 0)).toMotor, 2560, 1440)
      val names = ArraySeq("smoke/density", "smoke/light", "smoke/ways", "smoke/columns")
      // sixteen on the way at once: a card that waits between two of them lowers its clock
      val rounds = for (_ <- 0 until 250) yield {
        val lists = ArraySeq.fill(16)(device.queue.record("bench")(list => environment.write(list, viewpoint)))
        lists.map(list => device.queue.submit(list)).foreach(_.await())
        device.queue.flush()
        val record = lists.last.record
        names.map(name => (0 until record.rowCount).filter(i => record.labelOf(i) == name).map(i => record.gpuNsOf(i) / 1e6).sum)
      }
      val warm = rounds.drop(200)
      val medians = names.indices.map(i => warm.map(_(i)).sorted.apply(25))
      println(s"  $name, ${motion.size} puffs: " + names.zip(medians).map((name, ms) => f"${name.stripPrefix("smoke/")} $ms%.2f").mkString(", ") + f", all ${medians.sum}%.2f")
    }
  } finally scope.close()
}
