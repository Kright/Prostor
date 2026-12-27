package me.kright.prostor.importer

import me.kright.prostor.importer.files.{BlockUnpacker, ImageDecoder, TexelFile}
import me.kright.prostor.importer.leaves.CutOutCoverage
import me.kright.prostor.model.{SourceImage, StreamMemory, TexelFormat, TexelImage}

import java.lang.foreign.{Arena, MemorySegment}
import java.util.concurrent.{ConcurrentHashMap, ConcurrentLinkedQueue}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.jdk.CollectionConverters.*
import scala.util.Using
import scala.util.control.NonFatal

/**
 * Prepares each use once: one job decodes an image and makes its mips, others encode them by strips, the last of these hands the result to
 * the cache. A surface map waits for the normal map that widens its roughness: the job of the normals pushes it.
 *
 * @param uses   each with the place in the model that asks for it
 * @param memory gets the prepared images and nothing else
 * @param oneReady called when an image is, by its last job
 */
private final class ImageJobs(uses: Map[ImageUse, String], jobs: ImportJobs, scratch: ScratchArenas, cache: ImageCache | Null,
                              compress: Boolean, refusals: ImportRefusals, memory: Arena, oneReady: () => Unit) {
  private val prepared = ConcurrentHashMap[ImageUse, TexelImage]()
  /** hashed once, for all of the bytes are read for it */
  private val contents = ConcurrentHashMap[ImageUse, String]()
  private val notInCache = ConcurrentLinkedQueue[String]()

  /** once the jobs are done */
  def apply(use: ImageUse): TexelImage = prepared.get(use).nn

  def notes: ArraySeq[String] = ArraySeq.from(notInCache.asScala).sorted

  /** By the sizes alone, as RGBA8 without mips, but for what stays in its blocks: a small file may unpack into gigabytes. */
  def requireWithin(maxBytes: Long): Unit = {
    val sizes = mutable.HashMap.empty[SourceImage, (width: Int, height: Int)]
    val bytes = uses.iterator.map {
      case (ImageUse.Ready(image), _) => image.levels.map(_.byteSize).sum
      case (ImageUse.ReadyFile(image, _, _), _) if compress => image.bytes.byteSize
      case (use, place) =>
        val sources = use.givingSize.map(image => sizes.getOrElseUpdate(image, refusals.at(place)(ImageDecoder.size(image))))
        TexelFormat.Rgba8.byteSize(sources.map(_.width).max, sources.map(_.height).max)
    }.sum
    refusals.at(place = "")(require(bytes <= maxBytes, s"its images take $bytes bytes, the limit is $maxBytes: `maxImageBytes` of ImportSettings, and of ProstorApp"))
  }

  def push(): Unit = {
    val widened = ArraySeq.from(uses.keys).collect { case use: ImageUse.Surface if use.normals != null => use }.groupBy(_.normals.nn)
    uses.keys.foreach {
      case use: ImageUse.Ready => push(use)(take(use, TexelFile(use.image.width, use.image.height, use.image.format, use.image.levels)))
      case use: ImageUse.ReadyFile => push(use) {
        val file = TexelFile.open(use.name, use.image.bytes)
        val levels = if (use.isCutOut) file.levels.take(CutOutCoverage.levelCount(file.width, file.height)) else file.levels
        take(use, TexelFile(file.width, file.height, file.format, levels))
      }
      case use: ImageUse.Normals => push(use)(prepareNormals(use, widened.getOrElse(use, ArraySeq.empty)))
      case use: ImageUse.Surface if use.normals != null => // pushed by its normals
      case use => push(use)(if (!isInCache(use)) make(use, spread = null))
    }
  }

  private def push(use: ImageUse)(job: => Unit): Unit =
    jobs.push(placed(use)(job))

  private def placed(use: ImageUse)(job: => Unit): () => Unit =
    () => refusals.at(uses(use))(job)

  private def isInCache(use: ImageUse): Boolean = {
    val image = if (cache != null) cache.find(use, contentOf(use), use.format(compress))(using memory) else null
    if (image != null) isReady(use, image)
    image != null
  }

  private def contentOf(use: ImageUse): String = contents.computeIfAbsent(use, ImageCache.contentOf(_, use.format(compress)))

  private def isReady(use: ImageUse, image: TexelImage): Unit = {
    prepared.put(use, image)
    oneReady()
  }

  private def take(use: ImageUse, file: TexelFile): Unit = {
    val staysInBlocks = compress || !BlockUnpacker.canUnpack(file.format)
    val content = ImageCache.contentOf(use, if (staysInBlocks) file.format else TexelFormat.Rgba8)
    isReady(use, if (staysInBlocks) file.image(use.name, use.srgb, content)(using memory) else file.unpacked(use.name, use.srgb, content)(using memory))
  }

  private def prepareNormals(use: ImageUse.Normals, widened: ArraySeq[ImageUse.Surface]): Unit = {
    val surfaces = widened.filterNot(isInCache)
    val done = isInCache(use)
    if (!done || surfaces.nonEmpty) {
      val spreadMemory = scratch.open()
      val levelMemory = scratch.open()
      val (levels, spread) = Using.resource(Arena.ofShared()) { decoded =>
        val mips = NormalMips(ImageDecoder.decode(use.image)(using decoded), use.scale)(using spreadMemory)
        (MipChain.make(mips)(using levelMemory), mips.variance)
      }
      if (done) scratch.close(levelMemory) else encode(use, levels, levelMemory)
      jobs.push(surfaces.map(surface => placed(surface)(make(surface, spread))), last = () => scratch.close(spreadMemory))
    }
  }

  private def make(use: ImageUse, spread: NormalVariance | Null): Unit = {
    val levelMemory = scratch.open()
    val levels = Using.resource(Arena.ofShared()) { decoded =>
      val source = MipSources.of(use, spread)(using decoded)
      MipChain.make(source)(using levelMemory)
    }
    val kept = use match {
      case ImageUse.CutOut(_, threshold) => CutOutCoverage(threshold).keep(levels)
      case _ => levels
    }
    encode(use, kept, levelMemory)
  }

  /** @param levelMemory of the levels; it is closed when they are encoded */
  private def encode(use: ImageUse, levels: ArraySeq[Pixels], levelMemory: Arena): Unit = {
    def end(texels: ArraySeq[MemorySegment]): Unit = {
      scratch.close(levelMemory)
      keep(use, TexelImage(use.name, levels(0).width, levels(0).height, use.format(compress), use.srgb, texels, contentOf(use)))
    }

    if (compress) {
      val encoders = levels.map(BlockEncoder(_, use.format(compress))(using memory))
      val strips = for (encoder <- encoders; strip <- ArraySeq.range(0, encoder.stripCount)) yield () => encoder.encodeStrip(strip)
      jobs.push(strips, last = () => end(encoders.map(_.blocks)))
    } else {
      end(levels.map(level => StreamMemory.copy(level.memory)(using memory)))
    }
  }

  private def keep(use: ImageUse, image: TexelImage): Unit = {
    isReady(use, image)
    if (cache != null) {
      try {
        cache.store(image)
      } catch {
        case NonFatal(problem) => notInCache.add(s"image '${use.name}' is not in the cache: $problem")
      }
    }
  }
}
