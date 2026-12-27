package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.OctahedralNormal
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq
import scala.util.Random

final case class Direction(at: Pga3dVector, before: Int) derives GpuStruct

final case class PackedDirection(bits: Int) derives GpuStruct

class OctahedralSuite extends GlslDeviceSuite {
  private val random = new Random(5)
  private val directions = ArraySeq.fill(20_000)((random.nextGaussian(), random.nextGaussian(), random.nextGaussian())) ++
    ArraySeq((1.0, 0.0, 0.0), (-1.0, 0.0, 0.0), (0.0, 1.0, 0.0), (0.0, -1.0, 0.0), (0.0, 0.0, 1.0), (0.0, 0.0, -1.0))

  deviceTest("a normal and a tangent are unpacked as OctahedralNormal of prostor-model does it, the sign of the bitangent too") {
    val normals = directions.map((x, y, z) => OctahedralNormal.pack(x, y, z))
    val foundNormals = answers(normals.map(PackedDirection(_)), "vec4(unpackedNormal(from.bits), 0.0)", ViewGlsl.octahedral)
    for ((bits, answer) <- normals.zip(foundNormals)) {
      assert((answer.xyz - OctahedralNormal.unpack(bits)).norm < 4e-7, s"${bits.toHexString}")
    }

    val tangents = directions.zipWithIndex.map { case ((x, y, z), i) => OctahedralNormal.packTangent(x, y, z, if (i % 2 == 0) 1 else -1) }
    val foundTangents = answers(tangents.map(PackedDirection(_)), "unpackedTangent(from.bits)", ViewGlsl.octahedral)
    for ((bits, answer) <- tangents.zip(foundTangents)) {
      assert((answer.xyz - OctahedralNormal.unpackTangent(bits)).norm < 4e-7, s"${bits.toHexString}")
      assert(answer.w == OctahedralNormal.unpackSign(bits))
    }
  }

  deviceTest("a direction of any length is packed as OctahedralNormal does it, within a step; a tangent keeps the sign it had, and no direction is +z") {
    def far(found: Pga3dVector, expected: Pga3dVector): Double = (found - expected).norm

    val given_ = directions.zipWithIndex.map { case ((x, y, z), i) => Direction(Pga3dVector(x, y, z) * (0.01 + i % 7), before = if (i % 2 == 0) 0x12345678 else 0x92345678) }
    val pieces = ArraySeq(ViewGlsl.octahedralPacking, ViewGlsl.octahedral)
    val normals = shaded[Direction, Int](given_, "int(packedNormal(from.at))", pieces *)
    val tangents = shaded[Direction, Int](given_, "int(packedTangent(from.at, uint(from.before)))", pieces *)
    for (i <- given_.indices) {
      val (x, y, z) = directions(i)
      assert(far(OctahedralNormal.unpack(normals(i)), OctahedralNormal.unpack(OctahedralNormal.pack(x, y, z))) < 1.5e-4)
      assert(far(OctahedralNormal.unpackTangent(tangents(i)), OctahedralNormal.unpackTangent(OctahedralNormal.packTangent(x, y, z, 1))) < 3e-4)
      assert(OctahedralNormal.unpackSign(tangents(i)) == (if (i % 2 == 0) 1 else -1))
    }
    val none = shaded[Direction, Int](ArraySeq(Direction(Pga3dVector.zero, 0)), "int(packedNormal(from.at))", pieces *)
    assert(none.map(OctahedralNormal.unpack) == ArraySeq(Pga3dVector(0, 0, 1)))
  }
}
