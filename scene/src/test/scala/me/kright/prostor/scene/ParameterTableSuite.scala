package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.{MapRole, Material, MaterialSlot, MaterialState, Model, Placement, SlotMap}
import me.kright.prostor.scene.gpu.{GrowingBuffer, SceneTables}
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.struct.SampledTexture
import me.kright.prostor.vulkan.{VulkanBuffer, VulkanDevice, VulkanFormat}
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class ParameterTableSuite extends MaterialSuite {
  private val types = ArraySeq(TestTypes.tinted, TestTypes.swinging)

  private def withTypes[T](body: SceneTables => T)(using VulkanDevice): T = withScope(scope => body(scope(new SceneTables(glsl, small, types))))

  private def tints(tables: SceneTables, first: Int, count: Int)(using VulkanDevice): ArraySeq[Tint] = {
    tables.materials.parameters(0).values match {
      case values: GrowingBuffer[VulkanBuffer[Tint]] @unchecked => records(values, first, count)
    }
  }

  private def textureCount(using VulkanDevice): Int = device.lifetimes.live.count(_.label.startsWith("textures/"))

  deviceTest("each material has the parameters of its slot; a change of one reaches it alone; its numbers and maps go with the model") {
    withTypes { tables =>
      val map = TestShapes.plain("map", 1, 2, 3)
      val mesh = TestShapes.wall(1)
      val models = ArraySeq.tabulate(5)(i => tables.load(Model(mesh, Material(s"tint $i", slot = TestTypes.tintedSlot(i, 0, 0.5, map)))))
      update(tables)
      val entries = models.zipWithIndex.map((model, i) => model.parameters(s"tint $i", TestTypes.tinted))
      assert(tints(tables, 0, 5).map(_.red) == ArraySeq(0f, 1f, 2f, 3f, 4f) && entries.map(_.number) == ArraySeq(0, 1, 2, 3, 4))
      requireTexture(SampledTexture.textureOf(entries(0).value.map), map, VulkanFormat.Rgba8)
      assert(textureCount == 1)

      val table = entries(2).table
      table.change(entries(2), entries(2).value.copy(red = 7))
      update(tables)
      assert(tints(tables, 0, 5).map(_.red) == ArraySeq(0f, 1f, 7f, 3f, 4f) && entries(2).value.red == 7)

      table.change(entries(1), entries(1).value.copy(red = 9))
      models(1).close()
      for (_ <- 0 until 2) device.queue.run("test/empty")(tables.update(_)).await()
      assert(intercept[IllegalStateException](table.change(entries(1), entries(1).value)).getMessage ==
        "the parameters of the material 'tint 1' are changed, and its model is closed")
      val next = tables.load(Model(mesh, Material("next", slot = TestTypes.tintedSlot(6, 0, 0, map))))
      update(tables)
      assert(next.parameters("next", TestTypes.tinted).number == 1 && tints(tables, 1, 1).head.red == 6)

      (models :+ next).foreach(_.close())
      for (_ <- 0 until 2) device.queue.run("test/empty")(tables.update(_)).await()
      assert(table.numbers.taken == 0 && textureCount == 0)
    }
  }

  deviceTest("a slot that lacks what its type asks for, and parameters asked for by a wrong name or type, are refused with what there is") {
    withTypes { tables =>
      val map = SlotMap(TestShapes.plain("map", 1, 2, 3), MapRole.Data)

      def refusal(numbers: Map[String, Double], maps: Map[String, SlotMap]): String = {
        intercept[IllegalArgumentException](tables.materials.add(Material("road", slot = MaterialSlot("tinted", numbers, maps)))).getMessage.nn
      }

      assert(refusal(Map("red" -> 1), Map("map" -> map)) == "material 'road': its slot lacks what the material type 'tinted' asks for: key not found: green")
      assert(refusal(Map("red" -> 1, "green" -> 1, "blue" -> 1), Map("dirt" -> map)) ==
        "material 'road': its slot lacks what the material type 'tinted' asks for: no map 'map', there are: dirt")
      assert(tables.materials.numbers.taken == 0 && tables.materials.parameters(0).numbers.taken == 0 && textureCount == 0)

      val model = tables.load(Model(TestShapes.wall(1), Material("flag", slot = TestTypes.swingingSlot(1))))
      assert(intercept[IllegalArgumentException](model.parameters("flag", TestTypes.tinted)).getMessage ==
        "material 'flag' is drawn by the material type 'swinging', not by the material type 'tinted'")
      assert(intercept[java.util.NoSuchElementException](model.material("flags")).getMessage ==
        "no material of the model 'wall' is called 'flags', there are flag")
      val flag = model.material("flag")
      assert(intercept[IllegalArgumentException](tables.materials.change(flag, Material("flag"))).getMessage ==
        "material 'flag': its slot is changed: a material keeps its type, and the parameters of that are changed by themselves, see `SceneModel.parameters`")
    }
  }
}
