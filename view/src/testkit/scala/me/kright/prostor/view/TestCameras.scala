package me.kright.prostor.view

import me.kright.gametools.pga3d.geom.{Pga3dMatrix4d, Pga3dRectangle, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}

import scala.collection.immutable.ArraySeq
import scala.util.Random

object TestCameras {
  def vector(random: Random, limit: Double): Pga3dVector = {
    Pga3dVector(random.between(-limit, limit), random.between(-limit, limit), random.between(-limit, limit))
  }

  def rotor(random: Random): Pga3dRotor = {
    Pga3dRotor(random.nextGaussian(), random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm
  }

  /** within `limit` metres of zero; every second window is not symmetric */
  def camera(random: Random, limit: Double): Camera = {
    val camera = Camera(pose(random, limit), fovY = random.between(0.2, 2.0), aspect = random.between(0.5, 3.0))
    if (random.nextBoolean()) camera
    else camera.copy(window = Pga3dViewWindow(left = random.between(-3.0, 0.5), right = random.between(0.6, 3.0),
      bottom = random.between(-2.0, 0.5), top = random.between(0.6, 2.0)), near = random.between(0.01, 1.0))
  }

  /** three monitors 1.2 x 0.7 m, side by side, the outer two turned to the viewer, who sits at z = 0 and looks along +z */
  val monitors: ArraySeq[Pga3dRectangle] = {
    val up = Pga3dVector(0, 0.35, 0)
    val turned = Pga3dVector(0.6 * Math.cos(0.9), 0, 0.6 * Math.sin(0.9))
    val middle = Pga3dRectangle(Pga3dPoint(0, 0, 0.8), halfRight = Pga3dVector(-0.6, 0, 0), halfUp = up)
    ArraySeq(
      Pga3dRectangle(Pga3dPoint(0.6, 0, 0.8) + Pga3dVector(turned.x, 0, -turned.z), halfRight = Pga3dVector(-turned.x, 0, turned.z), halfUp = up),
      middle,
      Pga3dRectangle(Pga3dPoint(-0.6, 0, 0.8) + Pga3dVector(-turned.x, 0, -turned.z), halfRight = Pga3dVector(-turned.x, 0, -turned.z), halfUp = up))
  }

  /** the monitors in a car, side by side in one picture, seen by who sits a little off their middle */
  def cockpit(car: Pga3dMotor, width: Int, height: Int): Viewpoint = {
    val head = car.sandwich(Pga3dPoint(0.1, 0.05, -0.1)).toPointUnsafe
    Viewpoint(head, monitors.zipWithIndex.map { (monitor, i) =>
      ViewGroup(Camera.through(car.sandwich(monitor), head), x = i * width, y = 0, width, height)
    })
  }

  /** two eyes 1.7 m above zero, whose poses look along -z as those of OpenXR */
  def headset(width: Int, height: Int): Viewpoint = {
    val eyes = ArraySeq(-0.032, 0.032).map { x =>
      val pose = Pga3dTranslator.addVector(Pga3dVector(x, 1.7, 0)).toMotor
      val outer = 0.9
      val inner = 0.7
      Camera(pose.origin, forward = -pose.axisZ, up = pose.axisY,
        Pga3dViewWindow.fromAngles(left = if (x < 0) -outer else -inner, right = if (x < 0) inner else outer, bottom = -0.9, top = 0.8))
    }
    Viewpoint(Pga3dPoint(0, 1.7, 0), ArraySeq(ViewGroup(eyes, x = 0, y = 0, width, height)))
  }

  /** one pixel seen from there */
  def at(eye: Pga3dPoint): Viewpoint = {
    Viewpoint(eye, ArraySeq(ViewGroup(Camera(Pga3dTranslator.addVector(eye - Pga3dPoint(0, 0, 0)).toMotor, fovY = 1, aspect = 1), x = 0, y = 0, width = 1, height = 1)))
  }

  def pose(random: Random, limit: Double): Pga3dMotor = Pga3dTranslator.addVector(vector(random, limit)).geometric(rotor(random))

  /** x and y from the top left corner of the picture, 0 to 1, and in z the depth */
  def pictured(camera: Camera, place: Pga3dPoint, origin: Pga3dPoint = Pga3dPoint(0, 0, 0)): Pga3dPoint = {
    val clip = Pga3dMatrix4d.multiply(camera.toClip(origin), (place - origin).toPointUnsafe)
    Pga3dPoint((clip.x / clip.w + 1) / 2, (1 - clip.y / clip.w) / 2, clip.z / clip.w)
  }
}
