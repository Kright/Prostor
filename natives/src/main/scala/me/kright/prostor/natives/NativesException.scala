package me.kright.prostor.natives

/** natives that a program has not on its class path; the message ends with the line for its `build.sbt` */
final class NativesException(message: String, cause: Throwable) extends IllegalStateException(message, cause)


object NativesException {
  def apply(organization: String, artifact: String, version: String, classifier: Option[String], cause: Throwable): NativesException = {
    val line = s"""libraryDependencies += "$organization" % "$artifact" % "$version" % Runtime""" + classifier.fold("")(name => s""" classifier "$name"""")
    new NativesException(s"no natives of $artifact on the class path. The modules of prostor bring them, so something has left them out; for build.sbt:\n$line", cause)
  }
}
