package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.model.{Material, Model}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq

class GatherPassSuite extends SceneSuite, VulkanRays {
  private val untouched: Byte = 0x5a

  /** by two meshes in turn
   *
   * @param isBuilt whether a version has a structure, by its number */
  private def gathered(things: Int, room: Int, isBuilt: Int => Boolean)(using VulkanDevice): (things: Int, instances: Seq[Array[Byte]]) = {
    withScope { scope =>
      val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0)))
      val models = ArraySeq.fill(2)(scene.load(Model(TestShapes.sphere(rings = 3), Material("plain"))))
      for (i <- 0 until things) scene.add(models(i % 2), at(i, 0, 0))
      val gather = scope(new GatherPass(glsl))
      val answer = scope(new VulkanBuffer[Int]("test/answer", RayAnswer.words))
      val instances = scope(new VulkanBuffer[VulkanStructureInstance]("test/instances", things))
      val bottoms = scope(new VulkanBuffer[RayBottomRow]("test/bottoms", 100))
      val stamps = scope(new VulkanBuffer[Int]("test/stamps", 100))
      device.uploads.writeBytes(instances.all)(_.fill(untouched))
      device.uploads.write(bottoms.all)(version => RayBottomRow(GpuUntypedAddress(if (isBuilt(version)) 1L else 0L)))
      device.uploads.writeBytes(stamps.all)(_.fill(0))
      val (ofAnswer, ofInstances) = (scope(new VulkanReadback("test/answer", answer.all.bytes)), scope(new VulkanReadback("test/instances", instances.all.bytes)))
      device.queue.run("test/gather") { list =>
        val seen = scene.select(list, looking(Pga3dPoint(0, 0, 0), width = 64, height = 40))
        gather.record(list, seen, metres = 1000, hasGlass = false, bottoms, stamps, answer, instances, room, time = 1)
        list.read(answer.all, ofAnswer)
        list.read(instances.all, ofInstances)
      }

      (things = RayAnswer.things(ofAnswer.await()), instances = ofInstances.await().toArray(ValueLayout.JAVA_BYTE).nn.grouped(instances.elementBytes).toSeq)
    }
  }

  deviceTest("things that there is no room for are counted, and what lies behind the room stays as it was") {
    val seen = gathered(things = 300, room = 40, isBuilt = _ => true)
    assert(seen.things == 300)
    assert(seen.instances.take(40).forall(_.exists(_ != untouched)) && seen.instances.drop(40).forall(_.forall(_ == untouched)))
  }

  deviceTest("things without a structure are counted and leave no holes between the others") {
    val firstOfSecond = 3
    val seen = gathered(things = 100, room = 100, isBuilt = _ < firstOfSecond)
    assert(seen.things == 100)
    assert(seen.instances.map(_.exists(_ != 0)) == Seq.fill(50)(true) ++ Seq.fill(50)(false))
  }
}
