package me.kright.prostor.editor

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.Viewpoint

import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** What the editor is open on, a model or a scene: what the camera, the menus and the help know of it. Another file is another desk; when it is closed nothing of it is left in the app. */
private[editor] trait EditorDesk extends AutoCloseable {
  /** whole and normal, as [[folder]]; null for a new scene that has no name yet */
  def file: Path | Null

  /** for people */
  def name: String

  /** where one more file is looked for */
  def folder: Path

  /** of the [[KeyTable]] */
  def parts: ArraySeq[MenuPart]

  /** for who sees it for the first time */
  def advice: String

  /** what Home goes to, null while there is nothing */
  def box: Pga3dAABB | Null

  /** from the middle of [[box]] to the eye at first, of any length */
  def firstSight: Pga3dVector

  /** what the point of the numpad goes to */
  def chosenBox: Pga3dAABB | Null

  /** once a frame, before all else */
  def followFiles(): Unit

  /** the exposure of the picture */
  def followLight(): Unit

  /** Something is under way that keys and clicks belong to: none of the table is answered. */
  def isBusy: Boolean

  /** what is under way, for the line at the bottom; empty for nothing */
  def doing: String

  /** the mouse; not while a menu is open or the camera flies */
  def follow(viewpoint: Viewpoint): Unit

  /** what was begun in this turn was chosen in the bar, and the mouse is still there */
  def goOnFromBar(viewpoint: Viewpoint): Unit

  /** what it is about now, under the name of the view: a file, or what is chosen */
  def title: String

  /** Lines and panels, between `nextFrame` and `draw`.
   *
   * @return how many pixels at the right a panel has */
  def draw(viewpoint: Viewpoint): Double

  /** whether something would be lost by an end now */
  def hasChanges: Boolean

  /** @param done is called once all is in the file; not if the user or the disk says no */
  def save(done: () => Unit): Unit
}
