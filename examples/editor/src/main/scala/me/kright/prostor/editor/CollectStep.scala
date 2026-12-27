package me.kright.prostor.editor

import me.kright.prostor.loading.{LoopWork, LoopWorks}
import me.kright.prostor.scenefile.CollectedLayout

import java.nio.file.{Files, Path}
import java.util.concurrent.CancellationException
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What a [[SceneCollector]] is at, beside the loop.
 *
 * @param file that the scene has in the other folder */
private sealed abstract class CollectStep(val file: Path) {
  def work: LoopWork[?]

  /** for people */
  def doing: String

  def stop(): Unit

  def name: String = FileNames.nameOf(file)

  def share: Double = work.progress.done.toDouble / Math.max(work.progress.total, 1)
}


private object CollectStep {
  given CanEqual[CollectStep | Null, Null] = CanEqual.derived
}


/** Which files the scene is made of, and what is in the folder already. Nothing is written yet. */
private final class FindingFiles(works: LoopWorks, kinds: ModelKinds, val scene: EditedScene, file: Path) extends CollectStep(file) {
  /** the scene may be changed meanwhile */
  private val layout = scene.layout
  private var isGivenUp = false

  override val work: LoopWork[(files: CollectedLayout, taken: ArraySeq[String], isEmpty: Boolean)] = works.begin(name) { progress =>
    val models = layout.models.size
    var done = 0
    val files = CollectedLayout.of(layout) { model =>
      progress(done, models)
      done += 1
      kinds.filesOf(model)
    }
    val folder = file.getParent.nn
    (files = files, taken = files.taken(file), isEmpty = !Files.exists(folder) || Using.resource(Files.list(folder))(_.findFirst.isEmpty))
  }

  /** once the work is done, as those below */
  def files: CollectedLayout = work.result.nn.files

  /** the ways of files that would be written over */
  def taken: ArraySeq[String] = work.result.nn.taken

  /** the folder has something in it */
  def hasQuestion: Boolean = !work.result.nn.isEmpty

  override def doing: String = if (work.isDone) "its folder is not empty, you are asked about it when your hand is free" else "its files are looked for"

  def isStopped: Boolean = isGivenUp

  /** a reader that is at it may take its time, nobody waits for it */
  override def stop(): Unit = {
    isGivenUp = true
    work.close()
  }
}


private final class Copying(works: LoopWorks, val files: CollectedLayout, file: Path) extends CollectStep(file) {
  @volatile private var isStopped = false

  override val work: LoopWork[Unit] = works.begin(name) { progress =>
    files.write(file, done => {
      if (isStopped) throw new CancellationException
      progress((Copying.parts * done / Math.max(files.bytes, 1)).toInt, Copying.parts)
    })
  }

  override def doing: String = s"${FileNames.sizeText((files.bytes * share).toLong)} of ${FileNames.sizeText(files.bytes)}"

  override def stop(): Unit = isStopped = true
}


private object Copying {
  private inline val parts = 10_000
}
