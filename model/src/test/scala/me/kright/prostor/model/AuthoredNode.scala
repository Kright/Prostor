package me.kright.prostor.model

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.matrix.*
import me.kright.gametools.pga3d.geom.Pga3dMatrix4d
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** a node as a file holds it, by three parts or, if `asMatrix`, by their product */
final class AuthoredNode(val name: String,
                         val translation: Pga3dVector,
                         val rotation: Pga3dRotor,
                         val scale: Pga3dVector,
                         val asMatrix: Boolean,
                         val children: Vector[AuthoredNode]) {

  val matrix: ArrayView2dFlat[Double] =
    Pga3dMatrix4d.fromFrame(
      origin = Pga3dPoint.center + translation,
      ox = rotation.axisX * scale.x,
      oy = rotation.axisY * scale.y,
      oz = rotation.axisZ * scale.z)

  def split(parent: AffineSplit): AffineSplit =
    if (asMatrix) parent.child(matrix) else parent.child(translation, rotation, scale)

  /** what a reader of files does */
  def toNode(mesh: Mesh, material: Material, baker: RestBaker, parent: AffineSplit = AffineSplit.id): Node = {
    val own = split(parent)
    Node(name, own.place, ArraySeq(MeshPart(baker.bake(mesh, own.rest), material)),
      children.map(_.toNode(mesh, material, baker, own)).to(ArraySeq))
  }

  def exactMatrices(parent: ArrayView2dFlat[Double] = identityMatrix(4)): Map[String, ArrayView2dFlat[Double]] = {
    val own = parent * matrix
    Map(name -> own) ++ children.flatMap(_.exactMatrices(own))
  }

  def all: Vector[AuthoredNode] =
    this +: children.flatMap(_.all)
}

object AuthoredNode {
  def randomRotation(random: Random): Pga3dRotor =
    Pga3dRotor(random.nextGaussian(), random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

  /** three children a node; ratios of scales, and so shears in the children, and mirrors */
  def randomTree(random: Random, depth: Int, name: String = "root"): AuthoredNode = {
    def scale(): Double = Math.exp(random.nextDouble() - 0.5) * (if (random.nextInt(4) == 0) -1 else 1)

    AuthoredNode(name,
      translation = TestDirections.random(random) * 3,
      rotation = randomRotation(random),
      scale = Pga3dVector(scale(), scale(), scale()),
      asMatrix = random.nextBoolean(),
      children = if (depth == 0) Vector.empty else Vector.tabulate(3)(i => randomTree(random, depth - 1, s"$name.$i")))
  }

  /** a branch without forks, the names are "0", "1"… from the root */
  def chain(nodes: IndexedSeq[(rotation: Pga3dRotor, scale: Pga3dVector)]): AuthoredNode =
    nodes.indices.foldRight(Vector.empty[AuthoredNode]) { (i, children) =>
      Vector(AuthoredNode(i.toString, Pga3dVector(0.1, 0.2, 0.3), nodes(i).rotation, nodes(i).scale, asMatrix = false, children))
    }.head
}
