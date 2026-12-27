package me.kright.prostor.remote

import org.scalatest.funsuite.AnyFunSuite

import java.nio.charset.StandardCharsets
import java.util.Base64
import scala.collection.immutable.ArraySeq

class McpProtocolSuite extends AnyFunSuite {
  private val city = RemoteParameter.text("name", "whom", isRequired = true)
  private val times = RemoteParameter.whole("times", "how often", 1, 3)
  private val greet = RemoteTool("greet", "says it", ArraySeq(city, times))(asked => RemoteAnswer(s"hello ${asked(city)} " * asked.get(times).getOrElse(1)))
  private val dot = RemoteTool("dot", "a picture", changes = true)(_ => RemoteAnswer("red", ArraySeq(new RemotePicture(1, 1, Array[Byte](-1, 0, 0, -1)))))
  private val long = RemoteTool("long", "a text")(_ => RemoteAnswer("a line\n" * 100_000))
  private val protocol = new McpProtocol("Test", "ask", () => ArraySeq(greet, dot, long), { (tool, arguments) =>
    RemoteReply(tool.answer(arguments).poll().nn, isError = false)
  })

  private val meta = """"_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28","io.modelcontextprotocol/clientCapabilities":{}}"""

  private def modern(method: String, params: String = "", headers: Map[String, String] = Map.empty): McpReply = {
    val all = Map("MCP-Protocol-Version" -> "2026-07-28", "Mcp-Method" -> method) ++ headers
    ask(s"""{"jsonrpc":"2.0","id":"a","method":"$method","params":{$meta${if (params.isEmpty) "" else s",$params"}}}""", all)
  }

  private def ask(body: String, headers: Map[String, String] = Map.empty): McpReply = protocol.reply(name => headers.get(name).orNull, body.getBytes(StandardCharsets.UTF_8).nn)

  private def errorOf(reply: McpReply): (Int, Double) = reply.body.nn.get("error").nn.get("code") match {
    case Json.Number(code) => (reply.status, code)
    case _ => fail(reply.toString)
  }

  private def resultOf(reply: McpReply): Json = {
    assert(reply.status == 200, reply)
    reply.body.nn.get("result").nn
  }

  private def textOf(result: Json): String = result.get("content") match {
    case Json.Items(items) => items(0).text("text").nn
    case _ => fail(result.toString)
  }

  test("2026-07-28: what it is, the tools and a call, each by itself; every result is complete and names the server") {
    val found = resultOf(modern("server/discover"))
    assert(found.get("supportedVersions") == Json.texts(Seq("2026-07-28")) && found.text("instructions") == "ask" && found.text("cacheScope") == "private")
    assert(found.get("capabilities") == Json.of("tools" -> Json.of()))
    val list = resultOf(modern("tools/list"))
    assert(list.get("tools").toString.contains(""""name":"greet","description":"says it","inputSchema":{"type":"object","properties":{"name":{"type":"string","maxLength":20000,"description":"whom"},""" +
      """"times":{"type":"integer","minimum":1,"maximum":3,"description":"how often"}},"additionalProperties":false,"required":["name"]},"annotations":{"readOnlyHint":true"""))
    assert(list.get("tools").toString.contains(""""name":"dot","description":"a picture","inputSchema":{"type":"object","properties":{},"additionalProperties":false},"annotations":{"readOnlyHint":false"""))
    val called = resultOf(modern("tools/call", """"name":"greet","arguments":{"name":"Ada","times":2}""", Map("Mcp-Name" -> "greet")))
    assert(textOf(called) == "hello Ada hello Ada " && called.get("isError") == Json.Flag(false))
    for (result <- Seq(found, list, called)) {
      assert(result.text("resultType") == "complete" && result.get("_meta").nn.get("io.modelcontextprotocol/serverInfo").nn.text("name") == "prostor")
    }
  }

  test("2026-07-28: headers have to say what the body does, a name in base64 too") {
    val call = """"name":"greet","arguments":{"name":"Ada"}"""
    assert(errorOf(modern("tools/list", headers = Map("Mcp-Method" -> "tools/call"))) == (400, -32020))
    assert(errorOf(modern("tools/list", headers = Map("MCP-Protocol-Version" -> "2025-11-25"))) == (400, -32020))
    assert(errorOf(ask(s"""{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{$meta}}""")) == (400, -32020))
    assert(errorOf(modern("tools/call", call)) == (400, -32020))
    assert(errorOf(modern("tools/call", call, Map("Mcp-Name" -> "dot"))) == (400, -32020))
    assert(errorOf(modern("tools/call", call, Map("Mcp-Name" -> "=?base64?***?="))) == (400, -32020))
    val packed = Base64.getEncoder.nn.encodeToString("greet".getBytes)
    assert(textOf(resultOf(modern("tools/call", call, Map("Mcp-Name" -> s"=?base64?$packed?=")))) == "hello Ada ")
  }

  test("2026-07-28: another version is told which there are; without capabilities or a version, and an unknown method") {
    val later = """{"jsonrpc":"2.0","id":7,"method":"server/discover","params":{"_meta":{"io.modelcontextprotocol/protocolVersion":"2030-01-01","io.modelcontextprotocol/clientCapabilities":{}}}}"""
    val refused = ask(later, Map("MCP-Protocol-Version" -> "2030-01-01", "Mcp-Method" -> "server/discover"))
    assert(errorOf(refused) == (400, -32022) && refused.body.toString.contains(""""data":{"supported":["2026-07-28"],"requested":"2030-01-01"}"""))
    val headers = Map("MCP-Protocol-Version" -> "2026-07-28", "Mcp-Method" -> "tools/list")
    assert(errorOf(ask("""{"jsonrpc":"2.0","id":7,"method":"tools/list"}""", headers)) == (400, -32602))
    assert(errorOf(ask("""{"jsonrpc":"2.0","id":7,"method":"tools/list","params":{"_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28"}}}""", headers)) == (400, -32602))
    assert(errorOf(modern("resources/list")) == (404, -32601))
    assert(errorOf(modern("ping")) == (404, -32601))
  }

  test("those before begin with `initialize`, get the version they ask for or the last of the old ones, and go on without a session") {
    def begin(version: String): Json = resultOf(ask(s"""{"jsonrpc":"2.0","id":0,"method":"initialize","params":{"protocolVersion":"$version","capabilities":{},"clientInfo":{"name":"t","version":"1"}}}"""))

    for (version <- McpProtocol.legacy) assert(begin(version).text("protocolVersion") == version)
    assert(begin("2024-11-05").text("protocolVersion") == "2025-11-25")
    val begun = begin("2025-06-18")
    assert(begun.get("serverInfo").nn.text("version").nn.matches("""\d+\.\d+\.\d+(-\w+)?"""), "that of build.sbt")
    assert(begun.get("serverInfo").nn.text("title") == "Test" && begun.text("instructions") == "ask" && begun.get("resultType") == null)
    assert(ask("""{"jsonrpc":"2.0","method":"notifications/initialized"}""") == McpReply(202, null))
    val headers = Map("MCP-Protocol-Version" -> "2025-06-18")
    assert(resultOf(ask("""{"jsonrpc":"2.0","id":1,"method":"ping"}""", headers)) == Json.of())
    assert(resultOf(ask("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")).get("tools") == resultOf(modern("tools/list")).get("tools"))
    assert(textOf(resultOf(ask("""{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"greet","arguments":{"name":"Ada"}}}""", headers))) == "hello Ada ")
    assert(errorOf(ask("""{"jsonrpc":"2.0","id":1,"method":"ping"}""", Map("MCP-Protocol-Version" -> "1999-01-01")))._1 == 400)
    assert(errorOf(ask("""{"jsonrpc":"2.0","id":1,"method":"prompts/list"}""", headers)) == (200, -32601))
  }

  test("a picture is a png in base64 beside its text") {
    val content = resultOf(modern("tools/call", """"name":"dot"""", Map("Mcp-Name" -> "dot"))).get("content") match {
      case Json.Items(items) => items
      case _ => fail()
    }
    assert(content(0).text("text") == "red" && content(1).text("type") == "image" && content(1).text("mimeType") == "image/png")
    val image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(Base64.getDecoder.nn.decode(content(1).text("data")))).nn
    assert((image.getRGB(0, 0) & 0xffffff) == 0xff0000)
  }

  test("an unknown tool is an error of the protocol that names those there are; wrong arguments are an answer that says what is right") {
    val unknown = modern("tools/call", """"name":"bow"""", Map("Mcp-Name" -> "bow"))
    assert(errorOf(unknown) == (200, -32602) && unknown.body.toString.contains("Unknown tool: bow. There are greet, dot, long"))

    def refusal(arguments: String): String = {
      val result = resultOf(modern("tools/call", s""""name":"greet","arguments":$arguments""", Map("Mcp-Name" -> "greet")))
      assert(result.get("isError") == Json.Flag(true))
      textOf(result)
    }

    assert(refusal("{}") == "greet: it needs `name`, a text of 20000 letters at most: whom")
    assert(refusal("""{"name":5}""").contains("`name` is a text of 20000 letters at most, not 5"))
    assert(refusal("""{"name":"Ada","times":2.5}""").contains("`times` is a whole number from 1 to 3, not 2.5"))
    assert(refusal("""{"name":"Ada","times":4}""").contains("not 4"))
    assert(refusal("""{"name":"Ada","path":"/etc"}""") == "greet: it has no `path`; it takes name, times")
    assert(refusal("[1]").contains("an object of JSON"))
  }

  test("a long text is cut at the end of a line, and says how much is left") {
    val text = textOf(resultOf(modern("tools/call", """"name":"long"""", Map("Mcp-Name" -> "long"))))
    assert(text.length < 40_100 && text.contains("a line\n… ") && text.endsWith("letters more: ask for less at once"))
  }

  test("what is no message is refused, and the answer has the id if there is one") {
    assert(errorOf(ask("{")) == (400, -32700))
    assert(errorOf(ask("[" * 100_000)) == (400, -32700), "a stack has an end")
    assert(errorOf(ask("""{"jsonrpc":"2.0","id":1,"method":"ping"} x""")) == (400, -32700))
    assert(errorOf(ask("""[{"jsonrpc":"2.0","id":1,"method":"ping"}]""")) == (400, -32600))
    assert(errorOf(ask("""{"id":1,"method":"ping"}""")) == (400, -32600))
    assert(errorOf(ask("""{"jsonrpc":"2.0","id":1,"result":{}}""")) == (400, -32600))
    for (id <- Seq("null", "1.5", "[1]", "true")) assert(errorOf(ask(s"""{"jsonrpc":"2.0","id":$id,"method":"ping"}""")) == (400, -32600), id)
    assert(ask("""{"jsonrpc":"2.0","id":12345678901,"method":"nothing"}""").body.toString.contains(""""id":12345678901"""))
    assert(ask("""{"jsonrpc":"2.0","id":"ю\"","method":"nothing"}""").body.nn.text("id") == "ю\"")
    assert(errorOf(ask("""{"jsonrpc":"2.0","id":1,"method":"ping","params":[1]}""")) == (400, -32602))
  }
}
