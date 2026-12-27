package me.kright.prostor.model

enum TexelFormat(val blockSide: Int, val blockBytes: Int) derives CanEqual {
  case Rgba8 extends TexelFormat(blockSide = 1, blockBytes = 4)
  /** a texel is there or not */
  case Bc1 extends TexelFormat(blockSide = 4, blockBytes = 8)
  case Bc2 extends TexelFormat(blockSide = 4, blockBytes = 16)
  case Bc3 extends TexelFormat(blockSide = 4, blockBytes = 16)
  case Bc5 extends TexelFormat(blockSide = 4, blockBytes = 16)
  case Bc7 extends TexelFormat(blockSide = 4, blockBytes = 16)

  def byteSize(width: Int, height: Int): Long =
    Math.ceilDiv(width, blockSide).toLong * Math.ceilDiv(height, blockSide) * blockBytes
}
