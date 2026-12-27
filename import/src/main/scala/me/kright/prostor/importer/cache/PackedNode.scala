package me.kright.prostor.importer.cache

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** @param childCount how many of those that follow, with their own children, are under it */
final case class PackedNode(name: String, place: Placement, parts: ArraySeq[PackedPart], childCount: Int, copies: FlatArray[Placement] | Null) derives PackedCodec
