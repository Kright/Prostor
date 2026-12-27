package me.kright.prostor.scene

import me.kright.gametools.pga3d.geom.{Pga3dRectangle, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{Camera, HdrTestPixels, ViewGroup, Viewpoint}
import me.kright.prostor.model.{LinearColor, Material, Model, Placement}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Things around mirrors, and what a flat one should show, drawn without it. */
object TestMirrors {
  /** balls behind the viewer and around */
  def addBalls(scene: Scene, rings: Int = 32)(using Arena): Unit = {
    val random = new Random(3)
    for (i <- 0 until 40) {
      val material = Material(s"paint $i", baseColor = LinearColor(random.nextDouble(), random.nextDouble(), random.nextDouble()), roughness = 0.6)
      val at = Pga3dVector(random.between(-6.0, 6.0), random.between(-4.0, 4.0), random.between(-14.0, -3.0))
      scene.add(scene.load(Model(TestShapes.sphere(rings = rings), material)), Placement(Pga3dTranslator.addVector(at).toMotor, random.between(0.3, 1.2)))
    }
  }

  /** three around an eye at zero, with gaps between them */
  def monitors(width: Int, height: Int): Viewpoint = {
    val zero = Pga3dPoint(0, 0, 0)
    val turn = 0.9
    val (halfWidth, gap) = (0.3, 0.02)
    val middle = Pga3dRectangle(Pga3dPoint(0, 0, 0.6), Pga3dVector(-halfWidth, 0, 0), Pga3dVector(0, 0.17, 0))
    val screens = ArraySeq(-1, 0, 1).map { side =>
      val right = Pga3dVector(-Math.cos(side * turn), 0, -Math.sin(side * turn))
      val seam = middle.center + middle.halfRight * (side * (1 + gap / 2 / halfWidth))
      middle.copy(center = seam + right * (side * (halfWidth + gap / 2)), halfRight = right * halfWidth)
    }
    Viewpoint(zero, screens.zipWithIndex.map((screen, i) => ViewGroup(Camera.through(screen, zero).copy(near = 0.1), i * width, 0, width, height)))
  }

  /** the cameras of displays behind the plane of `glass`, their pictures have left and right exchanged */
  def reflected(viewpoint: Viewpoint, glass: MirrorShape): Viewpoint = {
    val normal = glass.reflecting.normalizedNormal
    def flip(v: Pga3dVector): Pga3dVector = v - normal * (2 * v.antiDotI(normal))

    val eye = glass.rectangle.center + flip(viewpoint.position - glass.rectangle.center)
    Viewpoint(eye, viewpoint.groups.map { group =>
      val camera = group.cameras(0)
      val window = Pga3dViewWindow(-camera.window.right, -camera.window.left, camera.window.bottom, camera.window.top)
      ViewGroup(Camera(eye, flip(camera.forward), flip(camera.up), window, near = 0.1), group.x, group.y, group.width, group.height)
    })
  }

  /** of the light of all pixels of one display
   *
   * @param truth by [[reflected]] */
  def meanError(seen: HdrTestPixels, truth: HdrTestPixels): Double = {
    var (error, sum) = (0.0, 0.0)
    for ((x, y) <- seen.all; channel <- 0 until 3) {
      val right = truth.texel(truth.width - 1 - x, y, channel)
      error += Math.abs(seen.texel(x, y, channel) - right)
      sum += right
    }
    error / sum
  }
}
