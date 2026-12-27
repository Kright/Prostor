package me.kright.prostor.importer.cache

import me.kright.prostor.model.MeshUse

/** @param mesh     its number in the head
 *  @param material the same */
final case class PackedPart(mesh: Int, material: Int, use: MeshUse) derives PackedCodec
