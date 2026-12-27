package me.kright.prostor.bench

import scala.collection.immutable.ArraySeq

/** the times of a scene by two trees, or by one
 *
 * @param facts of the tree that is asked about
 * @param after its turns
 * @param before turns of the other, empty without one
 * @param factsBefore of the other */
final class SceneTimes(val scene: BenchScene, facts: FrameFacts, after: ArraySeq[PaceTurn], before: ArraySeq[PaceTurn], val mhz: Double, factsBefore: FrameFacts | Null = null) {
  /** in the order of the frame, the whole of it first */
  val paths: ArraySeq[String] = pathsOf(after)

  /** of the frame; of a pass that some frames have not, over those that have it */
  def ms(of: PaceRow => Double, path: String = PaceRow.frame): Double = TimeChange.median(after.flatMap(_.rows.filter(_.path == path)).map(of)) / 1e6

  def triangles: String = facts.triangles

  /** null without another tree */
  def trianglesBefore: String | Null = if (factsBefore == null) null else factsBefore.triangles

  /** whether the other has drawn more or fewer */
  def hasOtherTriangles: Boolean = factsBefore != null && factsBefore.triangles != triangles

  /** null for a pass that the other tree has not, or some turn */
  def gpu(path: String): TimeChange | Null = change(path, _.gpuNs)

  def cpu(path: String): TimeChange | Null = change(path, _.cpuNs)

  /** @return the changes worth a word, by what they are of */
  def seen: ArraySeq[SeenChange] = {
    if (before.isEmpty) return ArraySeq.empty
    val ofGpu = paths.flatMap(path => seen(s"GPU $path", gpu(path), TimeLimit.gpu))
    ofGpu ++ seen(s"CPU ${PaceRow.frame}", cpu(PaceRow.frame), TimeLimit.cpu)
  }

  /** passes of one tree only: they are seen in the frame */
  def others: ArraySeq[String] = if (before.isEmpty) ArraySeq.empty else {
    val was = pathsOf(before)
    paths.diff(was).map(path => f"$path is new, ${ms(_.gpuNs, path)}%.3f ms") ++ was.diff(paths).map(path => s"$path is gone")
  }

  private def seen(what: String, change: TimeChange | Null, over: ArraySeq[TimeLimit]): ArraySeq[SeenChange] =
    if (change == null || !change.isSeen(over)) ArraySeq.empty else ArraySeq(SeenChange(what, change))

  private def pathsOf(turns: ArraySeq[PaceTurn]): ArraySeq[String] = turns.flatMap(_.rows.map(_.path)).distinct

  private def change(path: String, of: PaceRow => Double): TimeChange | Null =
    if (before.isEmpty || before.exists(_.get(path) == null) || after.exists(_.get(path) == null)) null
    else TimeChange.of(before.map(turn => of(turn.get(path).nn)), after.map(turn => of(turn.get(path).nn)))
}
