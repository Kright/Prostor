package me.kright.prostor.importer.cache

/** @param mesh     its number in the head
 *  @param checksum of [[Checksum]] */
final case class PackedPiece(mesh: Int, lod: Int, checksum: Int) derives PackedCodec, CanEqual
