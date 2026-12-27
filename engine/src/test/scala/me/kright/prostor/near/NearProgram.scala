package me.kright.prostor.near

/** in a package beside those of the engine, as its examples are */
final class NearProgram(engine: () => Unit) extends Runnable {
  override def run(): Unit = engine()
}
