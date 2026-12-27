package me.kright.prostor.bench

import me.kright.prostor.bench.world.WorldCommand

import java.io.{BufferedReader, InputStreamReader}
import java.util.Locale
import scala.util.Using

/** What `tools/bench` runs. The code of the exit: 0, all is as it was; 1, something is told; 2, it could not be found out; 3, the tree to compare with
 * has to draw first, unless `--settled`. */
@main def bench(command: String, words: String*): Unit = {
  Locale.setDefault(Locale.ROOT)
  val code = try run(command, new BenchOptions(words)) catch {
    case e: IllegalArgumentException =>
      System.err.println(e.getMessage)
      2
    case e: Exception =>
      e.printStackTrace()
      2
  }
  // the threads of the common pool do not hold it, those of a scene that has failed might
  System.exit(code)
}


private def run(command: String, options: BenchOptions): Int = command match {
  case "scenes" =>
    for (scene <- BenchScenes.all) println(f"${scene.name}%-20s ${if (scene.isTimed) "timed" else ""}%-6s${if (scene.isUsual) "" else "when named: "}${scene.shows}")
    0
  case "world-files" =>
    new WorldCommand(options).makeFiles()
    0
  case _ => Using.resource(new BenchDevice(options.card))(onDevice(command, options, _))
}


private def onDevice(command: String, options: BenchOptions, device: BenchDevice): Int = command match {
  case "keep" => if (new PicturesCommand(options, device).keep()) 0 else 2
  case "pictures" =>
    val pictures = new PicturesCommand(options, device)
    if (options.has("--meshlets")) { if (pictures.compareMeshlets()) 0 else 1 }
    else if (!options.has("--settled") && !pictures.isDrawnBy(options("--against"))) 3
    else if (pictures.compare(options("--against"))) 0
    else 1
  case "times" => if (new TimesCommand(options, device).run()) 0 else 1
  case "world" => if (new WorldCommand(options).run(device)) 0 else 1
  case "serve" =>
    new PaceServer(device, new BufferedReader(new InputStreamReader(System.in))).serve()
    0
  case _ => throw new IllegalArgumentException(s"no command $command")
}
