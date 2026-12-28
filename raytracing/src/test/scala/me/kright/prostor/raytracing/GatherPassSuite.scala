package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.model.{Material, Model}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.scene.cull.VersionMade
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
  private def gathered(things: Int, room: Int, isBuilt: Int => Boolean)(using VulkanDevice): Seq[Array[Byte]] = {
    withScope { scope =>
      val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0)))
      val models = ArraySeq.fill(2)(scene.load(Model(TestShapes.sphere(rings = 3), Material("plain"))))
      for (i <- 0 until things) scene.add(models(i % 2), at(i, 0, 0))
      val gather = scope(new GatherPass(glsl))
      val instances = scope(new VulkanBuffer[VulkanStructureInstance]("test/instances", things))
      val bottoms = scope(new VulkanBuffer[VersionMade]("test/bottoms", 100))
      device.uploads.writeBytes(instances.all)(_.fill(untouched))
      device.uploads.write(bottoms.all)(version => VersionMade(GpuUntypedAddress(if (isBuilt(version)) 1L else 0L)))
      val ofInstances = scope(new VulkanReadback("test/instances", instances.all.bytes))
      device.queue.run("test/gather") { list =>
        val seen = scene.select(list, looking(Pga3dPoint(0, 0, 0), width = 64, height = 40))
        val kinds = list.write(seen.bucketCount + 1)(bucket => if (bucket == 0) 0 else RayThing.kindOf(seen.bucket(bucket), hasGlass = false))
        gather.record(list, seen, metres = 1000, kinds, bottoms, instances, room)
        list.read(instances.all, ofInstances)
      }

      ofInstances.await().toArray(ValueLayout.JAVA_BYTE).nn.grouped(instances.elementBytes).toSeq
    }
  }

  deviceTest("of more things than there is room for nothing is written behind the room") {
    val seen = gathered(things = 300, room = 40, isBuilt = _ => true)
    assert(seen.take(40).forall(_.exists(_ != untouched)) && seen.drop(40).forall(_.forall(_ == untouched)))
  }

  deviceTest("things without a structure leave no holes between the others") {
    val firstOfSecond = 3
    val seen = gathered(things = 100, room = 100, isBuilt = _ < firstOfSecond)
    assert(seen.map(_.exists(_ != 0)) == Seq.fill(50)(true) ++ Seq.fill(50)(false))
  }
}
