package me.kright.prostor.bench

import org.scalatest.funsuite.AnyFunSuiteLike

import scala.collection.immutable.ArraySeq

class FrameFactsSuite extends AnyFunSuiteLike {
  private val before = FrameFacts(ArraySeq("triangles" -> "12", "pass a" -> "draws 1", "pass b" -> ""))

  test("they are the same as text and back") {
    assert(FrameFacts.parse(before.text.linesIterator.toSeq) == before)
    assert(SceneShot.parse(SceneShot("abc", before).text) == SceneShot("abc", before))
  }

  test("what is new, another and gone is told") {
    val after = FrameFacts(ArraySeq("triangles" -> "13", "pass a" -> "draws 1", "pass c" -> "dispatches 1"))
    assert(after.changesSince(before) == ArraySeq("triangles: 13, before 12", "pass c: new, dispatches 1", "pass b: gone, it was "))
    assert(before.changesSince(before).isEmpty)
  }

  test("of memory the difference is told") {
    def memory(bytes: Long): FrameFacts = FrameFacts(ArraySeq(FrameFacts.memory -> s"$bytes bytes"))
    assert(memory(1000).changesSince(memory(1500)) == ArraySeq("memory: -500 bytes"))
    assert(memory(1500).changesSince(memory(1000)) == ArraySeq("memory: +500 bytes"))
  }

  test("scenes of which the same is to be said are told together, after those whose pictures are others") {
    val told = SceneVerdict.told(ArraySeq(
      SceneVerdict("a", SceneVerdictKind.Counted, "more"),
      SceneVerdict("b", SceneVerdictKind.Same, ""),
      SceneVerdict("c", SceneVerdictKind.Counted, "more"),
      SceneVerdict("d", SceneVerdictKind.Changed, "red")))
    assert(told == ArraySeq("d: CHANGED\n    red", "a, c: the same picture, other numbers\n    more"))
  }

  test("the last line has the number of each kind, those that failed apart from those that changed") {
    val kinds = ArraySeq(SceneVerdictKind.Changed, SceneVerdictKind.Same, SceneVerdictKind.Failed, SceneVerdictKind.New, SceneVerdictKind.Failed)
    def summary(kinds: ArraySeq[SceneVerdictKind]): String = SceneVerdict.summary(kinds.map(SceneVerdict("a", _, "")))
    assert(summary(kinds) == "1 of 5 are as they were, bit for bit; 2 failed; 1 changed; 1 new")
    assert(summary(ArraySeq(SceneVerdictKind.Same, SceneVerdictKind.Same)) == "all 2 are as they were, bit for bit")
  }
}
