package me.kright.prostor.vulkan

import java.nio.file.{Files, Path}
import java.util.Comparator
import java.util.concurrent.TimeUnit
import scala.util.Using

/** a program of its own for what may kill the process, or hangs on how it was started */
object VulkanTestProcess {
  /** @param environment  changes; null takes a variable away
   * @return the status of its end, and what it has printed */
  def run(program: AnyRef, arguments: Seq[String] = Seq.empty, environment: Map[String, String | Null] = Map.empty): (status: Int, text: String) = {
    val folder = Files.createTempDirectory("prostor-vulkan")
    try {
      val java = Path.of(System.getProperty("java.home"), "bin", "java").toString
      val command = Seq(java, "--enable-native-access=ALL-UNNAMED", "-XX:-CreateCoredumpOnCrash", s"-XX:ErrorFile=$folder/crash.log",
        "-cp", System.getProperty("java.class.path"), program.getClass.getName.stripSuffix("$")) ++ arguments
      val out = folder.resolve("out.txt")
      val builder = new ProcessBuilder(command*).redirectErrorStream(true).redirectOutput(out.toFile)
      // pipelines are compiled, not found in the cache of the driver
      builder.environment.put("__GL_SHADER_DISK_CACHE_PATH", folder.toString)
      for ((name, value) <- environment) if (value == null) builder.environment.remove(name) else builder.environment.put(name, value)
      val process = builder.start()
      val isOver = process.waitFor(60, TimeUnit.SECONDS)
      if (!isOver) process.destroyForcibly().waitFor()
      val text = Files.readString(out).trim
      (status = process.exitValue, text = if (isOver) text else s"$text\nnot over in 60 s")
    } finally Using.resource(Files.walk(folder))(_.sorted(Comparator.reverseOrder[Path]).forEach(Files.delete(_)))
  }
}
