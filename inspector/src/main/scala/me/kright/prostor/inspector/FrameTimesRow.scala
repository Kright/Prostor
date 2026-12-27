package me.kright.prostor.inspector

import scala.collection.immutable.ArraySeq

/** a line of the tree, of a mean frame, as it is shown */
final case class FrameTimesRow(label: String, cpu: String, gpu: String, copied: String, inside: ArraySeq[FrameTimesRow]) derives CanEqual
