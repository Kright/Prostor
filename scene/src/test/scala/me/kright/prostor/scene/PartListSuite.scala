package me.kright.prostor.scene

import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.PartList

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class PartListSuite extends SceneTablesSuite {
  deviceTest("parts that come and go stay in the order in which they have come, and at most as many places are empty as parts there are") {
    withTables { tables =>
      val part = MeshPart(TestShapes.wall(1), Material("glass", transmission = 1))
      val root = tables.objects.add(tables.load(new Model(Node("root", Placement.id, ArraySeq.fill(300)(part), ArraySeq.empty), ArraySeq.empty)), TestParts.placements(new Random(1), 1))
      val list = new PartList
      val expected = ArrayBuffer[ScenePart]()
      val random = new Random(1)

      def parts: Seq[ScenePart | Null] = (0 until list.placeCount).map(list(_))

      for (round <- 0 until 20_000) {
        val part = root.parts(random.nextInt(root.parts.size))
        // grows, shrinks to nothing, grows again
        val isLeaving = random.nextInt(100) < (if (round / 3000 % 2 == 0) 30 else 90)
        val at = expected.indexWhere(_ eq part)
        if (at < 0 && !isLeaving) {
          list.add(part)
          expected += part
        } else if (at >= 0 && isLeaving) {
          list.remove(part)
          expected.remove(at)
        }
        if (round % 10 == 0) assert(parts.filter(_ != null).corresponds(expected)((a, b) => a eq b), s"round $round")
        assert(list.placeCount <= 2 * expected.size)
      }
    }
  }
}
