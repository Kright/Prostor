package me.kright.prostor.examples.sounds

import scala.collection.immutable.ArraySeq

/** Keys and what they do, under a heading. */
final case class KeyGroup(name: String, keys: ArraySeq[(String, String)])
