package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint}
import me.kright.gametools.pga3d.geom.Pga3dConvexVolume
import me.kright.prostor.view.{Camera, ClipMatrix, ViewGroup, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.{FixedArray, GpuStruct, Pad}

import scala.collection.immutable.ArraySeq

/** A volume that culling looks through, a display or an eye.
 *
 * @param planes from the origin of the frame, their normals point inwards
 * @param list where the objects seen here go; two eyes share one
 * @param kind a [[ViewKind]]`.bit` */
final case class CullView(planes: FixedArray[Pga3dPlane, 6], list: Int, kind: Int, pad: Pad[8] = Pad()) derives GpuStruct


object CullView {
  private inline val planeCount = 6
  /** every sphere is inside it */
  private val absent = Pga3dPlane(0, 0, 0, 1)

  /** @param volume from the origin of the frame, as [[me.kright.prostor.view.Camera.volume]] gives it */
  def apply(volume: Pga3dConvexVolume, list: Int, kind: ViewKind): CullView = {
    val seen = volume.planes
    require(seen.size <= planeCount, s"a view of ${seen.size} planes, culling takes $planeCount")

    CullView(FixedArray[Pga3dPlane, 6](Array.tabulate(planeCount)(i => if (i < seen.size) seen(i) else absent)), list, kind.bit)
  }

  /** the same as of `camera.volume(origin)`, bit for bit, with less made on the way */
  def apply(camera: Camera, origin: Pga3dPoint, list: Int, kind: ViewKind): CullView = {
    val clip = camera.toClip(origin)
    val planes = Array(ClipMatrix.side(clip, 0, 1), ClipMatrix.side(clip, 0, -1), ClipMatrix.side(clip, 1, 1), ClipMatrix.side(clip, 1, -1), ClipMatrix.side(clip, 2, -1), absent)
    CullView(FixedArray[Pga3dPlane, 6](planes), list, kind.bit)
  }

  def ofDisplays(viewpoint: Viewpoint): ArraySeq[CullView] = of(viewpoint.groups, viewpoint.origin, ViewKind.Display)

  /** a list for each group, which its eyes share
   *
   * @param origin of the viewpoint */
  def of(groups: ArraySeq[ViewGroup], origin: Pga3dPoint, kind: ViewKind): ArraySeq[CullView] = {
    val views = ArraySeq.newBuilder[CullView]
    for (i <- FastRange(groups.length)) {
      val cameras = groups(i).cameras
      for (eye <- FastRange(cameras.length)) views += CullView(cameras(eye), origin, list = i, kind)
    }
    views.result()
  }

  val glsl: GlslPiece = new GlslPiece("cull_view", ArraySeq(GpuStruct[CullView]),
    s"""// gives: bool mayShow(CullView view, vec3 center, float radius)
       |// never false for a sphere that reaches the volume; the centre is counted from the origin of the frame
       |bool mayShow(CullView view, vec3 center, float radius) {
       |  for (int i = 0; i < $planeCount; i++) {
       |    if (dot(view.planes[i], vec4(center, 1.0)) < -radius) return false;
       |  }
       |  return true;
       |}
       |""".stripMargin)
}
