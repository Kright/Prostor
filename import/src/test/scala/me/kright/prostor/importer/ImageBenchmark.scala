package me.kright.prostor.importer

import me.kright.prostor.importer.files.{ImageDecoder, Ktx2Reader, KtxTexture}
import me.kright.prostor.importer.leaves.CutOutCoverage
import me.kright.prostor.model.{EncodedImage, TexelFormat, TexelImage}

import java.lang.foreign.{Arena, MemorySegment}
import java.nio.file.{Files, Path}
import java.util.concurrent.{Callable, Executors}
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** Times of one image of each kind on one thread. Arguments: a colour map as JPEG, a normal map as JPEG, any PNG. */
object ImageBenchmark {
  def main(args: Array[String]): Unit =
    Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory.nn
      val Array(colorFile, normalFile, pngFile) = args.map(path => EncodedImage(path, Files.readAllBytes(Path.of(path)).nn))
      measure("decode JPEG", rounds = 40)(ImageDecoder.decode(colorFile))
      measure("decode PNG", rounds = 40)(ImageDecoder.decode(pngFile))

      val colors = ImageDecoder.decode(colorFile)
      val normals = ImageDecoder.decode(normalFile)
      println(s"${colors.width} × ${colors.height}, normals ${normals.width} × ${normals.height}")
      val normalMips = NormalMips(normals, scale = 1)
      val normalLevels = MipChain.make(normalMips)
      val colorLevels = MipChain.make(ColorMips(colors, opaque = true))

      measure("mips of an opaque colour", rounds = 40)(MipChain.make(ColorMips(colors, opaque = true)))
      measure("mips of a cut-out", rounds = 40) {
        val levels = MipChain.make(ColorMips(colors, opaque = false))
        CutOutCoverage(0.5).keep(levels)
      }
      measure("mips of normals", rounds = 40)(MipChain.make(NormalMips(normals, scale = 1)))
      measure("mips of a surface", rounds = 40)(MipChain.make(SurfaceMips(colors, 0.5, colors, 1, normalMips.variance)))
      measure("mips of data", rounds = 40)(MipChain.make(DataMips(colors)))

      measure("BC7, level 0", rounds = 5)(encode(colorLevels(0), TexelFormat.Bc7))
      measure("BC7, all levels", rounds = 5)(colorLevels.map(encode(_, TexelFormat.Bc7)))
      measure("BC5, level 0", rounds = 20)(encode(normalLevels(0), TexelFormat.Bc5))
      measure("BC5, all levels", rounds = 20)(normalLevels.map(encode(_, TexelFormat.Bc5)))
      Using.resource(Executors.newFixedThreadPool(8).nn) { threads =>
        measure("BC7, all levels, 8 threads", rounds = 10) {
          val encoders = colorLevels.map(BlockEncoder(_, TexelFormat.Bc7))
          val jobs = for (encoder <- encoders; strip <- 0 until encoder.stripCount) yield (() => encoder.encodeStrip(strip)): Callable[Unit]
          threads.invokeAll(jobs.asJava).nn.forEach(_.get)
        }
      }

      val image = TexelImage("wall", colors.width, colors.height, TexelFormat.Bc7, srgb = true, colorLevels.map(encode(_, TexelFormat.Bc7)))
      val file = Files.createTempFile("prostor", ".ktx2").nn
      measure("write KTX2", rounds = 20)(KtxTexture.write(image, file))
      val bytes = Files.readAllBytes(file).nn
      measure("read KTX2", rounds = 20)(Ktx2Reader.read("wall", MemorySegment.ofArray(bytes).nn))
      Files.delete(file)
    }

  private def encode(level: Pixels, format: TexelFormat)(using Arena): MemorySegment = {
    val encoder = BlockEncoder(level, format)
    encoder.encodeAll()
    encoder.blocks
  }

  private def measure(name: String, rounds: Int)(action: Arena ?=> Any): Unit = {
    val times = for (_ <- 0 until rounds) yield {
      Using.resource(Arena.ofShared()) { memory =>
        val start = System.nanoTime()
        action(using memory.nn)
        (System.nanoTime() - start) / 1e6
      }
    }
    val warm = times.drop(rounds / 2).sorted
    println(f"$name%-28s first ${times.head}%7.1f ms, then ${warm(warm.size / 2)}%7.1f ms (${warm.head}%.1f to ${warm.last}%.1f)")
  }
}
