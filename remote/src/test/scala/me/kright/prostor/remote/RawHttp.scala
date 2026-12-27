package me.kright.prostor.remote

import java.net.Socket
import java.nio.charset.StandardCharsets
import scala.util.Using

/** Requests to the letter, as no decent client sends them. */
object RawHttp {
  /** @return the status and the body, all that comes until the server hangs up */
  def send(port: Int, request: String): (Int, String) = Using.resource(new Socket("127.0.0.1", port)) { socket =>
    socket.setSoTimeout(30_000)
    socket.getOutputStream.nn.write(request.getBytes(StandardCharsets.UTF_8))
    answerOf(socket)
  }

  def answerOf(socket: Socket): (Int, String) = {
    val answer = new String(socket.getInputStream.nn.readAllBytes(), StandardCharsets.UTF_8)
    if (answer.isEmpty) (0, "") else (answer.split(' ')(1).toInt, answer.substring(answer.indexOf("\r\n\r\n") + 4).nn)
  }

  def post(host: String, headers: Seq[String], body: String, path: String = "/mcp", method: String = "POST"): String =
    (Seq(s"$method $path HTTP/1.1", s"Host: $host", "Connection: close", s"Content-Length: ${body.getBytes(StandardCharsets.UTF_8).nn.length}") ++ headers).mkString("", "\r\n", "\r\n\r\n") + body
}
