package me.kright.prostor.importer.cache

import me.kright.prostor.importer.{ByteBuffers, ImportJobs, given}
import me.kright.prostor.model.FileMemory

import java.io.IOException
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.file.{Files, NoSuchFileException, Path}
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/** The files that a model is read from, known by their bytes. Those that have not changed since they were hashed are not read again: a file of
 * stamps beside the prepared model says so. Without it they are only hashed once more.
 *
 * @param folder that their names begin from, whole
 * @param stamps the file of stamps */
private[importer] final class ModelSources(folder: Path, stamps: Path) {
  /** what was hashed before this moment and changed after it is not known */
  private val beganMs = System.currentTimeMillis
  private val known = mutable.LinkedHashSet[StampedSource]() ++= readStamps()
  private val opened = mutable.LinkedHashSet[SourceFile]()

  /** those that [[open]] was told of */
  def all: ArraySeq[SourceFile] = synchronized(opened.to(ArraySeq))

  def hasOpened(file: Path): Boolean = all.exists(_.name == ModelSources.nameFrom(folder, file))

  /** @param bytes that were read from the file */
  def open(file: Path, bytes: MemorySegment): Unit = {
    val source = SourceFile(ModelSources.nameFrom(folder, file), ModelSources.sha256(bytes))
    synchronized(opened += source)
    remember(source, FileStamp.of(file))
  }

  /** whether the files are what they were, by their stamps or else by their bytes */
  def are(sources: ArraySeq[SourceFile], executor: Executor): Boolean = try {
    val changed = sources.map(source => StampedSource(source, FileStamp.of(folder.resolve(source.name)))).filterNot(known.contains)
    val jobs = new ImportJobs(executor)
    val different = new AtomicBoolean
    changed.foreach { stamped =>
      jobs.push(() => if (!different.get) {
        val source = stamped.source
        val sha256 = Using.resource(Arena.ofConfined())(memory => ModelSources.sha256(FileMemory.read(folder.resolve(source.name))(using memory)))
        if (sha256 == source.sha256) remember(source, stamped.stamp) else different.set(true)
      })
    }
    jobs.run()
    if (!different.get && changed.nonEmpty) saveStamps(sources)
    !different.get
  } catch {
    case _: NoSuchFileException => false
  }

  /** It is a help: that it cannot be written is no failure. */
  def saveStamps(sources: ArraySeq[SourceFile]): Unit = try {
    val ofThese = synchronized(known.filter(stamped => sources.contains(stamped.source)).to(ArraySeq))
    WrittenBeside(stamps)(file => Using.resource(Files.newOutputStream(file))(ModelSources.block.write(ofThese, _)))
  } catch {
    case _: IOException => ()
  }

  private def remember(source: SourceFile, stamp: FileStamp): Unit = synchronized {
    known.filterInPlace(_.source.name != source.name)
    if (stamp.isOlderThan(beganMs)) known += StampedSource(source, stamp)
  }

  private def readStamps(): ArraySeq[StampedSource] = try {
    val read = Using.resource(Files.newInputStream(stamps))(ModelSources.block.read)
    if (read == null) ArraySeq.empty else read.value
  } catch {
    case _: IOException | _: RuntimeException => ArraySeq.empty
  }
}


private[importer] object ModelSources {
  /** the first bytes of a file of stamps */
  val signature = "PRSTAMPS"

  private val block = new SealedBlock[ArraySeq[StampedSource]](signature, version = 1)

  def stampsOf(prepared: Path): Path = prepared.resolveSibling(s"${prepared.getFileName}.stamps")

  /** the way from `folder` to `file`, with slashes; whole if there is none, on another drive */
  def nameFrom(folder: Path, file: Path): String = {
    val whole = file.toAbsolutePath.normalize
    val name = try folder.relativize(whole) catch { case _: IllegalArgumentException => whole }
    name.toString.replace(file.getFileSystem.getSeparator, "/")
  }

  def sha256(bytes: MemorySegment): String = {
    val digest = MessageDigest.getInstance("SHA-256")
    ByteBuffers.of(bytes).foreach(digest.update(_))
    HexFormat.of.formatHex(digest.digest)
  }
}
