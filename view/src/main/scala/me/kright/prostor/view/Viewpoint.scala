package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.GpuPlaces.{toPoint, wholeMetres}

import scala.collection.immutable.ArraySeq

/**
 * All that looks at the world as one viewer: what must be the same for all its displays follows `position`.
 *
 * @param groups one for each display
 * @param forecast from `position` to where it will be in a second
 * @param originAt see [[withOriginOf]]
 * @param margin pixels of the picture to the left of what is shown, and above it: for a mouse, which counts from there
 * @param nearGroups see [[fromAfar]] */
final case class Viewpoint(position: Pga3dPoint, groups: ArraySeq[ViewGroup], forecast: Pga3dVector = Pga3dVector.zero, originAt: Option[Pga3dPoint] = None, margin: Int = 0,
                           nearGroups: Option[ArraySeq[ViewGroup]] = None) derives CanEqual {
  require(groups.nonEmpty, "a Viewpoint without a ViewGroup")

  /** in whole metres: places on the GPU are counted from here */
  val origin: Pga3dPoint = originAt.getOrElse(position).wholeMetres.toPoint
  if (originAt.isEmpty) require((position - origin).norm < 2, s"a Viewpoint at $position: a position is within 2^31 m of zero")
  else require((position - origin).norm <= Viewpoint.farthestOrigin, s"a Viewpoint at $position with the origin at $origin: from 0 to ${Viewpoint.farthestOrigin} m away")

  /** The displays as they are seen from `position`: for what goes by angles, as glare does and the light of the sky. They are `groups`, but for a view [[fromAfar]]. */
  def groupsOfEye: ArraySeq[ViewGroup] = nearGroups.getOrElse(groups)

  /** of the finest display, from `position` */
  val pixelAngle: Double = groupsOfEye.map(_.pixelAngle).min

  /** where a thing is seen from as large as it is drawn, with [[sizeAngle]] for a pixel: for who chooses by the size in the picture */
  def sizesFrom: Pga3dPoint = if (nearGroups.isEmpty) position else groups(0).cameras(0).eye

  val sizeAngle: Double = if (nearGroups.isEmpty) pixelAngle else groups.map(_.pixelAngle).min

  /** Without perspective: each display by [[Camera.fromAfar]]. Displays that are turned to one another do not go on into each other then. Light, shadows and air stay those of `position`. */
  def fromAfar(distance: Double): Viewpoint =
    copy(groups = groupsOfEye.map(group => group.copy(cameras = group.cameras.map(_.fromAfar(distance)))), nearGroups = Some(groupsOfEye))

  /** The same view, whose pictures may read what was written for `other` in the same list: its light and its shadows. For a second picture from about the same place, that
   * of a camera at the back of a car; at most 1000 m away, where a float is still exact to 0.1 mm. */
  def withOriginOf(other: Viewpoint): Viewpoint = copy(originAt = Some(other.origin))

  /** Where a point of the world is seen, for a mark over it: on the display that shows it, else on the one it is the least beside; null behind all of them. Of the first camera
   * of each. Shares of the groups, with their border if they have one; `ProstorApp.onDisplay` is without. */
  def onDisplay(point: Pga3dPoint): DisplayPlace | Null = {
    val places = groups.indices.flatMap(i => groups(i).cameras(0).placeOf(point).map((x, y) => DisplayPlace(i, x, y)))
    if (places.isEmpty) null else places.minBy(_.beside)
  }

  /** The same with up to `pixels` more at each edge of a group: what stands just beside the displays is drawn too. As many as there is place for: half the way to
   * another group, none where two touch, by a corner neither. Every pixel there was shows what it did. Before [[fromAfar]] and not after it. */
  def withBorder(pixels: Int): Viewpoint = if (pixels == 0) this else {
    require(nearGroups.isEmpty, "a border is made before the view from afar")

    /** @param pixelsTo below zero for a group that is not on that side */
    def border(pixelsTo: ViewGroup => Int): Int = groups.map(pixelsTo).filter(_ >= 0).minOption.fold(pixels)(free => Math.min(pixels, free / 2))

    copy(groups = groups.map { group =>
      def beside(other: ViewGroup, free: Int): Int = if (other.y <= group.y + group.height && group.y <= other.y + other.height) free else -1
      def over(other: ViewGroup, free: Int): Int = if (other.x <= group.x + group.width && group.x <= other.x + other.width) free else -1

      group.widened(
        left = border(other => beside(other, group.x - other.x - other.width)),
        top = border(other => over(other, group.y - other.y - other.height)),
        right = border(other => beside(other, other.x - group.x - group.width)),
        bottom = border(other => over(other, other.y - group.y - group.height)))
    })
  }
}


object Viewpoint {
  /** metres */
  private inline val farthestOrigin = 1000

  /** one display, the whole of `picture`, and what matters is at the eye */
  def apply(camera: Camera, picture: HdrPicture): Viewpoint = {
    Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, picture.width, picture.height)))
  }
}
