package me.kright.prostor.examples.drift

import me.kright.prostor.examples.sounds.KeyGroup

import scala.collection.immutable.ArraySeq

/** What drives the car, by the keys or by a gamepad: these act at any time, the others by what they are for. */
final case class DriveKeys(first: ArraySeq[(String, String)], groups: ArraySeq[KeyGroup])


object DriveKeys {
  private val list = "show or hide this list"
  private val program = KeyGroup("Program", ArraySeq("F2" -> "the frame, pass by pass", "F3" -> "times, memory, settings", "F11  F12" -> "full screen, a picture"))

  val keys: DriveKeys = DriveKeys(
    ArraySeq("F1" -> list, "Tab" -> "sound, and the way out", "Esc" -> "free the mouse"),
    ArraySeq(
      KeyGroup("Drive", ArraySeq("W  S" -> "go; brake, then back", "A  D" -> "steer", "Shift" -> "the clutch: the engine turns alone", "space" -> "lock the rear wheels")),
      KeyGroup("View", ArraySeq("mouse" -> "look round", "wheel" -> "nearer, farther", "C" -> "behind, the seat, aside", "arrows" -> "the left mirror, from the seat")),
      program))

  val pad: DriveKeys = DriveKeys(
    ArraySeq("F1, Back" -> list, "Start" -> "sound, and the way out"),
    ArraySeq(
      KeyGroup("Drive", ArraySeq("right trigger" -> "go", "left trigger" -> "brake, then back", "left stick" -> "steer", "LB" -> "the clutch: the engine turns alone", "A" -> "lock the rear wheels")),
      KeyGroup("View", ArraySeq("right stick" -> "look round", "Y" -> "behind, the seat, aside", "cross" -> "the left mirror, from the seat")),
      program))
}
