package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.files.KtxTexture
import me.kright.prostor.model.TexelFormat
import org.lwjgl.stb.STBDXT.nstb_compress_bc5_block

import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.{Arena, MemorySegment}
import java.lang.ref.Reference
import scala.util.Using

/**
 * Compresses one level by strips, each by itself: on any threads and in any order the bytes are the same.
 *
 * @param format BC7 takes four channels, BC5 red and green
 */
final class BlockEncoder(val pixels: Pixels, val format: TexelFormat)(using arena: Arena) {
  require(format == TexelFormat.Bc7 || format == TexelFormat.Bc5, s"$format has no blocks to encode")

  /** filled when all strips are done */
  val blocks: MemorySegment = arena.allocate(format.byteSize(pixels.width, pixels.height), format.blockBytes)

  val stripCount: Int = Math.ceilDiv(pixels.height, BlockEncoder.stripRows)

  def encodeStrip(strip: Int): Unit = {
    val top = strip * BlockEncoder.stripRows
    val rows = Math.min(pixels.height - top, BlockEncoder.stripRows)
    val target = blocks.asSlice(format.byteSize(pixels.width, top), format.byteSize(pixels.width, rows))
    if (format == TexelFormat.Bc7) encodeBc7(top, rows, target) else encodeBc5(top, rows, target)
  }

  def encodeAll(): Unit =
    for (strip <- FastRange(stripCount)) encodeStrip(strip)

  private def encodeBc7(top: Int, rows: Int, target: MemorySegment): Unit =
    Using.resource(KtxTexture(pixels.width, rows, TexelFormat.Rgba8, srgb = false, levelCount = 1)) { texture =>
      texture.level(0).copyFrom(pixels.rows(top, rows))
      texture.compressToBc7()
      target.copyFrom(texture.level(0))
    }

  private def encodeBc5(top: Int, rows: Int, target: MemorySegment): Unit =
    Using.resource(Arena.ofConfined()) { scratch =>
      val block = scratch.allocate(16 * 2)
      for (blockY <- FastRange(Math.ceilDiv(rows, 4)); blockX <- FastRange(Math.ceilDiv(pixels.width, 4))) {
        for (i <- FastRange(16)) {
          val texel = pixels(Math.min(blockX * 4 + i % 4, pixels.width - 1), Math.min(top + blockY * 4 + i / 4, pixels.height - 1))
          block.set(JAVA_BYTE, i * 2L, Pixels.red(texel).toByte)
          block.set(JAVA_BYTE, i * 2L + 1, Pixels.green(texel).toByte)
        }
        val index = blockY.toLong * Math.ceilDiv(pixels.width, 4) + blockX
        nstb_compress_bc5_block(target.address + index * format.blockBytes, block.address)
      }
      Reference.reachabilityFence(target)
    }
}

object BlockEncoder {
  /** a multiple of 4: no block is cut */
  val stripRows = 256
}
