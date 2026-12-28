package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.CStructs.offset
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.PaddingLayout
import scala.io.Source
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** `layouts.txt` is written by `tools/acoustics-natives`, out of the headers and by both compilers. */
class CStructsSuite extends AnyFunSuite {
  private val ofHeaders = Using.resource(Source.fromInputStream(getClass.getResourceAsStream("layouts.txt")))(_.getLines().map { line =>
    val Array(name, value) = line.split(' '): @unchecked
    name -> value.toLong
  }.toMap)

  test("structures have the fields, the offsets and the sizes of the headers") {
    val ours = for (struct <- CStructs.all; name = struct.name.get) yield {
      val fields = struct.memberLayouts.asScala.toSeq.collect { case field if !field.isInstanceOf[PaddingLayout] => field.name.get }
      fields.map(field => s"$name.$field" -> struct.offset(field)) :+ (s"$name.size" -> struct.byteSize)
    }
    assert(ours.flatten.toMap == ofHeaders.filterNot(_._1.startsWith("value.")))
  }

  test("numbers of the headers are those that are passed") {
    val expected = Map("STEAMAUDIO_VERSION" -> PhononLibrary.version.toLong, "IPL_SIMDLEVEL_AVX2" -> PhononContext.avx2.toLong, "IPL_HRTFTYPE_DEFAULT" -> 0L, "IPL_HRTFNORMTYPE_NONE" -> 0L,
      "IPL_HRTFINTERPOLATION_NEAREST" -> PhononHead.nearest.toLong, "IPL_HRTFINTERPOLATION_BILINEAR" -> PhononHead.bilinear.toLong, "IPL_STATUS_SUCCESS" -> 0L,
      "IPL_SCENETYPE_DEFAULT" -> 0L, "IPL_SIMULATIONFLAGS_REFLECTIONS" -> PhononSimulator.reflections.toLong, "IPL_REFLECTIONEFFECTTYPE_CONVOLUTION" -> 0L,
      "IPL_DISTANCEATTENUATIONTYPE_DEFAULT" -> 0L, "IPL_AIRABSORPTIONTYPE_DEFAULT" -> 0L)
    assert(ofHeaders.collect { case (s"value.$name", value) => name -> value } == expected)
  }
}
