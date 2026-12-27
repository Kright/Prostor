package me.kright.prostor.importer

import me.kright.prostor.importer.files.ImageDecoder
import me.kright.prostor.importer.leaves.CutOutCoverage
import me.kright.prostor.model.TexelFormat
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}
import java.util.concurrent.{Callable, Executors}
import scala.jdk.CollectionConverters.*
import scala.util.Using

class ImagesOnThreadsSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  test("images prepared at once on 16 threads are those prepared one by one") {
    val names = Seq("photograph.jpg", "normals.jpg", "rgba8.png", "gray16.png", "palette4-alpha.png", "ycbcr-420.jpg")
    val alone = names.map(prepare)
    val jobs = for (_ <- 0 until 10; name <- names) yield (() => prepare(name)): Callable[Seq[MemorySegment]]
    val together = Using.resource(Executors.newFixedThreadPool(16).nn)(_.invokeAll(jobs.asJava).nn.asScala.map(_.get.nn).toSeq)
    for ((levels, i) <- together.zipWithIndex) {
      assert(levels.zip(alone(i % names.size)).forall(_.mismatch(_) == -1), names(i % names.size))
    }
  }

  private def prepare(name: String): Seq[MemorySegment] = {
    val pixels = ImageDecoder.decode(TestImages.encoded(s"images/$name"))
    val normals = NormalMips(pixels, scale = 0.8)
    val ofNormals = MipChain.make(normals)
    val ofColors = MipChain.make(ColorMips(pixels, opaque = false))
    CutOutCoverage(0.5).keep(ofColors)
    val ofSurface = MipChain.make(SurfaceMips(pixels, 0.7, null, 1, normals.variance))
    val sources = ofNormals.map(_ -> TexelFormat.Bc5) ++ (ofColors ++ ofSurface).map(_ -> TexelFormat.Bc7)
    for ((level, format) <- sources) yield {
      val encoder = BlockEncoder(level, format)
      encoder.encodeAll()
      encoder.blocks
    }
  }
}
