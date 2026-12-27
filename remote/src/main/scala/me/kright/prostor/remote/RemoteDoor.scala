package me.kright.prostor.remote

import com.sun.net.httpserver.{HttpExchange, HttpServer}

import java.io.IOException
import java.net.{InetAddress, InetSocketAddress}
import java.nio.charset.StandardCharsets
import java.util.concurrent.{Executors, Semaphore}
import scala.collection.immutable.ArraySeq

/** The way in: who may ask. It listens on this machine alone, and answers no page of a browser.
 *
 * @param port  0 for any that is free; `BindException` if it is taken
 * @param reply waits as long as the answer takes; its own thread */
private[remote] final class RemoteDoor(port: Int, reply: (String => String | Null, Array[Byte]) => McpReply) extends AutoCloseable {
  import RemoteDoor.*

  private val threads = Executors.newVirtualThreadPerTaskExecutor.nn
  private val places = new Semaphore(mostAtOnce)
  private val server = bound(port)
  private val hosts = Set("127.0.0.1", "localhost").map(name => s"$name:${address.getPort}")
  server.setExecutor(threads)
  server.createContext("/", exchange => answer(exchange))
  startBeside(server)

  def address: InetSocketAddress = server.getAddress.nn

  /** nobody comes in any more; who is answered now has a second, then they are cut off */
  override def close(): Unit = {
    server.stop(1)
    threads.shutdownNow()
  }

  private def answer(exchange: HttpExchange): Unit = {
    try {
      if (!places.tryAcquire()) refuse(exchange, 503, s"$mostAtOnce requests are answered already")
      else try let(exchange) finally places.release()
    } catch {
      case _: IOException => () // who asked has gone, or was too slow
    } finally exchange.close()
  }

  private def let(exchange: HttpExchange): Unit = {
    val header: String => String | Null = { name =>
      val values = exchange.getRequestHeaders.nn.get(name)
      if (values == null || values.size != 1) null else values.get(0)
    }
    val host = header("Host")
    val kind = header("Content-Type")
    // a page of a browser cannot leave `Origin` out, nor give another `Host` than the name it has come by
    if (exchange.getRequestHeaders.nn.containsKey("Origin")) refuse(exchange, 403, "pages of a browser are not answered")
    else if (host == null || !hosts.contains(host.toLowerCase)) refuse(exchange, 403, "the `Host` is not this machine")
    else if (exchange.getRequestURI.nn.getPath != path) refuse(exchange, 404, s"the address is $path")
    else if (exchange.getRequestMethod != "POST") {
      exchange.getResponseHeaders.nn.set("Allow", "POST")
      refuse(exchange, 405, "a POST with a message of MCP; there are no streams and no sessions")
    }
    else if (kind == null || !kind.toLowerCase.startsWith("application/json")) refuse(exchange, 415, "the body is application/json")
    else {
      val body = exchange.getRequestBody.nn.readNBytes(mostBytes + 1).nn
      if (body.length > mostBytes) refuse(exchange, 413, s"a message has $mostBytes bytes at most")
      else {
        val answer = reply(header, body)
        send(exchange, answer.status, "application/json", if (answer.body == null) Array.empty else answer.body.bytes)
      }
    }
  }
}


private[remote] object RemoteDoor {
  inline val path = "/mcp"
  private inline val mostBytes = 1 << 20
  private inline val mostAtOnce = 32

  /** The JDK's server reads them once, before the first of a process is made; who has set them keeps their own. */
  private val limits = ArraySeq(
    "sun.net.httpserver.maxReqTime" -> "10", // seconds in which a request is to come whole
    "jdk.httpserver.maxConnections" -> "64",
    "sun.net.httpserver.nodelay" -> "true")

  private def bound(port: Int): HttpServer = {
    for ((name, value) <- limits if System.getProperty(name) == null) System.setProperty(name, value)
    // by its number: a file of hosts may give `localhost` another
    HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(Array[Byte](127, 0, 0, 1)), port), 0).nn
  }

  /** its thread is a daemon as the one that starts it, so it does not keep a program that has ended */
  private def startBeside(server: HttpServer): Unit = Thread.ofPlatform.nn.daemon().nn.start(() => server.start()).nn.join()

  private def refuse(exchange: HttpExchange, status: Int, why: String): Unit = send(exchange, status, "text/plain; charset=utf-8", s"$why\n".getBytes(StandardCharsets.UTF_8).nn)

  private def send(exchange: HttpExchange, status: Int, kind: String, body: Array[Byte]): Unit = {
    val headers = exchange.getResponseHeaders.nn
    headers.set("Cache-Control", "no-store")
    if (body.isEmpty) exchange.sendResponseHeaders(status, -1)
    else {
      headers.set("Content-Type", kind)
      exchange.sendResponseHeaders(status, body.length)
      exchange.getResponseBody.nn.write(body)
    }
  }
}
