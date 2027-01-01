package me.kright.prostor.importer

import me.kright.prostor.importer.cache.{CacheFiles, CacheKind, FileTurn, ModelSources, WrittenBeside}
import me.kright.prostor.model.*

import java.io.IOException
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.file.{Files, NoSuchFileException, Path}
import java.util.concurrent.{ConcurrentHashMap, Executor}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** Prepared models and their images in a folder. A model is a [[PackedModel]], named by the way from the folder to its file, by its key and by the settings, so an edited
 * one, and one of another version, takes the place of the one before; it is used while all files it was read from are what they were. Threads and processes may share the
 * folder.
 *
 * @param maxBytes the bound of all its files, for [[trim]]; of programs that share a folder the least one counts */
final class ModelCache(val folder: Path, maxBytes: Long = ModelCache.defaultBytes) {
  private val files = new CacheFiles(folder, maxBytes)
  val images: ImageCache = new ImageCache(folder.resolve(CacheKind.Image.folder), files.use)
  private val models: Path = folder.resolve(CacheKind.Model.folder)
  /** by the file that is made */
  private val turns = new ConcurrentHashMap[Path, FileTurn]()
  private val root: Path = folder.toAbsolutePath.normalize

  /** The prepared model of `source`, out of the cache or else read, prepared by [[ModelImport]] and put there. What cannot be read or prepared is a
   * `ModelException`; that a file of the cache is spoilt or cannot be written costs a note.
   *
   * @param settings a model is kept once for each that it was asked for with, whatever the limit
   * @param tell     as of [[ModelImport]]
   * @param needs    hears of each file of the model before it is looked at, whether the model comes out of the cache or is read
   * @param memory   of `Arena.ofShared` or `ofAuto`; all of the result lies there */
  def load(source: ModelSource, executor: Executor, settings: ImportSettings = ImportSettings(), tell: (Int, Int) => Unit = (_, _) => (), needs: Path => Unit = _ => ())
          (using memory: Arena): Model = {
    ModelImport.loadNatives()
    val sources = sourcesOf(source, settings)
    val problems = ArrayBuffer[String]()
    turnOf(source, settings).findOrMake(Option(find(source, settings, sources, executor, tell, needs, problems))) {
      val model = make(source, sources, executor, settings, tell, needs)
      try store(source, settings, model, sources) catch {
        case e: (IOException | RuntimeException) => problems += s"the prepared model is not in the cache: $e"
      }
      new Model(model.root, model.notes ++ problems)
    }
  }

  /** For a tool: [[load]] will find it. Nothing is done if it does already; a cache that cannot be written is an `IOException` here. */
  def prepare(source: ModelSource, executor: Executor, settings: ImportSettings = ImportSettings()): Unit =
    Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      val sources = sourcesOf(source, settings)
      turnOf(source, settings).findOrMake(Option(find(source, settings, sources, executor, (_, _) => (), needs = _ => (), problems = ArrayBuffer()))) {
        val model = make(source, sources, executor, settings, (_, _) => (), needs = _ => ())
        store(source, settings, model, sources)
        model
      }
    }

  /** The prepared model as a file, made first if it is not there: for who reads a part of it at a time. The images it names are there too. A cache that cannot be written is
   * an `IOException` here. */
  def open(source: ModelSource, executor: Executor, settings: ImportSettings = ImportSettings()): PackedModel = {
    val sources = sourcesOf(source, settings)
    def found: Option[PackedModel] = try Option(findPacked(source, settings, sources, executor, needs = _ => ())) catch { case _: (IOException | RuntimeException) => None }
    def whole: Option[PackedModel] = found.filter(_.head.images.forall(image => Files.exists(images.file(image.content))))
    turnOf(source, settings).findOrMake(whole) {
      ModelImport.loadNatives()
      Using.resource(Arena.ofShared()) { memory =>
        given Arena = memory
        val model = make(source, sources, executor, settings, (_, _) => (), needs = _ => ())
        // another program may have made it meanwhile, and reads it
        whole.getOrElse(store(source, settings, model, sources))
      }
    }
  }

  /** What was read of it is spoilt: [[open]] will make it anew, and those of its images that are not whole. A file that another program has put in its place stays. */
  def discard(packed: PackedModel): Unit = {
    val there = try Option(PackedModel.open(packed.file)) catch { case _: (IOException | RuntimeException) => None }
    if (there.exists(_.head.pieces == packed.head.pieces)) Files.deleteIfExists(packed.file)
  }

  /** Whether to call [[trim]]: when nobody waits for a model for the first time, and then with each 1/16 of the bound that was used more. */
  def isTrimDue(isQuiet: Boolean): Boolean = files.isTrimDue(isQuiet)

  /** Deletes the models and images used longest ago, if there are more bytes than the bound, but none that were used through this object, and nothing that
   * this cache has not made. To be called beside what matters: it lists the folder.
   *
   * @return null, or once a sentence for people: that the bound is too small for what is used */
  def trim(): String | Null = files.trim()

  /** where the prepared model of `source` is, or will be */
  def file(source: ModelSource, settings: ImportSettings = ImportSettings()): Path = {
    val names = ArraySeq(if (source.file == null) "" else String.valueOf(source.file.getFileName), source.key).filter(_.nonEmpty)
    val name = names.mkString("-").replaceAll("[^A-Za-z0-9._-]", "_").take(ModelCache.longestName)
    val print = ModelSources.sha256(MemorySegment.ofArray(s"${PackedModel.print(settings.meshlets)} ${place(source, settings)}".getBytes("UTF-8")))
    models.resolve(s"$name-${print.take(16)}.model")
  }

  private def turnOf(source: ModelSource, settings: ImportSettings): FileTurn = turns.computeIfAbsent(file(source, settings), _ => new FileTurn)

  /** of a model and those that come after it */
  private def place(source: ModelSource, settings: ImportSettings): String = {
    val way = if (source.file == null) "" else ModelSources.nameFrom(root, source.file)
    // no name of a file that anybody has reads like one with a key
    val which = if (source.key.isEmpty) way else s"$way\n${source.key}"
    s"$which, ${settings.print}"
  }

  private def key(source: ModelSource, settings: ImportSettings): String =
    if (source.version == 0) place(source, settings) else s"${place(source, settings)}, version ${source.version}"

  private def sourcesOf(source: ModelSource, settings: ImportSettings): ModelSources =
    new ModelSources(sourceFolder(source), stamps = ModelSources.stampsOf(file(source, settings)))

  /** what the names of its files begin from */
  private def sourceFolder(source: ModelSource): Path = if (source.file == null) root else source.file.getParent

  /** @param problems gets what is wrong with a file that is there
   *  @return null too if there is none, or one of other sources */
  private def find(source: ModelSource, settings: ImportSettings, sources: ModelSources, executor: Executor, tell: (Int, Int) => Unit, needs: Path => Unit,
                   problems: ArrayBuffer[String])(using Arena): Model | Null =
    try {
      val packed = findPacked(source, settings, sources, executor, needs)
      if (packed == null) null else packed.read(images, executor, tell)
    } catch {
      case _: NoSuchFileException => null
      case e: (IOException | RuntimeException) =>
        problems += s"its prepared file could not be used and is made anew: $e"
        null
    }

  /** @return null for one of other sources; a file that is not there is an exception */
  private def findPacked(source: ModelSource, settings: ImportSettings, sources: ModelSources, executor: Executor, needs: Path => Unit): PackedModel | Null = {
    files.use(file(source, settings))
    val packed = PackedModel.open(file(source, settings))
    if (packed != null) packed.head.sources.foreach(used => needs(sourceFolder(source).resolve(used.name)))
    if (packed == null || packed.head.key != key(source, settings) || !sources.are(packed.head.sources, executor)) null
    else {
      // all at once, before a trim beside it comes to one of them
      packed.head.images.foreach(image => files.use(images.file(image.content)))
      packed
    }
  }

  private def make(source: ModelSource, sources: ModelSources, executor: Executor, settings: ImportSettings, tell: (Int, Int) => Unit, needs: Path => Unit)(using Arena): Model =
    Using.resource(Arena.ofShared()) { raw =>
      ModelImport.prepare(source.read(new ModelFiles(needs, sources.open))(using raw), executor, settings, images, tell)
    }

  /** @return what was written, whatever another program puts in its place */
  private def store(source: ModelSource, settings: ImportSettings, model: Model, sources: ModelSources): PackedModel = {
    val file = source.file
    require(file == null || sources.hasOpened(file), s"the reader of $source did not open that file by its `ModelFiles`: a change of it would not be seen")

    val target = this.file(source, settings)
    val packed = WrittenBeside(target) { beside =>
      PackedModel.write(beside, model, key(source, settings), sources.all, images)
      PackedModel.open(beside).nn
    }
    files.use(target)
    sources.saveStamps(sources.all)
    packed.at(target)
  }
}

object ModelCache {
  /** 20 GB: some 200 of the models of 100 MB */
  val defaultBytes: Long = 20_000_000_000L

  /** what follows it in the names of files must fit into 255 bytes */
  private val longestName = 150
}
