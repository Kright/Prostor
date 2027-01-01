package me.kright.prostor.natives

import org.lwjgl.Version
import org.lwjgl.system.{Configuration, Platform}

import java.io.IOException
import java.net.URL
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption.{CREATE, WRITE}
import java.nio.file.attribute.PosixFilePermissions
import java.nio.file.{Files, Path}
import java.util.Locale
import java.util.concurrent.locks.LockSupport
import scala.jdk.CollectionConverters.*

/** Where natives are unpacked: into the caches of the user. In the common temporary folder another user of the machine could put a library
 * of their own before us, and it would be loaded. */
object NativesFolder {
  private inline val patienceNs = 3_000_000_000L

  /** for LWJGL, if the program has named no folder itself */
  private[natives] def useForLwjgl(): Unit = {
    val path = Configuration.SHARED_LIBRARY_EXTRACT_PATH
    if (path.get() == null && Configuration.SHARED_LIBRARY_EXTRACT_DIRECTORY.get() == null) {
      val packed = classOf[Configuration[?]].getClassLoader.nn.getResources(rootOfLwjgl).nn.asScala.toSeq
      path.set(of(s"lwjgl-${Version.getVersion.replace(' ', '-')}-${nameOf(packed)}", path.getProperty).toString)
    }
  }

  /** Made if it is not there, closed to other users on Linux; on Windows it is as closed as the folder of the user.
   *
   * @param library  with its version: a process may run from the files of another one
   * @param property of Java by which a program names another folder, for the message */
  def of(library: String, property: String): Path = {
    val folder = UserFolders.ofEngine.cache.resolve(library)
    val ofOwner =
      if (folder.getFileSystem.supportedFileAttributeViews.contains("posix")) Seq(PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
      else Seq.empty
    try Files.createDirectories(folder, ofOwner*) catch {
      case e: IOException => throw new IllegalStateException(s"no folder $folder for the natives of $library: name another one in -D$property", e)
    }
  }

  /** While no other process of those that ask is at it in this folder. The lock dies with its process. A folder without locks, or one that somebody holds for long, is no reason not to start: then it is done all the same. */
  private[natives] def alone(folder: Path)(action: => Unit): Unit = {
    val channel = try FileChannel.open(folder.resolve(".lock"), CREATE, WRITE) catch { case _: IOException => null }
    try {
      if (channel != null) waitFor(channel)
      action
    } finally if (channel != null) channel.close()
  }

  private def waitFor(channel: FileChannel): Unit = {
    val until = System.nanoTime() + patienceNs
    try while (channel.tryLock() == null && System.nanoTime() < until) LockSupport.parkNanos(1_000_000L)
    catch { case _: IOException => () }
  }

  /** `linux/x64/org/lwjgl`, where the jars of natives for this system have them */
  private[natives] def rootOfLwjgl: String =
    s"${Platform.get.getName}/${Platform.getArchitecture}/org/lwjgl".toLowerCase(Locale.ROOT)

  /** The same for the same jars wherever they lie. A folder is shared by programs that bring the same natives and by no others: LWJGL loads what lies there though
   * the program does not bring it, and so a library that was forgotten would be found on the machine of the author and not on that of the player.
   * Our own jar has the version of the engine in its name, and by it each snapshot would unpack all anew. */
  private[natives] def nameOf(packed: Seq[URL]): String = {
    val jars = packed.map(_.toString.stripSuffix("/").stripSuffix(s"!/$rootOfLwjgl")).map(jar => jar.substring(jar.lastIndexOf('/') + 1))
    val named = jars.map(jar => if (jar.startsWith(KtxNatives.artifact)) s"${KtxNatives.artifact}-${KtxNatives.build}" else jar)
    Integer.toHexString(named.distinct.sorted.mkString(" ").hashCode).nn
  }
}
