package me.kright.prostor.light

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.light.shadow.{BoxRow, BoxTiles, LampBoxes, PreciseBox, SunBoxes}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuAddress

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Boxes in which shadows are finer than [[SunMaps]] and [[LampMaps]] have them: a cabin that is seen from its seat. Given to those of a
 * viewpoint, which draw and read the maps; closed after them. */
final class PreciseBoxes(startWith: PreciseShadows = PreciseShadows())(using VulkanDevice) extends VulkanListWatcher, AutoCloseable {
  private var itsSettings = startWith
  private[light] var sampling = ShadowSampling.of(startWith.filter, startWith.bias)
  private[light] val tiles = new BoxTiles(startWith.pages)
  /** by the order in which they were asked for */
  private[light] val all = ArrayBuffer[PreciseBox]()
  private var asked = 0
  /** by the last list */
  private var askedBefore = 0

  /** those of this list that may have maps, the first is read before others */
  private[light] val ranked = new Array[PreciseBox | Null](startWith.boxes)
  /** how many they are */
  private[light] var count = 0
  private var ofList: VulkanCommandList | Null = null

  private[light] val sun = new SunBoxes(this)
  private[light] val lamps = new LampBoxes(this)

  private[light] var ofDrawn = 0

  def settings: PreciseShadows = itsSettings

  /** Between two lists. The images stay, so only what they are read by may differ: `filter` and `bias`. */
  def settings_=(settings: PreciseShadows): Unit = {
    if (!settings.hasMapsOf(itsSettings)) throw new IllegalArgumentException(s"$settings take other maps than $itsSettings: make them anew")
    itsSettings = settings
    sampling = ShadowSampling.of(settings.filter, settings.bias)
  }

  /** For the next list alone, before `plan`: what is not asked for again has the common maps. Boxes that come in the same order each time keep
   * their maps as long as nothing in them moves.
   *
   * @param box      in the space of `node`
   * @param priority those of a greater one come first, then those larger on the screen */
  def ask(node: SceneNode, box: Pga3dAABB, priority: Int = 0, stand: Int = 0): Unit = next().ask(node, stand, Placement.id, box, priority)

  /** @param box in the space of `place` */
  def ask(place: Placement, box: Pga3dAABB, priority: Int): Unit = next().ask(null, 0, place, box, priority)

  /** maps of the last list that have a half of the side they want, for want of room */
  def smaller: Int = tiles.smaller

  /** maps that the last list lacks for want of room, and boxes past [[PreciseShadows.boxes]]: the common ones are read there */
  def withoutMap: Int = tiles.withoutMap

  /** maps drawn by the last list */
  def drawn: Int = ofDrawn

  /** of the maps of the sun in use, texels, the first is read before others */
  def sides: ArraySeq[Int] = sun.sides

  /** in the order in which they were asked for */
  private[light] def frusta: ArraySeq[ShadowFrustum] = all.iterator.take(askedBefore).map(_.frustum).to(ArraySeq)

  /** of video memory */
  def bytes: Long = tiles.atlas.bytes

  /** takes what was asked for, once for all who draw in `list` */
  private[light] def begin(list: VulkanCommandList, seen: SceneSelection): Unit = if (ofList ne list) {
    list.watch(this)
    ofList = list
    tiles.begin()
    ofDrawn = 0
    lamps.isPlanned = false
    for (i <- FastRange(asked)) all(i).follow(seen.viewpoint.sizesFrom, seen.viewpoint.sizeAngle, settings.finestTexel)
    rank()
    tiles.withoutMap = asked - count
    askedBefore = asked
    asked = 0
  }

  /** those that are [[ranked]] */
  private[light] def write(list: VulkanCommandList, seen: SceneSelection): GpuAddress[BoxRow] = list.write(count)(i => ranked(i).nn.row(seen.viewpoint.origin))

  override def submitted(list: VulkanCommandList): Unit = ofList = null

  override def givenUp(list: VulkanCommandList): Unit = {
    ofList = null
    sun.forget()
    lamps.forget()
  }

  override def close(): Unit = tiles.close()

  private def next(): PreciseBox = {
    if (asked == all.size) all += new PreciseBox(asked, settings.lamps)
    asked += 1
    all(asked - 1)
  }

  private def rank(): Unit = {
    java.util.Arrays.fill(ranked.asInstanceOf[Array[AnyRef | Null]], null)
    for (i <- FastRange(asked)) {
      var box: PreciseBox | Null = all(i)
      var at = 0
      while (at < ranked.length && box != null) {
        val other = ranked(at)
        if (other == null || box.isBefore(other)) {
          ranked(at) = box
          box = other
        }
        at += 1
      }
    }
    count = Math.min(asked, ranked.length)
    for (i <- FastRange(all.length)) all(i).isRanked = false
    for (i <- FastRange(count)) ranked(i).nn.isRanked = true
  }
}
