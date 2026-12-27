package me.kright.prostor.imgui

import imgui.ImGui
import me.kright.prostor.natives.{NativesException, NativesFolder}

import java.nio.file.{Files, Path, StandardCopyOption}
import java.util.Properties
import scala.util.Using

/** Loads the natives of the binding. It would unpack them itself, into one place and over what is there, and a process that runs from them
 * would die of SIGBUS. */
private[imgui] object ImGuiLibrary {
  /** whose structures [[ImGuiTextures]] knows */
  private inline val knownVersion = "1.92.7"
  private inline val pathProperty = "imgui.library.path"

  /** what [[refuse]] has put in the place of the folder */
  private var refusal: String | Null = null

  /** A call of `ImGui` where there are no panels is SIGSEGV, and nothing stands between the two. But the first call loads the library, and what the JVM says
   * when it does not find it is ours to choose. Nothing if the program has named a folder itself, or if the library is loaded. */
  def refuse(why: String): Unit = if (System.getProperty(pathProperty) == null) {
    refusal = Path.of("/").resolve(why).toString
    System.setProperty(pathProperty, refusal)
  }

  def load(): Unit = {
    if (refusal != null && refusal.nn.equals(System.getProperty(pathProperty))) System.clearProperty(pathProperty)
    if (System.getProperty(pathProperty) == null) unpack()
    try ImGui.init() catch {
      case e: UnsatisfiedLinkError => throw NativesException("io.github.spair", s"imgui-java-natives-${if (isWindows) "windows" else "linux"}", versionOfBinding, classifier = None, e)
    }
    val version = ImGui.getVersion
    if (version != knownVersion) throw new IllegalStateException(s"ImGui is $version, and prostor-imgui reads the memory of $knownVersion")
  }

  /** once for all processes of the user; nothing if the program keeps the natives elsewhere */
  private def unpack(): Unit = {
    val name = if (isWindows) "imgui-java64.dll" else "libimgui-java64.so"
    val packed = classOf[ImGui].getResourceAsStream(s"/io/imgui/java/native-bin/$name")
    if (packed != null) Using.resource(packed) { bytes =>
      val directory = NativesFolder.of(s"imgui-$versionOfBinding", pathProperty)
      val library = directory.resolve(name)
      if (!Files.exists(library)) {
        val part = Files.createTempFile(directory, name, ".part")
        Files.copy(bytes, part, StandardCopyOption.REPLACE_EXISTING)
        Files.move(part, library, StandardCopyOption.ATOMIC_MOVE)
      }
      System.setProperty(pathProperty, directory.toString)
    }
  }

  private def isWindows: Boolean = System.getProperty("os.name").nn.startsWith("Windows")

  private def versionOfBinding: String = Using.resource(classOf[ImGui].getResourceAsStream("/imgui/imgui-java.properties").nn) { text =>
    val properties = new Properties
    properties.load(text)
    properties.getProperty("imgui.java.version").nn
  }
}
