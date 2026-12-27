package me.kright.prostor.vulkan.struct

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.flatarray.FlatView.*
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dBivector, Pga3dMotor, Pga3dVector}

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}
import scala.util.Random

/** `GpuArray.setAll` against the same loop by hand; the ways take turns, so other programs disturb both alike. */
object GpuArrayBenchmark {
  private val records = 100_000
  private val rounds = 1000

  def main(args: Array[String]): Unit = {
    val random = new Random(42)

    def coordinate(): Double = random.nextDouble() * 4000 - 2000

    val poses = Seq.fill(records)(Pga3dBivector(coordinate(), coordinate(), coordinate(), random.nextGaussian()).exp).to(FlatArray)
    given Arena = Arena.ofAuto().nn
    val derived = GpuArray.allocate[ObjectRecord](records)
    val byHand = GpuArray.allocate[ObjectRecord](records)
    val ways = Seq("setAll" -> (() => writeDerived(poses, derived)), "by hand" -> (() => writeByHand(poses, byHand.segment)))

    val measured = Seq.fill(rounds)(ways.map((_, write) => measure(write))).drop(rounds / 2).transpose
    require(derived.segment.mismatch(byHand.segment) == -1, "the ways write different bytes")
    for (((name, _), rows) <- ways.zip(measured)) {
      val times = rows.map(_.nsPerRecord).sorted
      println(f"$name%-8s ${times(times.size / 2)}%5.2f ns a record (p10 ${times(times.size / 10)}%5.2f, p90 ${times(times.size * 9 / 10)}%5.2f), " +
        s"${rows.map(_.allocatedBytes).sum / rows.size} bytes allocated a pass")
    }
  }

  private def measure(write: () => Unit): Pass = {
    val start = System.nanoTime()
    val allocated = ThreadAllocations.during(write())
    Pass((System.nanoTime() - start).toDouble / records, allocated)
  }

  private def writeDerived(poses: FlatArray[Pga3dMotor], to: GpuArray[ObjectRecord]): Unit = {
    to.setAll { i =>
      val pose = poses(i)
      val place = pose.origin
      ObjectRecord(IVec3(floor(place.x), floor(place.y), floor(place.z)), mesh = i,
        Pga3dVector(place.x - floor(place.x), place.y - floor(place.y), place.z - floor(place.z)), radius = 1, pose.toRotorUnsafe)
    }
  }

  private def writeByHand(poses: FlatArray[Pga3dMotor], to: MemorySegment): Unit = {
    for (i <- FastRange(poses.size)) {
      val pose = poses(i)
      val place = pose.origin
      val at = i * 48L
      to.set(ValueLayout.JAVA_INT, at, floor(place.x))
      to.set(ValueLayout.JAVA_INT, at + 4, floor(place.y))
      to.set(ValueLayout.JAVA_INT, at + 8, floor(place.z))
      to.set(ValueLayout.JAVA_INT, at + 12, i)
      to.set(ValueLayout.JAVA_FLOAT, at + 16, (place.x - floor(place.x)).toFloat)
      to.set(ValueLayout.JAVA_FLOAT, at + 20, (place.y - floor(place.y)).toFloat)
      to.set(ValueLayout.JAVA_FLOAT, at + 24, (place.z - floor(place.z)).toFloat)
      to.set(ValueLayout.JAVA_FLOAT, at + 28, 1f)
      to.set(ValueLayout.JAVA_FLOAT, at + 32, pose.s.toFloat)
      to.set(ValueLayout.JAVA_FLOAT, at + 36, pose.xy.toFloat)
      to.set(ValueLayout.JAVA_FLOAT, at + 40, pose.xz.toFloat)
      to.set(ValueLayout.JAVA_FLOAT, at + 44, pose.yz.toFloat)
    }
  }

  private def floor(x: Double): Int = Math.floor(x).toInt
}


private final case class Pass(nsPerRecord: Double, allocatedBytes: Long)
