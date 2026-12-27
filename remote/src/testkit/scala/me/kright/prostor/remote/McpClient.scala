package me.kright.prostor.remote

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.util.Base64
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq

/** An agent's client, of the revision 2026-07-28 or of one before.
 *
 * @param version one of [[McpProtocol]] */
final class McpClient(address: String, version: String) {
  private val http = HttpClient.newHttpClient.nn
  private val isModern = version >= "2026"
  private var id = 0
  /** what it was told of the program */
  val instructions: String = {
    if (isModern) ask("server/discover", Json.of()).text("instructions").nn
    else {
      val begun = ask("initialize", Json.of("protocolVersion" -> Json.Text(version), "capabilities" -> Json.of(), "clientInfo" -> Json.of("name" -> Json.Text("test"), "version" -> Json.Text("1"))))
      require(begun.text("protocolVersion").nn == version)
      send(Json.of("jsonrpc" -> Json.Text("2.0"), "method" -> Json.Text("notifications/initialized")), "notifications/initialized", null)
      begun.text("instructions").nn
    }
  }

  def tools: ArraySeq[String] = ask("tools/list", Json.of()).get("tools") match {
    case Json.Items(items) => items.map(_.text("name").nn)
    case other => throw new IllegalStateException(s"$other")
  }

  /** @param arguments as JSON */
  def call(tool: String, arguments: String = "{}"): McpAnswer = {
    val result = ask("tools/call", Json.of("name" -> Json.Text(tool), "arguments" -> Json.parse(arguments.getBytes("UTF-8"))))
    val items = result.get("content") match {
      case Json.Items(items) => items
      case other => throw new IllegalStateException(s"$other")
    }
    val pictures = items.filter(_.text("type").nn == "image").map(item => ImageIO.read(new ByteArrayInputStream(Base64.getDecoder.decode(item.text("data")))): BufferedImage)
    McpAnswer(items(0).text("text").nn, pictures, isError = result.get("isError") == Json.Flag(true))
  }

  private def ask(method: String, params: Json): Json = {
    id += 1
    val meta = "_meta" -> Json.of("io.modelcontextprotocol/protocolVersion" -> Json.Text(version), "io.modelcontextprotocol/clientCapabilities" -> Json.of())
    val whole = params match {
      case Json.Fields(fields) if isModern => Json.Fields(meta +: fields)
      case _ => params
    }
    val answer = send(Json.of("jsonrpc" -> Json.Text("2.0"), "id" -> Json.Number(id), "method" -> Json.Text(method), "params" -> whole), method, params.text("name"))
    val result = answer.get("result")
    if (result == null) throw new IllegalStateException(s"$method: $answer") else result
  }

  private def send(message: Json, method: String, name: String | Null): Json = {
    val request = HttpRequest.newBuilder(URI.create(address)).nn.header("Content-Type", "application/json").nn.header("Accept", "application/json, text/event-stream").nn
      .POST(HttpRequest.BodyPublishers.ofByteArray(message.bytes)).nn
    if (method != "initialize") request.header("MCP-Protocol-Version", version)
    if (isModern) request.header("Mcp-Method", method)
    if (isModern && name != null) request.header("Mcp-Name", name)
    val response = http.send(request.build, HttpResponse.BodyHandlers.ofByteArray).nn
    val body = response.body
    if (body.isEmpty) Json.Empty else Json.parse(body)
  }
}
