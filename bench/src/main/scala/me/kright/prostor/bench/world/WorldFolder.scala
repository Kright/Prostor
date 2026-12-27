package me.kright.prostor.bench.world

import me.kright.prostor.importer.{ModelCache, ModelImport}
import me.kright.prostor.loading.ModelReaders
import me.kright.prostor.model.Model

import java.io.IOException
import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import java.util.concurrent.{ConcurrentLinkedQueue, Executors, ForkJoinPool, TimeUnit}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** The files of a [[WorldMap]], made once and kept: one world at a time, so another seed or [[WorldFolder.version]] takes the place of the one before.
 *
 * @param root of the cache of the bench, for worlds alone */
final class WorldFolder(root: Path, map: WorldMap, tell: String => Unit) {
  private val folder = root.resolve(s"${WorldFolder.version}-${map.seed}")
  private val files = new GltfFiles(folder)
  /** of this world alone, for the one that programs share has a bound, and a world would push the models of others out */
  val prepared: Path = folder.resolve("prepared")

  /** of a tile, or of a model of [[WorldKit]] */
  def fileOf(name: String): Path = files.fileOf(name)

  /** of the files alone, without what is [[prepared]] */
  def bytes: Long = WorldFolder.sizes(folder).sum

  /** some minutes of all processors at the first time */
  def makeIfAbsent(): Unit = {
    val whole = folder.resolve("whole")
    if (!Files.exists(whole)) {
      forgetOthers()
      val free = Files.getFileStore(folder).getUsableSpace
      if (free < 3 * WorldFolder.mostBytes) throw new IllegalStateException(s"$folder needs ${2 * WorldFolder.mostBytes >> 30} GB at most, and ${free >> 30} GB are free: the disk is left alone")
      val began = System.nanoTime()
      make()
      Files.writeString(whole, "")
      tell(f"the world is made in ${(System.nanoTime() - began) / 1e9}%.0f s: ${bytes / 1e9}%.1f GB in $folder")
    }
    prepare()
  }

  /** what `app.load` would do at the first load, so that all runs measure the later ones; anew for another version of the engine's format */
  private def prepare(): Unit = {
    val cache = new ModelCache(prepared, WorldFolder.mostBytes)
    val readers = new ModelReaders()
    val names = (WorldKit.trees :+ WorldKit.post) ++ map.tiles.map(_.name)
    val absent = names.filter(name => !Files.exists(cache.file(readers.source(fileOf(name)))))
    if (absent.nonEmpty) {
      val began = System.nanoTime()
      for (name <- absent) cache.prepare(readers.source(fileOf(name)), ForkJoinPool.commonPool)
      // of older versions of the format
      cache.trim()
      tell(f"${absent.size} models are prepared in ${(System.nanoTime() - began) / 1e9}%.0f s: ${WorldFolder.treeBytes(prepared) / 1e9}%.1f GB in $prepared")
    }
  }

  private def make(): Unit = Using.resource(Arena.ofShared()) { memory =>
    val shared = new SharedMaterials(side = 1024, compress = true, ForkJoinPool.commonPool)(using memory)
    val tiles = new TileModels(map, shared, side = 1024)
    for ((name, model) <- WorldKit.models(using memory)) files.write(name, withVersions(model)(using memory))
    val failures = new ConcurrentLinkedQueue[Throwable]()
    val written = new java.util.concurrent.atomic.AtomicInteger()
    // a tile holds 50 MB of texels while it is made
    val makers = Executors.newFixedThreadPool(8)
    for (tile <- map.tiles) makers.execute { () =>
      if (failures.isEmpty) try {
        Using.resource(Arena.ofShared())(own => files.write(tile.name, withVersions(tiles(tile)(using own))(using own)))
        val count = written.incrementAndGet()
        if (count % 48 == 0) {
          tell(s"tile $count of ${map.tiles.size}")
          if (bytes > WorldFolder.mostBytes) throw new IOException(s"$folder has over ${WorldFolder.mostBytes >> 30} GB")
        }
      } catch { case e: Throwable => failures.add(e) }
    }
    makers.shutdown()
    makers.awaitTermination(1, TimeUnit.HOURS)
    if (!failures.isEmpty) throw failures.peek
  }

  private def withVersions(model: Model)(using Arena): Model = ModelImport.prepare(model, ForkJoinPool.commonPool)

  private def forgetOthers(): Unit = Using.resource(Files.list(root)) { found =>
    for (other <- found.iterator.asScala.toArray if Files.isDirectory(other)) {
      // what is in a folder comes after it
      for (file <- WorldFolder.tree(other).reverseIterator if !file.equals(folder)) Files.delete(file)
    }
  }
}


object WorldFolder {
  /** to be raised with every change of what is made */
  val version = 1
  /** of the files, and of what is prepared from them once more */
  val mostBytes: Long = 8L << 30

  private def tree(folder: Path): ArraySeq[Path] = Using.resource(Files.walk(folder))(found => ArraySeq.from(found.iterator.asScala))

  private def treeBytes(folder: Path): Long = tree(folder).iterator.filter(Files.isRegularFile(_)).map(Files.size).sum

  private def sizes(folder: Path): ArraySeq[Long] =
    Using.resource(Files.list(folder))(files => ArraySeq.from(files.iterator.asScala.filter(Files.isRegularFile(_)).map(file => try Files.size(file) catch { case _: IOException => 0L })))
}
