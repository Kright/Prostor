package me.kright.prostor.remote

import com.github.plokhotnyuk.jsoniter_scala.core.JsonReaderException

import java.nio.charset.StandardCharsets
import java.util.Base64
import scala.collection.immutable.ArraySeq
import scala.util.control.NonFatal

/** The Model Context Protocol over a POST and one object of JSON for an answer: all that knows of it. No sessions and no streams.
 *
 * A message with the version in its `_meta` is of the revision 2026-07-28, where each stands by itself; without it of those before, which begin with `initialize`.
 *
 * @param instructions for who has just come
 * @param tools        as they are now
 * @param ask          waits for the answer */
private[remote] final class McpProtocol(title: String, instructions: String, tools: () => ArraySeq[RemoteTool], ask: (RemoteTool, RemoteArguments) => RemoteReply) {
  import McpProtocol.*

  private val server = Json.of("name" -> Json.Text("prostor"), "title" -> Json.Text(title), "version" -> Json.Text(RemoteServer.resource("version.txt")))
  private val capabilities = Json.of("tools" -> Json.of())

  /** Any thread. It waits as long as `ask` does.
   *
   * @param header of the request by its name, null if there is none or are several */
  def reply(header: String => String | Null, body: Array[Byte]): McpReply = {
    var id: Json | Null = null
    try {
      val message = parse(body)
      val method = message.text("method")
      if (method == null) throw McpError.request("a message is a request or a notification and has a `method`")
      id = message.get("id")
      if (id == null) McpReply(202, null)
      else {
        requireId(id)
        val params = message.get("params") match {
          case fields: Json.Fields => fields
          case other => if (other == null) Json.of() else throw McpError.params("`params` is an object")
        }
        McpReply(200, Json.of("jsonrpc" -> Json.Text("2.0"), "id" -> id, "result" -> resultOf(header, method, params)))
      }
    } catch {
      case e: McpError => refusal(id, e)
      case NonFatal(e) => refusal(id, new McpError(500, -32603, s"a fault of the server: $e"))
    }
  }

  private def refusal(id: Json | Null, e: McpError): McpReply = {
    val fields = ArraySeq("code" -> Json.Number(e.code), "message" -> Json.Text(e.getMessage.nn)) ++ (if (e.data == null) Nil else ArraySeq("data" -> e.data))
    McpReply(e.status, Json.Fields(ArraySeq("jsonrpc" -> Json.Text("2.0")) ++ (if (id == null) Nil else ArraySeq("id" -> id)) :+ ("error" -> Json.Fields(fields))))
  }

  private def parse(body: Array[Byte]): Json = {
    val message = try Json.parse(body) catch {
      case e: JsonReaderException => throw McpError.parse(s"the body is no JSON: ${e.getMessage}")
    }
    message match {
      case Json.Fields(_) if message.text("jsonrpc") == "2.0" => message
      case Json.Items(_) => throw McpError.request("one message in a body, not a list of them")
      case _ => throw McpError.request("a message of JSON-RPC is an object with \"jsonrpc\": \"2.0\"")
    }
  }

  private def requireId(id: Json): Unit = id match {
    case Json.Text(_) => ()
    case Json.Number(value) if value == Math.rint(value) && Math.abs(value) < 1e15 => ()
    case _ => throw McpError.request("an `id` is a text or a whole number")
  }

  private def resultOf(header: String => String | Null, method: String, params: Json): Json = {
    val meta = params.get("_meta")
    val told = if (meta == null) null else meta.text(versionKey)
    if (told != null || method == "server/discover" || modern.contains(header("MCP-Protocol-Version"))) {
      requireModern(header, method, params, meta, told)
      modernResult(method, params)
    } else {
      val version = header("MCP-Protocol-Version")
      if (method != "initialize" && version != null && !legacy.contains(version)) throw McpError.version(version)
      legacyResult(method, params)
    }
  }

  private def requireModern(header: String => String | Null, method: String, params: Json, meta: Json | Null, version: String | Null): Unit = {
    if (version == null) throw McpError.params(s"`params._meta` has no `$versionKey`")
    requireHeader(header, "MCP-Protocol-Version", version)
    if (!modern.contains(version)) throw McpError.version(version)
    meta.nn.get("io.modelcontextprotocol/clientCapabilities") match {
      case Json.Fields(_) => ()
      case _ => throw McpError.params("`params._meta` has no `io.modelcontextprotocol/clientCapabilities`")
    }
    requireHeader(header, "Mcp-Method", method)
    if (method == "tools/call") requireHeader(header, "Mcp-Name", nameOf(params))
  }

  private def requireHeader(header: String => String | Null, name: String, expected: String): Unit = {
    val found = header(name)
    if (found == null) throw McpError.header(s"there is no header `$name`, or more than one")
    if (decoded(found) != expected) throw McpError.header(s"the header `$name` is not what the body says")
  }

  private def modernResult(method: String, params: Json): Json = method match {
    case "server/discover" => complete(cached ++ ArraySeq("supportedVersions" -> Json.texts(modern), "capabilities" -> capabilities, "instructions" -> Json.Text(instructions)))
    case "tools/list" => complete(cached :+ list)
    case "tools/call" => complete(call(params))
    case _ => throw new McpError(404, -32601, s"there is no method `$method`: ${methods.mkString(", ")}")
  }

  private def legacyResult(method: String, params: Json): Json = method match {
    case "initialize" =>
      val asked = params.text("protocolVersion")
      val version = if (asked != null && legacy.contains(asked)) asked else legacy.head
      Json.of("protocolVersion" -> Json.Text(version), "capabilities" -> capabilities, "serverInfo" -> server, "instructions" -> Json.Text(instructions))
    case "ping" => Json.of()
    case "tools/list" => Json.of(list)
    case "tools/call" => Json.Fields(call(params))
    case _ => throw new McpError(200, -32601, s"there is no method `$method`: initialize, ping, tools/list, tools/call")
  }

  private def complete(fields: ArraySeq[(String, Json)]): Json =
    Json.Fields(("resultType" -> Json.Text("complete")) +: fields :+ ("_meta" -> Json.of("io.modelcontextprotocol/serverInfo" -> server)))

  private def list: (String, Json) = "tools" -> Json.Items(tools().map { tool =>
    val required = tool.parameters.filter(_.isRequired).map(_.name)
    Json.of(
      "name" -> Json.Text(tool.name),
      "description" -> Json.Text(tool.about),
      "inputSchema" -> Json.Fields(ArraySeq("type" -> Json.Text("object"), "properties" -> Json.Fields(tool.parameters.map(parameter => parameter.name -> parameter.schema)),
        "additionalProperties" -> Json.Flag(false)) ++ (if (required.isEmpty) Nil else ArraySeq("required" -> Json.texts(required)))),
      "annotations" -> Json.of("readOnlyHint" -> Json.Flag(!tool.changes), "destructiveHint" -> Json.Flag(false), "openWorldHint" -> Json.Flag(false)))
  })

  private def nameOf(params: Json): String = {
    val name = params.text("name")
    if (name == null) throw McpError.params("`tools/call` has no `name` of a tool")
    name
  }

  private def call(params: Json): ArraySeq[(String, Json)] = {
    val name = nameOf(params)
    val known = tools()
    // of the protocol and not of HTTP: the client is told, and not only its transport
    val tool = known.find(_.name == name).getOrElse(throw McpError.params(s"Unknown tool: $name. There are ${known.map(_.name).mkString(", ")}", status = 200))
    val told = params.get("arguments")
    val reply = try ask(tool, tool.argumentsOf(if (told == null) Json.of() else told)) catch {
      case e: IllegalArgumentException => RemoteReply.refusal(e.getMessage.nn)
    }
    val content = reply.answer.content
    val pictures = content.pictures.map(picture =>
      Json.of("type" -> Json.Text("image"), "data" -> Json.Text(Base64.getEncoder.nn.encodeToString(picture.png).nn), "mimeType" -> Json.Text("image/png")))
    ArraySeq("content" -> Json.Items(Json.of("type" -> Json.Text("text"), "text" -> Json.Text(shortened(content.text))) +: pictures), "isError" -> Json.Flag(reply.isError))
  }
}


private[remote] object McpProtocol {
  /** where each message stands by itself */
  val modern: ArraySeq[String] = ArraySeq("2026-07-28")
  /** the newest first */
  val legacy: ArraySeq[String] = ArraySeq("2025-11-25", "2025-06-18", "2025-03-26")
  private val methods = ArraySeq("server/discover", "tools/list", "tools/call")
  private inline val versionKey = "io.modelcontextprotocol/protocolVersion"

  /** Clients put longer ones away into files. */
  private inline val mostLetters = 40_000

  /** Tools come with the program and may be another at its next start: a client asks again after a minute. */
  private val cached = ArraySeq[(String, Json)]("ttlMs" -> Json.Number(60_000), "cacheScope" -> Json.Text("private"))

  private def shortened(text: String): String = if (text.length <= mostLetters) text else {
    val end = text.lastIndexOf('\n', mostLetters)
    val shown = text.substring(0, if (end > 0) end else mostLetters)
    s"$shown\n… ${text.length - shown.length} letters more: ask for less at once"
  }

  /** a header holds no other letters than those of ASCII as they are */
  private def decoded(header: String): String = {
    if (!header.startsWith("=?base64?") || !header.endsWith("?=") || header.length < 11) header
    else try new String(Base64.getDecoder.nn.decode(header.substring(9, header.length - 2)), StandardCharsets.UTF_8) catch {
      case _: IllegalArgumentException => throw McpError.header("a header in base64 cannot be read")
    }
  }
}
