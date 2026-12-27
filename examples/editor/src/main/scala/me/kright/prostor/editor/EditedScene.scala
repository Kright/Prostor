package me.kright.prostor.editor

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.layout.StandingLayout
import me.kright.prostor.importer.cache.FileStamp
import me.kright.prostor.scenefile.*
import me.kright.prostor.model.{LinearColor, ModelException, Placement, SolidShape}

import java.io.IOException
import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** A scene that is changed: its file, the steps of undo, and the things as they stand.
 *
 * @param start   what is in the file
 * @param itsFile whole and normal; null for a new scene that nobody has saved yet
 * @param tell    for people: what another program has done to the files */
private[editor] final class EditedScene(app: ProstorApp, start: Layout, itsFile: Path | Null, tell: String => Unit) extends AutoCloseable {
  /** after each change of what stands, a preview too */
  var onShow: () => Unit = () => ()
  private var place = itsFile
  private var history = new EditHistory(start)
  /** what is in the file, or would be of no loss */
  private var saved = history.layout
  private var stamp = stampNow
  private var untilLook = 0.0
  val standing: StandingLayout = app.stand(layout).onFailure((model, why) => tell(s"$model: ${why.getMessage}"))

  /** whole and normal; null while it has none */
  def file: Path | Null = place

  /** for people: of its file, without the folder */
  def name: String = {
    val file = place
    if (file == null) "a new scene" else FileNames.nameOf(file)
  }

  /** of the last step: without what is under way */
  def layout: Layout = history.layout

  def hasChanges: Boolean = !(layout eq saved)

  /** whether another program has written the file since it was read or saved here */
  def isOverwritten: Boolean = {
    val now = stampNow
    now.isDefined && now != stamp
  }

  /** a step of undo
   *
   * @param step its name: "move post" */
  def put(next: Layout, step: String): Unit = {
    history.put(next, step)
    preview(layout)
  }

  /** Seen, and no step yet: something that is under way. `preview(layout)` takes it back. */
  def preview(next: Layout): Unit = {
    standing.show(next)
    onShow()
  }

  /** the name of the step that [[undo]] takes back, null for none */
  def lastStep: String | Null = history.undone

  /** of the one that [[redo]] does again */
  def undoneStep: String | Null = history.redone

  /** @return the name of the step that is taken back, null if there is none */
  def undo(): String | Null = {
    val step = history.undone
    preview(history.undo())
    step
  }

  def redo(): String | Null = {
    val step = history.redone
    preview(history.redo())
    step
  }

  /** It is the scene of this file from here on, with all its steps of undo: files of models are named from there.
   *
   * @param to whole and normal
   * @throws IOException              and nothing is changed
   * @throws IllegalArgumentException if no way leads from there to a model, and nothing is changed */
  def saveAs(to: Path): Unit = {
    val there = history.inFolder(to.getParent.nn)
    there.layout.write(to)
    history = there
    place = to
    saved = layout
    stamp = stampNow
    // the same things by other lines
    preview(layout)
  }

  /** all of it leaves the scene of the app, with what is not read yet */
  override def close(): Unit = standing.close()

  /** The file as another program has left it, as a step: undo has what was here before. */
  def readAnew(): Unit = {
    stamp = stampNow
    try {
      put(Layout.read(place.nn), "what another program wrote")
      saved = layout
      tell(s"$name was written by another program and is read again; Ctrl+Z has what was here")
    } catch {
      case e @ (_: LayoutException | _: IOException) => tell(s"$name was written by another program and cannot be read, what was here stays: ${e.getMessage}")
    }
  }

  /** once a frame: files that other programs have written */
  def follow(): Unit = {
    untilLook -= app.dt
    if (untilLook <= 0) {
      untilLook = EditedScene.secondsBetweenLooks
      standing.readChanged()
      if (!hasChanges && isOverwritten) readAnew()
    }
  }

  /** models that cannot be read as their files are now, with the reasons */
  def broken: ArraySeq[(model: String, why: ModelException)] =
    ArraySeq.from(standing.layout.models.keysIterator.flatMap(name => Option(standing.failure(name)).map(why => (model = name, why = why))))

  private def stampNow: Option[FileStamp] = {
    val file = place
    if (file == null) None else try Some(FileStamp.of(file)) catch { case _: IOException => None }
  }
}


private[editor] object EditedScene {
  private inline val secondsBetweenLooks = 0.25

  private val firstSky = LayoutSky(latitude = 0.8, day = 172, hour = 10)

  /** that of a scene without one is of a morning in summer */
  def skyOf(layout: Layout): LayoutSky = {
    val sky = layout.sky
    if (sky == null) firstSky else sky
  }

  /** a new one: a slab of 40 × 40 m in the morning */
  def empty(folder: Path): Layout = Layout.empty(folder).withSky(firstSky)
    .withThing(LayoutThing("slab", LayoutShape(SolidShape.Box, Pga3dVector(40, 0.2, 40), LayoutMaterial(LinearColor(0.4, 0.4, 0.4), roughness = 0.9)), Placement.at(0, -0.2, 0)))
}
