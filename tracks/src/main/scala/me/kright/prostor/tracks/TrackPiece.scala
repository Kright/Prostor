package me.kright.prostor.tracks

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.*
import me.kright.prostor.scene.{LiveMesh, Scene}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** So many sections one after another, drawn as one thing. Between two of the strength 0 there is nothing to see, so it may hold several short strips. What is after its last section
 * lies in that one. */
private[tracks] final class TrackPiece(scene: Scene, kind: TrackKind) extends AutoCloseable {
  val live: LiveMesh = scene.live(TrackPiece.mesh, kind.material, Placement.id)
  private val strengths = new Array[Double](TrackPiece.sections)
  /** when the sections were made */
  private val seconds = new Array[Double](TrackPiece.sections)
  /** of the last section */
  private var last = 0
  // whole metres, so that places on the grid stay on it
  private var originX, originY, originZ = 0.0
  // what is left of the first section and of the last one, as pieces go in turn; between them it goes evenly
  private var firstShare, lastShare = 1.0
  /** when all of it was painted */
  private var paintedAt = 0.0
  private var isChanged = false

  var isShown = false
  scene.show(live.node, isShown = false)

  /** who goes on with it */
  var source: TrackSource | Null = null
  /** its number among all that were taken */
  var number = 0L
  /** that of the piece that ends where this one begins, or its own */
  var numberBefore = 0L

  def begin(by: TrackSource, near: TrackSection, now: Double): Unit = {
    source = by
    originX = Math.rint(near.x)
    originY = Math.rint(near.y)
    originZ = Math.rint(near.z)
    firstShare = 1
    lastShare = 1
    paintedAt = now
    scene.move(live.node, Placement.at(originX, originY, originZ))
  }

  /** the last one from now on */
  def write(i: Int, section: TrackSection, now: Double): Unit = {
    strengths(i) = section.strength
    seconds(i) = section.seconds
    last = i
    put(2 * i, section, side = 1)
    put(2 * i + 1, section, side = -1)
    paint(i, now)
    val positions = live.positions
    FastRange.cfor(2 * i + 2, _ < 2 * TrackPiece.sections, _ + 1) { vertex =>
      positions.set(vertex, positions.x(vertex - 2), positions.y(vertex - 2), positions.z(vertex - 2))
      live.colors.nn.set(vertex, LinearColor.white, 0)
    }
  }

  /** The strip fades out before its last section.
   *
   * @param metres of the fade
   * @param after  metres from the last section to the end of the strip
   * @return those from the first one */
  def fade(metres: Double, after: Double, now: Double): Double = {
    var i = last
    var left = after
    while (i >= 0 && left < metres) {
      strengths(i) = Math.min(strengths(i), left / metres)
      paint(i, now)
      if (i > 0) left += distance(i - 1, i)
      i -= 1
    }
    left
  }

  /** @param firstShare that is left of the first section, `lastShare` of the last one
   *  @return whether it was worth the painting: a small change is not told */
  def thin(firstShare: Double, lastShare: Double, now: Double): Boolean = {
    val isThinner = this.firstShare - firstShare >= TrackPiece.leastThinning || this.lastShare - lastShare >= TrackPiece.leastThinning
    val isDrier = now - paintedAt >= TrackPiece.leastThinning * kind.seconds
    val isWorth = isShown && (isThinner || isDrier || lastShare == 0)
    if (isWorth) {
      this.firstShare = firstShare
      this.lastShare = lastShare
      paintedAt = now
      FastRange.cfor(0, _ <= last, _ + 1)(paint(_, now))
      if (lastShare == 0 || now - seconds(last) >= kind.seconds) hide()
    }
    isWorth
  }

  /** What was written is in the scene from here on. */
  def send(): Unit = if (isChanged) {
    isChanged = false
    scene.update(live)
    if (!isShown) {
      isShown = true
      scene.show(live.node)
    }
  }

  def hide(): Unit = {
    isChanged = false
    if (isShown) scene.show(live.node, isShown = false)
    isShown = false
  }

  override def close(): Unit = live.close()

  private def paint(i: Int, now: Double): Unit = {
    val ofTurn = firstShare + (lastShare - firstShare) * i / (TrackPiece.sections - 1)
    val opacity = strengths(i) * ofTurn * Math.max(1 - (now - seconds(i)) / kind.seconds, 0)
    val colors = live.colors.nn
    colors.set(2 * i, LinearColor.white, opacity)
    colors.set(2 * i + 1, LinearColor.white, opacity)
    isChanged = true
  }

  private def distance(i: Int, k: Int): Double = {
    val positions = live.positions
    val (a, b) = (2 * i, 2 * k)
    // twice the way of the middle
    val x = positions.x(a) + positions.x(a + 1) - positions.x(b) - positions.x(b + 1)
    val y = positions.y(a) + positions.y(a + 1) - positions.y(b) - positions.y(b + 1)
    val z = positions.z(a) + positions.z(a + 1) - positions.z(b) - positions.z(b + 1)
    Math.sqrt(x * x + y * y + z * z) / 2
  }

  private def put(vertex: Int, section: TrackSection, side: Int): Unit = {
    live.positions.set(vertex,
      TrackPiece.onGrid(section.x + TrackPiece.lift * section.upX + side * section.leftX) - originX,
      TrackPiece.onGrid(section.y + TrackPiece.lift * section.upY + side * section.leftY) - originY,
      TrackPiece.onGrid(section.z + TrackPiece.lift * section.upZ + side * section.leftZ) - originZ)
    live.surface.setNormal(vertex, section.upX, section.upY, section.upZ)
    live.surface.setUv(vertex, u = if (side > 0) 0 else 1, v = section.along)
  }
}


private[tracks] object TrackPiece {
  inline val sections = 32
  /** metres over the ground */
  private inline val lift = 0.004
  /** Of a metre: exact in a float some km away, so the edge that two pieces share is one to the last bit. */
  private inline val grid = 4096.0
  private inline val leastThinning = 1.0 / 32

  private def onGrid(x: Double): Double = Math.rint(x * grid) / grid

  /** two vertices a section, the left one first */
  private lazy val mesh: Mesh = {
    given Arena = Arena.ofAuto().nn
    val triangles = (0 until sections - 1).flatMap { i =>
      val at = 2 * i
      ArraySeq(at, at + 1, at + 2, at + 1, at + 3, at + 2)
    }
    val indices = IndexStream.allocate(triangles.size, 2 * sections)
    for ((vertex, i) <- triangles.zipWithIndex) indices(i) = vertex
    new Mesh("track", PositionStream.allocate(2 * sections), SurfaceStream.allocate(2 * sections), hasTangents = false, ColorStream.allocate(2 * sections), indices,
      ArraySeq(MeshLod(0, indices.size, error = 0)))
  }
}
