package me.kright.prostor.remote

import scala.collection.immutable.ArraySeq

/** @param text for one who has not seen the program: numbers with their units, and what to ask next */
final class RemoteContent(val text: String, val pictures: ArraySeq[RemotePicture] = ArraySeq.empty)
