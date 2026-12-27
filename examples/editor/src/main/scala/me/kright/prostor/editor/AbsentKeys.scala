package me.kright.prostor.editor

import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

/** Keys of Blender for what is not here, each with where it is. */
private object AbsentKeys {
  val all: ArraySeq[(KeyChord, String)] = ArraySeq(
    (KeyChord(GLFW_KEY_TAB), "the inside of a mesh is changed in Blender; exported again, it is read here by itself"),
    (KeyChord(GLFW_KEY_KP_0), "there are no cameras in a scene here"),
    (KeyChord(GLFW_KEY_SPACE), "nothing is animated here"),
    (KeyChord(GLFW_KEY_I), "nothing is animated here, there are no keyframes"),
    (KeyChord(GLFW_KEY_T), "there is no bar of tools, the menus at the top have all commands"),
    (KeyChord(GLFW_KEY_C), "there is no brush to choose by, B is a rectangle"),
    (KeyChord(GLFW_KEY_PERIOD), "all that is chosen turns around its middle"),
    (KeyChord.shift(GLFW_KEY_S), "there is no cursor; with Ctrl things move by whole steps"),
    (KeyChord.shift(GLFW_KEY_C), "there is no cursor; Home shows all"),
    (KeyChord.ctrl(GLFW_KEY_J), "meshes are joined in Blender"),
    (KeyChord.ctrl(GLFW_KEY_P), "things have no parents here, each stands in the world by itself"),
    (KeyChord.ctrl(GLFW_KEY_A), "nothing has to be applied: a mesh is as its file has it"))
}
