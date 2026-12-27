package me.kright.prostor

/** What `build.sbt` says of the modules, read as a text. */
object BuildModules {
  private val project = """(?ms)^lazy val (\w+) = (?:project|\(project in file\("([\w/]+)"\)\))$(.*?)(?=^lazy val |\z)""".r
  private val dependsOn = """(?s)\.dependsOn\((.*?)\)\s*(?=\n\n|\z)""".r
  private val dependency = """(\w+)(?:\s*%\s*(?:"([^"]*)"|(\w+)))?\s*(?:,|\z)""".r
  private val unpublished = Vector("publish / skip := true", "exampleSettings")

  def of(build: String): Vector[BuildModule] = {
    val code = build.replaceAll("(?m)^\\s*//.*$", "").nn
    for (found <- project.findAllMatchIn(code).toVector) yield {
      val name = found.group(1).nn
      val text = found.group(3).nn
      val dependencies = dependsOn.findFirstMatchIn(text).toVector.flatMap(all => dependency.findAllMatchIn(all.group(1).nn)).flatMap { one =>
        val configurations = one.subgroups.drop(1).collectFirst { case how: String => how.toLowerCase.nn }.getOrElse("compile")
        for {
          part <- configurations.split(';').toVector
          (of, on) = part.trim.nn.split("->").toVector match {
            case Vector(of, on) => (of, on)
            case _ => (part, "compile")
          }
          each <- on.split(',').toVector
        } yield BuildDependency(one.group(1).nn, of, each)
      }
      BuildModule(name, folder = Option(found.group(2)).getOrElse(name), isPublished = !unpublished.exists(text.contains), dependencies)
    }
  }
}
