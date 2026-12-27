package me.kright.prostor.natives

import org.lwjgl.stb.STBDXT

/** another process of [[LwjglNativesSuite]] */
object NativesProbe {
  def main(args: Array[String]): Unit = {
    try {
      LwjglNatives.load("lwjgl-stb", classOf[STBDXT])
      println("loaded")
    } catch {
      case e: IllegalStateException => println(s"${e.getClass.getSimpleName}: ${e.getMessage}")
    }
  }
}
