package me.kright.prostor.remote

/** @param status of HTTP
 *  @param body   null for none */
private[remote] final case class McpReply(status: Int, body: Json | Null) derives CanEqual
