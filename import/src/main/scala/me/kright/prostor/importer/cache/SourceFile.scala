package me.kright.prostor.importer.cache

/** A file that a model was read from.
 *
 * @param name from the folder of the file that names the model, or from that of the cache */
final case class SourceFile(name: String, sha256: String) derives PackedCodec, CanEqual
