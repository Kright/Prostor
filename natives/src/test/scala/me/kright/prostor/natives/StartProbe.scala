package me.kright.prostor.natives

import org.lwjgl.stb.STBDXT
import org.lwjgl.system.Configuration

/** another process of [[LwjglNativesSuite]]: loads once it is told to by a line, and tells from where */
object StartProbe {
  def main(args: Array[String]): Unit = {
    println("ready")
    System.in.read()
    LwjglNatives.load("lwjgl-stb", classOf[STBDXT])
    println(Configuration.LIBRARY_PATH.get())
  }
}
