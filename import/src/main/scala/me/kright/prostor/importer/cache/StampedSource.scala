package me.kright.prostor.importer.cache

/** @param stamp of the file while it was so */
final case class StampedSource(source: SourceFile, stamp: FileStamp) derives PackedCodec, CanEqual
