package me.kright.prostor.examples

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.*
import me.kright.prostor.loading.WorkProgress
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Paintings that stand on a plain, hidden until [[show]], and a way through them. */
final class Hall(app: ProstorApp, seed: Int, side: Int) extends AutoCloseable {
  private val random = new Random(seed)
  private val places = ArraySeq.tabulate(10)(i => Pga3dPoint(random.between(-4.0, 4.0) + (i % 5 - 2) * 9, 1.6, random.between(-4.0, 4.0) + (i / 5) * 14 - 7))
  private val paintings = places.zipWithIndex.map { (place, i) =>
    val painting = app.build(s"painting $i", Placement.at(place.x, place.y, place.z))(Hall.painting(seed * 100 + i, side))
    app.scene.show(painting.root, isShown = false)
    painting
  }
  private val tour = app.work("the way through them")(Hall.shortestTour(places, _))

  def isReady: Boolean = tour.isDone && paintings.forall(_.isLoaded)

  def show(): Unit = paintings.foreach(painting => app.scene.show(painting.root))

  /** three seconds from one to the next */
  def pose(time: Double): Pga3dMotor = {
    val order = tour.result.nn
    val step = time / 3
    val along = step - Math.floor(step)
    val from = places(order(step.toInt % order.size))
    val to = places(order((step.toInt + 1) % order.size))
    val seen = from + (to - from) * MathUtil.smoothStep(along)
    Placement.looking(from = seen + Pga3dVector(0.4, 0.1, -3.2), to = seen).pose
  }

  override def close(): Unit = {
    tour.close()
    paintings.foreach(_.close())
  }
}


object Hall {
  given CanEqual[Hall | Null, Null] = CanEqual.derived

  /** two metres on a side, its zero is in the middle */
  private def painting(seed: Int, side: Int)(using Arena): Model = {
    val random = new Random(seed)
    val waves = ArraySeq.fill(12)((random.between(-9.0, 9.0), random.between(-9.0, 9.0), random.nextDouble() * 6))
    val image = RawImage(s"painting $seed", side, side) { (x, y) =>
      def of(phase: Double): Int = {
        val sum = waves.map((u, v, shift) => Math.sin((u * x + v * y) * 4 / side + shift + phase)).sum
        (127 + 127 * Math.sin(sum)).toInt
      }

      0xff << 24 | of(0) << 16 | of(0.4) << 8 | of(0.9)
    }
    val paint = Material("paint", roughness = 0.7, baseColorMap = new Texture(image, Wrap.Repeat, Wrap.Repeat, smooth = true), uv = UvTransform(offset = Uv(0.5, 0.5), scale = Uv(0.5, 0.5)))
    Model(SolidMesh.box("painting", Pga3dAABB(Pga3dPoint(-1, -1, -0.05), Pga3dPoint(1, 1, 0.05))), paint)
  }

  /** of all orders that begin with the first place and come back to it */
  private def shortestTour(places: ArraySeq[Pga3dPoint], progress: WorkProgress): ArraySeq[Int] = {
    def length(order: Seq[Int]): Double = order.indices.map(i => (places(order(i)) - places(order((i + 1) % order.size))).norm).sum

    val others = places.indices.tail
    val bestOfSecond = for ((second, done) <- others.zipWithIndex) yield {
      progress(done, others.size)
      others.filter(_ != second).permutations.map(rest => 0 +: second +: rest).minBy(length)
    }
    bestOfSecond.minBy(length).to(ArraySeq)
  }
}
