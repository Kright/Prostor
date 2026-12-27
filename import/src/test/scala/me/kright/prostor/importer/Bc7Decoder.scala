package me.kright.prostor.importer

/** All eight modes, by the tables of the format's specification. */
object Bc7Decoder {
  private val modes = Array(
    Bc7Mode(subsets = 3, partitionBits = 4, colorBits = 4, endpointPBits = true, indexBits = 3),
    Bc7Mode(subsets = 2, partitionBits = 6, colorBits = 6, sharedPBits = true, indexBits = 3),
    Bc7Mode(subsets = 3, partitionBits = 6, colorBits = 5, indexBits = 2),
    Bc7Mode(subsets = 2, partitionBits = 6, colorBits = 7, endpointPBits = true, indexBits = 2),
    Bc7Mode(rotationBits = 2, selectionBits = 1, colorBits = 5, alphaBits = 6, indexBits = 2, secondIndexBits = 3),
    Bc7Mode(rotationBits = 2, colorBits = 7, alphaBits = 8, indexBits = 2, secondIndexBits = 2),
    Bc7Mode(colorBits = 7, alphaBits = 7, endpointPBits = true, indexBits = 4),
    Bc7Mode(subsets = 2, partitionBits = 6, colorBits = 5, alphaBits = 5, endpointPBits = true, indexBits = 2))

  private val weights = Map(
    2 -> Array(0, 21, 43, 64),
    3 -> Array(0, 9, 18, 27, 37, 46, 55, 64),
    4 -> Array(0, 4, 9, 13, 17, 21, 26, 30, 34, 38, 43, 47, 51, 55, 60, 64))

  private val twoSubsets = Array(
    0xcccc, 0x8888, 0xeeee, 0xecc8, 0xc880, 0xfeec, 0xfec8, 0xec80, 0xc800, 0xffec, 0xfe80, 0xe800, 0xffe8, 0xff00, 0xfff0, 0xf000,
    0xf710, 0x008e, 0x7100, 0x08ce, 0x008c, 0x7310, 0x3100, 0x8cce, 0x088c, 0x3110, 0x6666, 0x366c, 0x17e8, 0x0ff0, 0x718e, 0x399c,
    0xaaaa, 0xf0f0, 0x5a5a, 0x33cc, 0x3c3c, 0x55aa, 0x9696, 0xa55a, 0x73ce, 0x13c8, 0x324c, 0x3bdc, 0x6996, 0xc33c, 0x9966, 0x0660,
    0x0272, 0x04e4, 0x4e40, 0x2720, 0xc936, 0x936c, 0x39c6, 0x639c, 0x9336, 0x9cc6, 0x817e, 0xe718, 0xccf0, 0x0fcc, 0x7744, 0xee22)

  private val threeSubsets = Array(
    0xaa685050, 0x6a5a5040, 0x5a5a4200, 0x5450a0a8, 0xa5a50000, 0xa0a05050, 0x5555a0a0, 0x5a5a5050,
    0xaa550000, 0xaa555500, 0xaaaa5500, 0x90909090, 0x94949494, 0xa4a4a4a4, 0xa9a59450, 0x2a0a4250,
    0xa5945040, 0x0a425054, 0xa5a5a500, 0x55a0a0a0, 0xa8a85454, 0x6a6a4040, 0xa4a45000, 0x1a1a0500,
    0x0050a4a4, 0xaaa59090, 0x14696914, 0x69691400, 0xa08585a0, 0xaa821414, 0x50a4a450, 0x6a5a0200,
    0xa9a58000, 0x5090a0a8, 0xa8a09050, 0x24242424, 0x00aa5500, 0x24924924, 0x24499224, 0x50a50a50,
    0x500aa550, 0xaaaa4444, 0x66660000, 0xa5a0a5a0, 0x50a050a0, 0x69286928, 0x44aaaa44, 0x66666600,
    0xaa444444, 0x54a854a8, 0x95809580, 0x96969600, 0xa85454a8, 0x80959580, 0xaa141414, 0x96960000,
    0xaaaa1414, 0xa05050a0, 0xa0a5a5a0, 0x96000000, 0x40804080, 0xa9a8a9a8, 0xaaaaaa44, 0x2a4a5254)

  private val anchorOfTwo = Array(
    15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 2, 8, 2, 2, 8, 8, 15, 2, 8, 2, 2, 8, 8, 2, 2,
    15, 15, 6, 8, 2, 8, 15, 15, 2, 8, 2, 2, 2, 15, 15, 6, 6, 2, 6, 8, 15, 15, 2, 2, 15, 15, 15, 15, 15, 2, 2, 15)

  private val secondAnchorOfThree = Array(
    3, 3, 15, 15, 8, 3, 15, 15, 8, 8, 6, 6, 6, 5, 3, 3, 3, 3, 8, 15, 3, 3, 6, 10, 5, 8, 8, 6, 8, 5, 15, 15,
    8, 15, 3, 5, 6, 10, 8, 15, 15, 3, 15, 5, 15, 15, 15, 15, 3, 15, 5, 5, 5, 8, 5, 10, 5, 10, 8, 13, 15, 12, 3, 3)

  private val thirdAnchorOfThree = Array(
    15, 8, 8, 3, 15, 15, 3, 8, 15, 15, 15, 15, 15, 15, 15, 8, 15, 8, 15, 3, 15, 8, 15, 8, 3, 15, 6, 10, 15, 15, 10, 8,
    15, 3, 15, 10, 10, 8, 9, 10, 6, 15, 8, 15, 3, 6, 6, 8, 15, 3, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 3, 15, 15, 8)

  /** @return 16 packed texels */
  def decode(block: Array[Byte]): Array[Int] = {
    val modeIndex = Integer.numberOfTrailingZeros(block(0) & 0xFF)
    val mode = modes(modeIndex)
    val bits = BlockBits(block)
    bits.take(modeIndex + 1)
    val partition = bits.take(mode.partitionBits)
    val rotation = bits.take(mode.rotationBits)
    val swapIndices = bits.take(mode.selectionBits) == 1

    val endpoints = Array.fill(4)(new Array[Int](mode.subsets * 2))
    for (channel <- 0 until 4; bitCount = if (channel < 3) mode.colorBits else mode.alphaBits; e <- endpoints(channel).indices) {
      endpoints(channel)(e) = bits.take(bitCount)
    }
    val pBits =
      if (mode.endpointPBits) {
        Array.fill(mode.subsets * 2)(bits.take(1))
      } else if (mode.sharedPBits) {
        Array.fill(mode.subsets)(bits.take(1)).flatMap(p => Array(p, p))
      } else {
        Array.empty[Int]
      }
    for (channel <- 0 until 4; e <- endpoints(channel).indices) {
      endpoints(channel)(e) = widened(endpoints(channel)(e), if (channel < 3) mode.colorBits else mode.alphaBits, pBits.lift(e))
    }

    val subsets = Array.tabulate(16)(subset(mode, partition, _))
    val anchors = mode.subsets match {
      case 1 => Set(0)
      case 2 => Set(0, anchorOfTwo(partition))
      case _ => Set(0, secondAnchorOfThree(partition), thirdAnchorOfThree(partition))
    }
    val first = Array.tabulate(16)(i => bits.take(if (anchors(i)) mode.indexBits - 1 else mode.indexBits))
    val second = if (mode.secondIndexBits == 0) first else Array.tabulate(16)(i => bits.take(if (i == 0) mode.secondIndexBits - 1 else mode.secondIndexBits))
    val firstWeights = first.map(weights(mode.indexBits))
    val secondWeights = if (mode.secondIndexBits == 0) firstWeights else second.map(weights(mode.secondIndexBits))
    val (colorWeights, alphaWeights) = if (swapIndices) (secondWeights, firstWeights) else (firstWeights, secondWeights)

    Array.tabulate(16) { i =>
      val channels = Array.tabulate(4) { channel =>
        val weight = if (channel < 3) colorWeights(i) else alphaWeights(i)
        val low = endpoints(channel)(subsets(i) * 2)
        val high = endpoints(channel)(subsets(i) * 2 + 1)
        ((64 - weight) * low + weight * high + 32) >> 6
      }
      if (rotation > 0) {
        val alpha = channels(3)
        channels(3) = channels(rotation - 1)
        channels(rotation - 1) = alpha
      }
      Pixels.pack(channels(0), channels(1), channels(2), channels(3))
    }
  }

  private def subset(mode: Bc7Mode, partition: Int, i: Int): Int =
    mode.subsets match {
      case 1 => 0
      case 2 => twoSubsets(partition) >> i & 1
      case _ => threeSubsets(partition) >>> 2 * i & 3
    }

  private def widened(value: Int, bitCount: Int, pBit: Option[Int]): Int =
    if (bitCount == 0) {
      255
    } else {
      val bits = bitCount + pBit.size
      val exact = pBit.fold(value)(p => value << 1 | p) << 8 - bits
      exact | exact >> bits
    }
}
