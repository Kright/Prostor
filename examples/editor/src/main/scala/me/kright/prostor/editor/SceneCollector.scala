package me.kright.prostor.editor

import me.kright.prostor.loading.LoopWorks
import me.kright.prostor.model.ModelException

import java.io.IOException
import java.nio.file.{Files, Path}
import java.util.concurrent.{CancellationException, Executor}
import scala.collection.immutable.ArraySeq

/** Copies a scene with all its files into a folder that can be given away, beside the loop and one at a time: finds the files, asks if the folder is not empty, copies. What is open is not changed.
 *
 * @param executor finds the files, for which a reader of a program may read gigabytes, and copies them
 * @param tell     why nothing was begun; how one goes on and ends is told by [[CollectWindow]] */
private[editor] final class SceneCollector(menu: ChoiceMenu, files: FileWindow, kinds: ModelKinds, executor: Executor, tell: String => Unit) extends AutoCloseable {
  private val works = new LoopWorks(executor)
  private var going: CollectStep | Null = null
  private var ended = ""
  private var isBad = false
  private var count = 0

  def isGoingOn: Boolean = going != null

  /** null if there is nothing against another one */
  def whyNotNow: String | Null = if (isGoingOn) "a scene is being collected: wait for its end, or stop it" else null

  /** how far the finding or the copying is, from 0 to 1 */
  def share: Double = {
    val now = going
    if (now == null) 1 else now.share
  }

  /** for people: what is done, or how the last one has ended; empty if there was none */
  def text: String = {
    val now = going
    if (now == null) ended else s"${now.name}: ${now.doing}"
  }

  /** the last one is not there: an error, or it was stopped */
  def hasFailed: Boolean = isBad

  /** how many have ended, well or not */
  def endings: Int = count

  /** asks for the folder */
  def ask(scene: EditedScene): Unit = askIn(scene, SceneCollector.around(scene))

  /** The scene as it is now, unsaved changes too; into a folder that is not empty after a question.
   *
   * @param folder whole and normal; it is made if it is not there
   * @return why it cannot be begun, for people */
  def collect(scene: EditedScene, folder: Path): String | Null = {
    val (now, file) = (whyNotNow, folder.resolve(SceneCollector.fileOf(scene)))
    if (now != null) now
    else if (SceneCollector.isOpen(scene, file)) s"the scene that is open is in $folder itself: choose another folder"
    else {
      begin(new FindingFiles(works, kinds, scene, file))
      null
    }
  }

  /** soon there is nothing of it left, unless it is whole by then */
  def stop(): Unit = {
    val now = going
    if (now != null) now.stop()
  }

  /** once a turn
   *
   * @param isFree a menu may be opened: nothing else is under way */
  def follow(isFree: Boolean): Unit = {
    works.update()
    going match {
      case found: FindingFiles if found.isStopped => endStopped(found)
      case found: FindingFiles if found.work.isDone && (isFree || !found.hasQuestion) =>
        going = null
        if (found.hasQuestion) askAbout(found) else begin(new Copying(works, found.files, found.file))
      case copied: Copying if copied.work.isDone => end(s"${copied.name} is collected: ${FileNames.sizeText(copied.files.bytes)} in ${copied.file.getParent}")
      case _ => ()
    }
  }

  /** what is half there is taken away */
  override def close(): Unit = works.close()

  private def askIn(scene: EditedScene, folder: Path): Unit = files.askForFolder("Collect into a folder", "Collect", folder, SceneCollector.freeName(folder, scene))(collect(scene, _))

  private def askAbout(found: FindingFiles): Unit = {
    val (scene, folder, taken) = (found.scene, found.file.getParent.nn, found.taken)
    val inIt = SceneCollector.freeName(folder, scene)
    // an agent may begin one while this is asked
    def copyTo(file: Path): Unit = if (isGoingOn) tell(whyNotNow.nn) else begin(new Copying(works, found.files, file))

    menu.open(s"${FileNames.nameOf(folder)} is not empty:", ArraySeq(
      MenuChoice("Make a folder in it", hint = inIt)(copyTo(folder.resolve(inIt).resolve(found.name))),
      if (taken.isEmpty) MenuChoice("Put it among what is there", hint = "nothing is written over")(copyTo(found.file))
      else MenuChoice(s"Write over ${taken.size} of its files", hint = s"${FileNames.shortened(Path.of(taken.last), SceneCollector.mostLetters)}${if (taken.size == 1) "" else " and others"}")(copyTo(found.file)),
      MenuChoice("Choose another folder")(askIn(scene, folder))))
  }

  private def begin(next: CollectStep): Unit = {
    going = next
    next.work.onFailure {
      case _: CancellationException => endStopped(next)
      case why: (IOException | ModelException) => endBroken(next, why.getMessage)
      case why => endBroken(next, why.toString)
    }
  }

  private def endStopped(step: CollectStep): Unit = end(s"${step.name} is not collected: it was stopped, and nothing of it is left in ${step.file.getParent}", isWrong = true)

  private def endBroken(step: CollectStep, why: String | Null): Unit = end(s"${step.name} is not collected: $why", isWrong = true)

  private def end(text: String, isWrong: Boolean = false): Unit = {
    going = null
    ended = text
    isBad = isWrong
    count += 1
  }
}


private[editor] object SceneCollector {
  /** letters of a file in the question */
  private inline val mostLetters = 24

  /** The folder that has that of the scene: in it one has a copy beside the first, and what is offered to a scene, the models below its folder, does not come twice. */
  def around(scene: EditedScene): Path = {
    val folder = scene.layout.folder
    val parent = folder.getParent
    if (parent == null) folder else parent
  }

  private def fileOf(scene: EditedScene): String = if (scene.file == null) "scene.jsonl" else scene.name

  /** by the name of the scene, one that nothing has in `folder` yet */
  private def freeName(folder: Path, scene: EditedScene): String = {
    val name = fileOf(scene).stripSuffix(FileNames.scene)
    (Iterator(name) ++ Iterator.from(2).map(number => s"$name-$number")).find(name => !Files.exists(folder.resolve(name))).get
  }

  private def isOpen(scene: EditedScene, file: Path): Boolean = {
    val own = scene.file
    own != null && (file.equals(own) || Files.exists(file) && Files.exists(own) && Files.isSameFile(file, own))
  }
}
