package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}

import me.kright.prostor.model.*
import me.kright.prostor.scene.{Scene, TestScenes}
import me.kright.prostor.vulkan.VulkanDevice

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** The town of `light/DESIGN.md`: a thousand posts of 8 m along streets 110 m apart, or as many such towns side by side as are asked for. */
object TestTown {
  /** metres; not where borders of cells might like it */
  val ground = 3.0

  def places(count: Int = 1000): ArraySeq[Pga3dPoint] = {
    val posts = for (street <- -4 until 5; i <- -28 to 29; isAlong <- Seq(true, false)) yield {
      val along = 25.0 * i + 6
      val across = street * 110.0 + (if (i % 2 == 0) 4.6 else -4.6)
      if (isAlong) Pga3dPoint(across, ground + 8, along) else Pga3dPoint(along, ground + 8, across)
    }
    val town = new Random(1).shuffle(posts).take(1000).to(ArraySeq)
    ArraySeq.tabulate(count)(i => town(i % 1000) + Pga3dVector(1500.0 * (i / 1000 % 4), 0, 1500.0 * (i / 4000)))
  }

  /** they shine down */
  def poses(count: Int = 1000): ArraySeq[Pga3dMotor] = {
    val down = TestNight.facing(Pga3dVector(0, -1, 0))
    places(count).map(place => Pga3dTranslator.addVector(place.toVectorUnsafe).geometric(down))
  }

  def volumes(beam: Beam, reach: Double = 30, count: Int = 1000): ArraySeq[LampVolume] = {
    val lamp = Lamp(beam, LampColor.white, reach)
    poses(count).map(LampVolume.of(lamp, _))
  }

  /** its ground and 800 houses */
  def build(scene: Scene)(using Arena, VulkanDevice): Unit = {
    val asphalt = Material("asphalt", baseColor = LinearColor(0.08, 0.08, 0.08), roughness = 0.85)
    val wall = Material("wall", baseColor = LinearColor(0.4, 0.35, 0.3), roughness = 0.8)
    scene.add(scene.load(Model(SolidMesh.box("ground", Pga3dAABB(Pga3dPoint(-3000, 0, -3000), Pga3dPoint(3000, ground, 3000))), asphalt)), Pga3dMotor.id)
    val random = new Random(1)
    val house = scene.load(Model(SolidMesh.box("house", Pga3dAABB(Pga3dPoint(-8, 0, -8), Pga3dPoint(8, 10, 8))), wall))
    scene.add(house, FlatArray.from(ArraySeq.fill(800) {
      TestScenes.at(random.between(-6, 6) * 110 + random.between(18, 92), ground, random.between(-6, 6) * 110 + random.between(18, 92))
    }))
  }
}
