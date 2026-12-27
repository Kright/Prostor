package me.kright.prostor.remote

/** A message that is not answered, by the codes of JSON-RPC and of MCP.
 *
 * @param status of HTTP */
private[remote] final class McpError(val status: Int, val code: Int, message: String, val data: Json | Null = null) extends Exception(message)


private[remote] object McpError {
  def parse(what: String): McpError = new McpError(400, -32700, what)

  def request(what: String): McpError = new McpError(400, -32600, what)

  def params(what: String, status: Int = 400): McpError = new McpError(status, -32602, what)

  /** what a header says is not what the body does */
  def header(what: String): McpError = new McpError(400, -32020, what)

  def version(asked: String): McpError =
    new McpError(400, -32022, "Unsupported protocol version", Json.of("supported" -> Json.texts(McpProtocol.modern), "requested" -> Json.Text(asked)))
}
