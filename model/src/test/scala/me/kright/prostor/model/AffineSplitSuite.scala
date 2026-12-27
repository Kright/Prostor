package me.kright.prostor.model

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.matrix.{*, given}
import me.kright.gametools.pga3d.geom.Pga3dMatrix4d
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

class AffineSplitSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val waves = TestMeshes.waves(cells = 4)
  private val material = Material("any")
  private val identity = identityMatrix(4)

  test("random trees with mirrors and shears: each vertex lies within 1e-6 of the size of its mesh, fronts stay fronts") {
    val random = Random(5)
    for (_ <- 0 until 20) {
      val tree = AuthoredNode.randomTree(random, depth = 5)
      val model = new Model(tree.toNode(waves, material, RestBaker()), notes = ArraySeq.empty[String])
      assertExact(model, tree.exactMatrices(), relativeError = 1e-6)
    }
  }

  test("a place and a rest multiply into the matrix of the file, and the rest has determinant 1 or -1 and moves nothing") {
    val random = Random(6)
    for (_ <- 0 until 1000) {
      val parent = AuthoredNode.randomTree(random, depth = 0).split(AffineSplit.id)
      val authored = AuthoredNode.randomTree(random, depth = 0)
      val child = authored.split(parent)

      assertClose(child.place.toMatrix * child.rest, parent.rest * authored.matrix, 1e-13)
      assert(Math.abs(Math.abs(child.rest.determinant) - 1.0) < 1e-13)
      assert((child.rest(0, 3), child.rest(1, 3), child.rest(2, 3)) == (0.0, 0.0, 0.0))
    }
  }

  test("an authored rotation stays while the scales above it are uniform, whatever its own scale is") {
    val random = Random(7)
    for (scale <- Vector(Pga3dVector(2, 2, 2), Pga3dVector(-1, 1, 1), Pga3dVector(1, 5, 0.1), Pga3dVector(-3, -3, -3), Pga3dVector(1, -2, -1));
         rotation <- Vector.fill(20)(AuthoredNode.randomRotation(random)) ++ halfTurns) {
      val parent = AffineSplit.id.child(Pga3dVector(1, 2, 3), AuthoredNode.randomRotation(random), Pga3dVector(7, 7, 7))
      val child = parent.child(Pga3dVector(1, 0, 0), rotation, scale)
      assertSameRotation(child, rotation)
      assert(Math.abs(child.place.scale - Math.cbrt(Math.abs(scale.x * scale.y * scale.z))) < 1e-14)
    }
  }

  test("under a mirror a rotation is seen in the mirror, and the mirror goes on to the children") {
    val mirror = AffineSplit.id.child(Pga3dVector.zero, Pga3dRotor.id, Pga3dVector(-1, 1, 1))
    val aroundX = Pga3dRotor.rotation(Pga3dVector.y, Pga3dVector.z)
    val aroundY = Pga3dRotor.rotation(Pga3dVector.z, Pga3dVector.x)
    val wheel = mirror.child(Pga3dVector(1, 0, 0), aroundY, Pga3dVector(1, 1, 1))

    assertSameRotation(mirror.child(Pga3dVector.zero, aroundX, Pga3dVector(1, 1, 1)), aroundX)
    assertSameRotation(wheel, aroundY.reverse)
    assert((wheel.place.pose.origin - Pga3dPoint(-1, 0, 0)).norm < 1e-15)
    assertClose(wheel.rest, mirror.rest, 1e-15)
  }

  test("a mirror under a mirror needs nothing baked") {
    val mirror = AffineSplit.id.child(Pga3dVector.zero, Pga3dRotor.id, Pga3dVector(1, 1, -1))
    assertClose(mirror.child(Pga3dVector.zero, Pga3dRotor.id, Pga3dVector(1, 1, -1)).rest, identity, 1e-15)
  }

  test("a matrix gives the rotation it was made of, its mirror is along x") {
    val random = Random(8)
    for (scale <- Vector(Pga3dVector(2, 2, 2), Pga3dVector(1, 5, 0.1), Pga3dVector(-1, 2, 3), Pga3dVector(1e-4, 1, 1), Pga3dVector(1e-5, 1e-5, 1e-5));
         rotation <- Vector.fill(20)(AuthoredNode.randomRotation(random)) ++ halfTurns) {
      val authored = AuthoredNode("any", Pga3dVector(1, 2, 3), rotation, scale, asMatrix = true, children = Vector.empty)
      assertSameRotation(authored.split(AffineSplit.id), rotation, limit = 1e-11)
    }
  }

  test("a mesh is baked once for all equal rests, and not at all for a scale nearly uniform") {
    val random = Random(9)
    val baker = RestBaker()
    def baked(scale: Pga3dVector): Mesh =
      baker.bake(waves, AffineSplit.id.child(Pga3dVector.zero, AuthoredNode.randomRotation(random), scale).rest)

    assert(baked(Pga3dVector(1.00000024, 1, 1)) eq waves)
    assert(baked(Pga3dVector(0.1, 0.1f, 0.1)) eq waves)
    assert(baked(Pga3dVector(1.0001, 1, 1)) ne waves)

    val mirrored = baked(Pga3dVector(-1, 1, 1))
    assert(mirrored ne waves)
    assert(baked(Pga3dVector(-3, 3, 3.0000007)) eq mirrored)
    assert(baked(Pga3dVector(1, 1, 2)) eq baked(Pga3dVector(5, 5, 10)))
  }

  test("each of a thousand different rests finds its copy again, noise and all") {
    val random = Random(12)
    val baker = RestBaker()
    def anyScale(): Double = 1 + random.nextDouble()
    val rests = Vector.fill(1000) {
      AffineSplit.id.child(Pga3dVector.zero, AuthoredNode.randomRotation(random), Pga3dVector(anyScale(), anyScale(), anyScale())).rest
    }
    val baked = rests.map(baker.bake(waves, _))
    assert(baked.distinct.size == 1000)
    for ((rest, mesh) <- rests.zip(baked)) {
      val noisy = rest.copy
      for (row <- 0 until 3; column <- 0 until 3) {
        noisy(row, column) += random.between(-0.99e-5, 0.99e-5)
      }
      assert(baker.bake(waves, noisy) eq mesh)
    }
  }

  test("256 nodes, each with the noise of an exporter in its scale, stay exact and collect no scale") {
    val random = Random(10)
    val chain = AuthoredNode.chain(Vector.fill(256) {
      (rotation = AuthoredNode.randomRotation(random), scale = Pga3dVector(1.00000024, 1, 0.99999988))
    })
    assertChainIsExact(chain, limit = 1e-12)

    val uniform = AuthoredNode.chain(Vector.fill(256) {
      (rotation = AuthoredNode.randomRotation(random), scale = Pga3dVector(1.01, 1.01, 1.01))
    })
    assert(splitsAlong(uniform).forall(_.rest.equalsWithEps(identity, 1e-12)))
    assertChainIsExact(uniform, limit = 1e-12)
  }

  test("256 nodes with mirrors and shears of a few percent stay exact") {
    val random = Random(11)
    def scale(): Double = (0.98 + 0.04 * random.nextDouble()) * (if (random.nextBoolean()) -1 else 1)

    assertChainIsExact(AuthoredNode.chain(Vector.fill(256) {
      (rotation = AuthoredNode.randomRotation(random), scale = Pga3dVector(scale(), scale(), scale()))
    }), limit = 1e-12)
  }

  test("squeezing a hundred times stays exact three nodes deep, and is refused where the library finds no rotation") {
    val random = Random(13)
    def squeezing(nodes: Int): AuthoredNode =
      AuthoredNode.chain(Vector.fill(nodes) {
        (rotation = AuthoredNode.randomRotation(random), scale = Pga3dVector(1, 1e-2, 1))
      })

    for (_ <- 0 until 100) {
      assertChainIsExact(squeezing(3), limit = 1e-12)
    }
    assert(intercept[IllegalArgumentException](splitsAlong(squeezing(20))).getMessage.nn.contains("flatten"))
  }

  test("a node that flattens or is not finite is refused") {
    for (wrong <- Vector(0.0, Double.NaN, Double.PositiveInfinity)) {
      intercept[IllegalArgumentException](AffineSplit.id.child(Pga3dVector.zero, Pga3dRotor.id, Pga3dVector(1, wrong, 1)))
      intercept[IllegalArgumentException] {
        AffineSplit.id.child(Pga3dMatrix4d.fromFrame(Pga3dPoint.center, Pga3dVector.x, Pga3dVector.y, Pga3dVector.z * wrong))
      }
    }
  }

  private def halfTurns: Vector[Pga3dRotor] =
    Vector(Pga3dRotor(xy = 1), Pga3dRotor(xz = 1), Pga3dRotor(yz = 1), Pga3dRotor.id)

  private def splitsAlong(chain: AuthoredNode): Vector[AffineSplit] =
    chain.all.scanLeft(AffineSplit.id)((parent, node) => node.split(parent)).tail

  private def assertChainIsExact(chain: AuthoredNode, limit: Double): Unit = {
    val exact = chain.exactMatrices()
    var place = Placement.id
    for ((node, split) <- chain.all.zip(splitsAlong(chain))) {
      place = place * split.place
      assertClose(place.toMatrix * split.rest, exact(node.name), limit * exact(node.name).frobeniusNorm)
    }
  }

  private def assertExact(model: Model, exact: Map[String, ArrayView2dFlat[Double]], relativeError: Double): Unit = {
    val authoredTriangles = waves.triangles(0)
    model.visit { (place, node, part) =>
      val actualTriangles = part.mesh.triangles(0)
      val expected = waves.transformed(exact(node.name))
      val isMirror = exact(node.name).determinant < 0
      for (t <- 0 until authoredTriangles.size) {
        val triangle = actualTriangles(t).map(place(_))
        val authored = authoredTriangles(t).map(Pga3dMatrix4d.multiplyAffine(exact(node.name), _))
        val inOrder = if (isMirror) authored.copy(b = authored.c, c = authored.b) else authored
        for ((vertex, expectedVertex) <- triangle.vertices.zip(inOrder.vertices)) {
          assert((vertex - expectedVertex).norm < relativeError * expected.sphere.r, s"in ${node.name}")
        }
      }
    }
  }

  private def assertSameRotation(split: AffineSplit, expected: Pga3dRotor, limit: Double = 1e-14): Unit = {
    val actual = split.place.pose
    assert((actual.axisX - expected.axisX).norm < limit)
    assert((actual.axisY - expected.axisY).norm < limit)
    assert((actual.axisZ - expected.axisZ).norm < limit)
  }

  private def assertClose(actual: ArrayView2dFlat[Double], expected: ArrayView2dFlat[Double], limit: Double): Unit =
    assert(actual.equalsWithEps(expected, limit), s"${actual.show} is not ${expected.show}")
}
