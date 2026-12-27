package me.kright.prostor.gltf.json

import scala.collection.immutable.ArraySeq

/** @param matrix 16 numbers, column after column; excludes the three parts beside it */
final case class NodeJson(name: Option[String] = None,
                          children: ArraySeq[Int] = ArraySeq.empty,
                          mesh: Option[Int] = None,
                          skin: Option[Int] = None,
                          matrix: Option[ArraySeq[Double]] = None,
                          translation: Option[ArraySeq[Double]] = None,
                          rotation: Option[ArraySeq[Double]] = None,
                          scale: Option[ArraySeq[Double]] = None,
                          extensions: JsonObject = JsonObject.empty,
                          extras: JsonObject = JsonObject.empty)
