package me.kright.prostor.editor

import me.kright.prostor.importer.TestBoxes

import java.nio.file.{Files, Path}
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/** the example of the README, as a program of its own */
class ReadmeSuite extends EditorTests {
  /** @return what it has said, once it is over */
  private def editBoxes(folder: Path, options: String*): String = {
    vulkan match {
      case why: String => cancel(why)
      case _ => ()
    }
    val command = Seq(Path.of(System.getProperty("java.home"), "bin", "java").toString, "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path").nn, "game.editBoxes") ++ options
    val builder = new ProcessBuilder(command*).redirectErrorStream(true)
    for (home <- Seq("XDG_CACHE_HOME", "XDG_STATE_HOME", "LOCALAPPDATA")) builder.environment.put(home, folder.resolve("home").toString)
    val process = builder.start()
    val text = new String(process.getInputStream.readAllBytes())
    assert(process.waitFor(100, TimeUnit.SECONDS) && process.exitValue == 0, text)
    text
  }

  test("a program opens the editor with a format and a type of materials of its own") {
    val folder = newFolder().toAbsolutePath
    val file = TestBoxes.write(folder.resolve("yard.boxes"), boxes = "crate 1 1 1")
    val picture = folder.resolve("yard.png")
    editBoxes(folder, file.toString, "--headless", "3", "--png", picture.toString)

    val seen = ImageIO.read(picture.toFile).nn
    val greens = for (y <- 0 until seen.getHeight by 10; x <- 0 until seen.getWidth by 10; color = new java.awt.Color(seen.getRGB(x, y)); if color.getGreen > 2 * color.getRed && color.getGreen > 2 * color.getBlue) yield color
    assert(greens.size > 200)
  }

  test("a scene that cannot be opened ends it with a line, not with a trace") {
    val folder = newFolder().toAbsolutePath
    val scene = Files.createDirectory(folder.resolve("a folder.jsonl"))
    val text = editBoxes(folder, scene.toString, "--headless", "3")
    assert(text.contains(s"$scene cannot be read") && !text.contains("\tat "), text)
  }
}
