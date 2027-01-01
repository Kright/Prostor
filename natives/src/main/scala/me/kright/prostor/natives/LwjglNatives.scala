package me.kright.prostor.natives

import org.lwjgl.Version
import org.lwjgl.system.{Configuration, Library}

import java.io.IOException
import java.net.{JarURLConnection, URL}
import java.nio.file.{Files, Path}
import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/** The first touch of LWJGL: its settings, its libraries from the folder of the user, and a word on what to do if one does not load. */
object LwjglNatives {
  /** names of artifacts */
  private val unpacked = mutable.HashSet[String]()

  /** Before anything of LWJGL is loaded, and each of its structs is something: later it changes nothing. [[load]] does it, so only a program
   * that calls LWJGL before it makes anything of the engine needs it. What the program has named by properties of Java stays. Its core is loaded here. */
  def prepare(): Unit = synchronized {
    NativesFolder.useForLwjgl()
    // by itself LWJGL takes `sun.misc.Unsafe`, and Java warns of it
    if (Configuration.MEMORY_BACKEND.get() == null && hasForeignMemory) Configuration.MEMORY_BACKEND.set("ffm")
    val path = Configuration.SHARED_LIBRARY_EXTRACT_PATH.get()
    // all others need it, and the first to miss it would be blamed
    if (path == null || unpacked("lwjgl")) initialize("lwjgl", classOf[Library], ours = null)
    else {
      unpack("lwjgl", classOf[Library])
      // It tries whether it may write by a file of one name for all programs, and where another one was faster to delete that it goes to the common temporary folder. For all later libraries it keeps the folder.
      NativesFolder.alone(Path.of(path))(initialize("lwjgl", classOf[Library], ours = null))
    }
  }

  /** Before the first call, by any thread, as often as one likes.
   *
   * @param artifact `lwjgl-vma`
   * @param calls    the class of LWJGL whose methods are native
   * @param ours     what brings the library instead of LWJGL: [[KtxNatives.artifact]] */
  def load(artifact: String, calls: Class[?], ours: String | Null = null): Unit = {
    prepare()
    unpack(artifact, calls)
    if (ours == null) initialize(artifact, calls, ours) else withoutHashChecks(initialize(artifact, calls, ours))
  }

  /** Before LWJGL does it, which writes under the name that others look for: of programs that started at once some loaded half a library and died of SIGBUS. What it finds whole it leaves. What cannot be
   * unpacked here is left to it, for it tries other folders. */
  private def unpack(artifact: String, calls: Class[?]): Unit = synchronized {
    val path = Configuration.SHARED_LIBRARY_EXTRACT_PATH.get()
    if (unpacked.add(artifact) && path != null) {
      try packedOf(artifact, calls).foreach(UnpackedLibrary.of(_, Files.createDirectories(Path.of(path)))) catch { case _: IOException => () }
    }
  }

  /** In jars alone: from a folder of classes LWJGL loads a library where it is. */
  private def packedOf(artifact: String, calls: Class[?]): Seq[URL] = {
    val classes = calls.getClassLoader.nn
    // a program packed into one jar may have no entries for folders, but its classes are there too
    val place = s"${NativesFolder.rootOfLwjgl}/" + (if (artifact == "lwjgl") System.mapLibraryName("lwjgl") else artifact.stripPrefix("lwjgl-"))
    val inside = Option(classes.getResource(place)).getOrElse(classes.getResource(s"${calls.getName.replace('.', '/')}.class"))
    inside.openConnection match {
      case jar: JarURLConnection =>
        val names = jar.getJarFile.entries.asScala.map(_.getName).filter(name => name == place || (name.startsWith(s"$place/") && !name.endsWith("/")))
        names.map(classes.getResource(_)).toSeq
      case _ => Seq.empty
    }
  }

  /** Beside the Java classes of LWJGL lies the hash of its own library, and for another one it prints an error about versions. */
  private def withoutHashChecks(action: => Unit): Unit = synchronized {
    val before = Configuration.DISABLE_HASH_CHECKS.get()
    Configuration.DISABLE_HASH_CHECKS.set(true)
    try action finally Configuration.DISABLE_HASH_CHECKS.set(before)
  }

  /** not in a jar repacked without `Multi-Release: true`, nor where Java is told to pass such classes over */
  private def hasForeignMemory: Boolean =
    classOf[Configuration[?]].getClassLoader.nn.getResource("org/lwjgl/system/MemoryBackendFFM.class") != null

  private def initialize(artifact: String, calls: Class[?], ours: String | Null): Unit = {
    try Class.forName(calls.getName, true, calls.getClassLoader) catch {
      case e: LinkageError =>
        val root = NativesFolder.rootOfLwjgl
        // the natives of the core lie above those of all others
        val packed = if (artifact == "lwjgl") System.mapLibraryName("lwjgl") else artifact.stripPrefix("lwjgl-")
        if (calls.getResource(s"/$root/$packed") != null) throw new IllegalStateException(s"$artifact does not load, though its natives are on the class path: $e", e)
        val system = root.takeWhile(_ != '/')
        if (ours != null) throw NativesException("me.kright", s"$ours-$system", "<that of prostor-import>", classifier = None, e)
        // `Version` has the build too, `3.4.3+4`
        val version = Version.getVersion.takeWhile(c => c.isDigit || c == '.')
        throw NativesException("org.lwjgl", artifact, version, Some(s"natives-$system"), e)
    }
  }
}
