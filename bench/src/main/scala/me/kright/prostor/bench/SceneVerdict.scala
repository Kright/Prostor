package me.kright.prostor.bench

import scala.collection.immutable.ArraySeq

/** what became of a scene
 *
 * @param why empty if all is as it was */
final case class SceneVerdict(scene: String, kind: SceneVerdictKind, why: String) derives CanEqual


object SceneVerdict {
  /** by the kind, and those of which the same is to be said together */
  def told(verdicts: ArraySeq[SceneVerdict]): ArraySeq[String] = {
    val alike = verdicts.filter(_.kind != SceneVerdictKind.Same).groupBy(verdict => (verdict.kind, verdict.why)).values.toSeq
    ArraySeq.from(alike.sortBy(same => (same.head.kind.ordinal, verdicts.indexOf(same.head))))
      .map(same => s"${same.map(_.scene).mkString(", ")}: ${same.head.kind.said}\n    ${same.head.why}")
  }

  /** in one line: how many of each kind */
  def summary(verdicts: ArraySeq[SceneVerdict]): String = {
    val others = SceneVerdictKind.values.filter(_ != SceneVerdictKind.Same).map(kind => (kind, verdicts.count(_.kind == kind))).filter((_, count) => count > 0)
    val same = verdicts.count(_.kind == SceneVerdictKind.Same)
    val all = if (others.isEmpty) s"all $same" else s"$same of ${verdicts.size}"
    (s"$all are as they were, bit for bit" +: others.map((kind, count) => s"$count ${kind.counted}")).mkString("; ")
  }
}
