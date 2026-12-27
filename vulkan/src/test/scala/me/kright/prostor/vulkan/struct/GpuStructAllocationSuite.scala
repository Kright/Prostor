package me.kright.prostor.vulkan.struct

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

class GpuStructAllocationSuite extends AnyFunSuite {
  private val writer = new BumpWriter(Arena.ofAuto().nn.allocate(4096, 16).nn)
  private val origin = Pga3dPoint(1, 2, 3)

  test("a wrapper that is inline allocates nothing for three types in turn, one by one and in bulk, however many are in one method") {
    val frames = 10_000
    val rounds = Iterator.continually {
      ThreadAllocations.during {
        for (k <- FastRange(frames)) {
          frame(k)
        }
      }.toDouble / frames
    }
    val untilWarm = rounds.take(50).takeWhile(_ >= 1).toSeq
    assert(untilWarm.size < 50, s"bytes a frame of 66 records: $untilWarm")
  }

  test("structures, vectors and paddings written in the call are never made: nothing is allocated before the JVM has compiled a thing") {
    val segment = Arena.ofAuto().nn.allocate(GpuStruct.sizeOf[Padded], 16).nn
    def write(x: Double): Unit = GpuStruct.write(Padded(1f, Pad(), LinearRgb(x, x, x), Pad(), 5, Pad(), Uv(x, x), 8, Pad()), segment, 0)
    def writeDefault(x: Int): Unit = GpuStruct.write(CullPush(GpuAddress(x), GpuOutput(x), GpuOutput(x), total = x), segment, 0)
    def writeMade(x: Double): Unit = {
      val made = Padded(1f, Pad(), LinearRgb(x, x, x), Pad(), 5, Pad(), Uv(x, x), 8, Pad())
      GpuStruct.write(made, segment, 0)
    }

    write(1)
    writeDefault(1)
    writeMade(1)
    val (ofWritten, ofDefault, ofMade) = (ThreadAllocations.during(write(2)), ThreadAllocations.during(writeDefault(2)), ThreadAllocations.during(writeMade(2)))
    assert(ofWritten == 0 && ofDefault == 0 && ofMade > 0, s"$ofWritten, $ofDefault, $ofMade bytes")
  }

  private def frame(k: Int): Unit = {
    writer.end = 0
    writer.write(CullPush(GpuAddress(k), GpuOutput(k + 1L), GpuOutput(k + 2L), total = k))
    writer.write(ObjectRecord(IVec3(k, 2, 3), k, Pga3dPoint(k, 1, 2) - origin, 2f, Pga3dRotor(1, 0, 0, k)))
    writer.write(PointRecord(Pga3dPoint(k, 1, 2), 3f))
    writer.writeAll(20)(i => ObjectRecord(IVec3(i, k, 3), i, Pga3dPoint(i, k, 2) - origin, 2f, Pga3dRotor(1, 0, 0, i)))
    writer.writeAll(20)(i => PointRecord(Pga3dPoint(i, k, 2), 3f))
    writer.writeAll(20)(i => Range(i, k))
    writer.write(CullPush(GpuAddress(k), GpuOutput(k + 1L), GpuOutput(k + 2L), total = k))
    writer.write(ObjectRecord(IVec3(k, 2, 3), k, Pga3dPoint(k, 1, 2) - origin, 2f, Pga3dRotor(1, 0, 0, k)))
    writer.write(PointRecord(Pga3dPoint(k, 1, 2), 3f))
  }
}
