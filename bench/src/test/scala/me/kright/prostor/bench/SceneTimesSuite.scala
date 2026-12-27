package me.kright.prostor.bench

import org.scalatest.funsuite.AnyFunSuiteLike

import scala.collection.immutable.ArraySeq

class SceneTimesSuite extends AnyFunSuiteLike {
  private val scene = BenchScenes.all.head
  private val facts = FrameFacts(ArraySeq.empty)

  /** @param ofMap ns, null in a turn that has not drawn it */
  private def turn(ofFrame: Double, ofMap: Double | Null): PaceTurn = {
    val frame = PaceRow(PaceRow.frame, ofFrame, cpuNs = 1e6)
    PaceTurn(if (ofMap == null) ArraySeq(frame) else ArraySeq(frame, PaceRow("map", ofMap, cpuNs = 1e3)))
  }

  test("a pass that some turns have not is timed over the others, and not compared") {
    val after = ArraySeq(turn(3e6, null), turn(3e6, 1e6), turn(3e6, 1e6), turn(3e6, 1e6))
    val before = ArraySeq.fill(4)(turn(2e6, 1e6))
    val times = new SceneTimes(scene, facts, after, before, mhz = 1000)
    assert(times.paths == ArraySeq(PaceRow.frame, "map") && times.ms(_.gpuNs, "map") == 1)
    assert(times.gpu("map") == null && times.others.isEmpty)
    assert(times.seen.map(_.what) == ArraySeq(s"GPU ${PaceRow.frame}"))
  }

  test("a pass of one tree alone is told as new or gone") {
    val (without, having) = (ArraySeq.fill(4)(turn(2e6, null)), ArraySeq(turn(2e6, null), turn(2e6, 1e6), turn(2e6, null), turn(2e6, 1e6)))
    assert(new SceneTimes(scene, facts, having, without, mhz = 1000).others == ArraySeq(f"map is new, ${1.0}%.3f ms"))
    assert(new SceneTimes(scene, facts, without, having, mhz = 1000).others == ArraySeq("map is gone"))
  }

  test("each scene with meshlets has one without, is drawn only by its name, and by the name of the other in a comparison") {
    val cut = BenchScenes.withMeshlets(Nil)
    assert(cut.size == 10 && cut.forall(scene => scene.hasMeshlets && !scene.isTimed && !scene.isUsual && scene.settings.cullsMeshlets))
    for (scene <- cut) {
      val plain = BenchScenes.withoutMeshlets(scene)
      assert(!plain.hasMeshlets && (BenchScenes.withMeshlets(Seq(plain.name)).head eq scene) && (plain.open eq scene.open))
    }
    assert(intercept[IllegalArgumentException](BenchScenes.withMeshlets(Seq("street-bare"))).getMessage.nn.contains("no scene street-bare-meshlets"))
  }

  test("as many triangles as the other are told from more or fewer") {
    def times(before: FrameFacts | Null): SceneTimes =
      new SceneTimes(scene, FrameFacts(ArraySeq("triangles" -> "12")), ArraySeq(turn(1e6, null)), ArraySeq(turn(1e6, null)), mhz = 1000, before)

    assert(times(FrameFacts(ArraySeq("triangles" -> "13"))).hasOtherTriangles && !times(FrameFacts(ArraySeq("triangles" -> "12"))).hasOtherTriangles && !times(null).hasOtherTriangles)
  }
}
