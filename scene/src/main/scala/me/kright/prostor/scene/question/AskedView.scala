package me.kright.prostor.scene.question

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.ViewGroup
import me.kright.prostor.scene.cull.MeshletsLeftOut
import me.kright.prostor.scene.{ViewKind, given}

/** A display, a strip that no display shows or a mirror, as a [[SceneQuestion]] has culled it: the GPU says what is seen, and [[sides]] why the rest is not.
 *
 * @param screen `group` of the [[SeenDisplay]], null for a mirror
 * @param number of the view among those of `lists`
 * @param shown  what of `lists` the last frame has not left out as [[Scene.skipsCovered]]; `lists` themselves where it leaves out nothing */
private[scene] final class AskedView(val name: String, val kind: ViewKind, val group: ViewGroup, val screen: ViewGroup | Null, origin: Pga3dPoint,
                                     lists: AskedLists, number: Int, shown: AskedLists) {
  val sides: ViewSides = new ViewSides(group, origin)
  /** null without a [[screen]] */
  val sidesOfScreen: ViewSides | Null = if (screen == null) null else new ViewSides(screen, origin)

  /** by its frustum */
  def isSeen(slot: Int): Boolean = lists.isSeen(number, slot)

  /** or it is behind other things; for what [[isSeen]] */
  def isDrawn(slot: Int): Boolean = shown.isSeen(number, slot)

  /** the pieces that are left out of the object, null for one that goes whole */
  def leftOutOf(slot: Int): MeshletsLeftOut | Null = shown.leftOutOf(number, slot)

  def drawsOf(bucket: Int): Int = shown.drawsOf(number, bucket)
}
