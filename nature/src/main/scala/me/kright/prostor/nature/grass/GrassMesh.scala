package me.kright.prostor.nature.grass

import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** A square of blades and flowers in versions, each with the first of all blades and fewer joints in one. All corners of a blade have the place of its root: the shader makes the rest, by what
 * `grass_moved.glsl` says of `uv` and the colour. */
private[nature] object GrassMesh {
  /** what a corner is of, besides a blade */
  inline val stem = 1
  inline val head = 2
  /** in a square metre */
  private inline val blades = 560.0
  private inline val tufts = 9.0
  private inline val flowers = 5.0
  private inline val petals = 5
  /** where corners of a petal are, shares of its angle: two at its end and the notch beside it */
  private val bends = ArraySeq(0.22, 0.58, 0.9)

  private val versions = ArraySeq(new GrassVersion(1, joints = 3, corners = 3 * petals), new GrassVersion(0.55, joints = 2, corners = 3 * petals),
    new GrassVersion(0.22, joints = 1, corners = 4), new GrassVersion(0.08, joints = 1, corners = 4), new GrassVersion(0.025, joints = 1, corners = 4))

  /** of the versions after the first */
  val shares: ArraySeq[Double] = versions.tail.map(_.share)

  def apply(density: Double)(using Arena): Mesh = {
    val bladeCount = Math.max((blades * density * GrassSquares.side * GrassSquares.side).toInt, 1)
    val flowerCount = (flowers * GrassSquares.side * GrassSquares.side).toInt
    val sown = Sown.of(bladeCount, tufts = (tufts * GrassSquares.side * GrassSquares.side).toInt, seed = 7)
    val blooming = Sown.of(flowerCount, tufts = 0, seed = 8)
    val counts = versions.map(version => (Math.max((bladeCount * version.share).toInt, 1), blooming.count(_.rank < version.share)))

    val vertexCount = versions.zip(counts).map { case (version, (ofBlades, ofFlowers)) => ofBlades * (2 * version.joints + 1) + ofFlowers * (3 + version.corners) }.sum
    val indexCount = versions.zip(counts).map { case (version, (ofBlades, ofFlowers)) => 3 * (ofBlades * (2 * version.joints - 1) + ofFlowers * (1 + version.corners - 2)) }.sum
    val to = new GrassStreams(vertexCount, indexCount)
    for ((version, (ofBlades, ofFlowers)) <- versions.zip(counts)) {
      for (i <- 0 until ofBlades) addBlade(to, sown(i), version.joints)
      for (i <- 0 until ofFlowers) addFlower(to, blooming(i), version.corners)
      to.endVersion()
    }
    to.mesh("grass")
  }

  private def addBlade(to: GrassStreams, root: Sown, joints: Int): Unit = {
    var left = to.vertex(root, -1, 0)
    var right = to.vertex(root, 1, 0)
    for (joint <- 1 until joints) {
      val nextLeft = to.vertex(root, -1, joint.toDouble / joints)
      val nextRight = to.vertex(root, 1, joint.toDouble / joints)
      to.triangle(left, right, nextRight)
      to.triangle(left, nextRight, nextLeft)
      left = nextLeft
      right = nextRight
    }
    to.triangle(left, right, to.vertex(root, 0, 1))
  }

  private def addFlower(to: GrassStreams, root: Sown, corners: Int): Unit = {
    to.triangle(to.vertex(root, 10 * stem - 1, 0), to.vertex(root, 10 * stem + 1, 0), to.vertex(root, 10 * stem, 1))
    val rim = ArraySeq.tabulate(corners) { i =>
      val angle = 2 * Math.PI * (if (corners == 4) (i + 0.5) / 4 else (i / 3 + bends(i % 3)) / petals)
      val far = if (corners == 4 || i % 3 < 2) 1.0 else 0.45
      to.vertex(root, 10 * head + 0.99 * far * Math.cos(angle), 0.99 * far * Math.sin(angle))
    }
    for (i <- 2 until corners) to.triangle(rim(0), rim(i - 1), rim(i))
  }
}
