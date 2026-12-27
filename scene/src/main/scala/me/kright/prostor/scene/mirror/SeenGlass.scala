package me.kright.prostor.scene.mirror

import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dVector}
import me.kright.prostor.scene.{MirrorShape, MirrorView}
import me.kright.prostor.view.ViewGroup
import me.kright.prostor.vulkan.struct.{GpuHandle, GpuSampler, GpuStruct, GpuTexture}

/** A glass that has a picture, for the shader of the material; places are metres from the origin of the frame.
 *
 * @param depth      metres from the plane through `center` where its mesh is
 * @param normal     of the mesh in the middle
 * @param across     over `place - center`: -1 to 1 along the glass, a little more than all of it
 * @param facing     what it reflects about in the middle: `normal`, turned as [[MirrorAim]] says, and so are `along` and `above`, `across` and `up` of where the glass would be
 * @param begins     metres before that where its picture begins if it is turned, 0 if not
 * @param bendAcross what `facing` is given where `along` is 1, see [[MirrorShape]]
 * @param eye        who looks: to any other the glass shows the sky, or what rays bring
 * @param perNit     1 / the scale of the picture; 0 after the last glass, below 0 for one that is turned and has no picture
 * @param share      of the picture in what it shows, 1 for all; the rest is the sky
 * @param toX        over `(place, 1)`: the texel of the picture times [[toDepth]]
 * @param least      the centres of the first texel and the last */
final case class SeenGlass(center: Pga3dVector, depth: Float,
                           normal: Pga3dVector, perNit: Float,
                           eye: Pga3dVector, picture: GpuTexture,
                           across: Pga3dVector, filtering: GpuSampler,
                           up: Pga3dVector, leastX: Float,
                           bendAcross: Pga3dVector, leastY: Float,
                           bendUp: Pga3dVector, mostX: Float,
                           facing: Pga3dVector, begins: Float,
                           along: Pga3dVector, mostY: Float,
                           above: Pga3dVector, share: Float,
                           toX: Pga3dPlane, toY: Pga3dPlane, toDepth: Pga3dPlane) derives GpuStruct


private[scene] object SeenGlass {
  /** the rim of the mesh is drawn by pixels whose middle is beyond it */
  private inline val rimPixels = 2.0
  /** as much of a glass without a picture, whose pixels are not known */
  private inline val rimShare = 1.05
  /** metres, what floats leave of a flat glass */
  private inline val slack = 1e-3
  private val nowhere = Pga3dPlane(0, 0, 0, 0)

  /** @param group where the picture lies, `view.camera` with some pixels around */
  def apply(view: MirrorView, group: ViewGroup, origin: Pga3dPoint, scale: Double, picture: GpuTexture, filtering: GpuSampler): SeenGlass = {
    val camera = group.cameras(0)
    val right = camera.axisRight
    val window = camera.window
    val image = camera.eye - origin
    val (perX, perY) = (group.width / window.width, group.height / window.height)

    def plane(normal: Pga3dVector): Pga3dPlane = Pga3dPlane(normal.x, normal.y, normal.z, -normal.antiDotI(image))
    def withRim(pixels: Int): Double = 1 + 2 * rimPixels / pixels

    placed(view.glass, origin, withRim(view.width), withRim(view.height)).copy(
      facing = camera.forward, perNit = (1 / scale).toFloat, share = view.share.toFloat,
      eye = view.eye - origin, picture = picture, filtering = filtering,
      leastX = group.x + 0.5f, leastY = group.y + 0.5f,
      mostX = group.x + group.width - 0.5f, mostY = group.y + group.height - 0.5f,
      toX = plane(right * perX + camera.forward * (group.x - window.left * perX)),
      toY = plane(camera.up * -perY + camera.forward * (group.y + window.top * perY)),
      toDepth = plane(camera.forward))
  }

  /** an aimed one without a picture */
  def withoutPicture(glass: MirrorShape, origin: Pga3dPoint): SeenGlass = placed(glass, origin, rimShare, rimShare)

  private def placed(glass: MirrorShape, origin: Pga3dPoint, rimRight: Double, rimUp: Double): SeenGlass = {
    val (rectangle, reflecting) = (glass.rectangle, glass.reflecting)

    def over(half: Pga3dVector, rim: Double): Pga3dVector = half / (half.antiDotI(half) * rim)

    SeenGlass(
      center = rectangle.center - origin, depth = (glass.depth + slack).toFloat,
      normal = rectangle.normalizedNormal, perNit = -1,
      eye = Pga3dVector.zero, picture = GpuHandle(0),
      across = over(rectangle.halfRight, rimRight), filtering = GpuHandle(0),
      up = over(rectangle.halfUp, rimUp), leastX = 0,
      bendAcross = glass.aimed(glass.bendRight) * rimRight, leastY = 0,
      bendUp = glass.aimed(glass.bendUp) * rimUp, mostX = 0,
      facing = reflecting.normalizedNormal, begins = if (glass.aim == null) 0 else glass.begins.toFloat,
      along = over(reflecting.halfRight, rimRight), mostY = 0,
      above = over(reflecting.halfUp, rimUp), share = 0,
      toX = nowhere, toY = nowhere, toDepth = nowhere)
  }
}
