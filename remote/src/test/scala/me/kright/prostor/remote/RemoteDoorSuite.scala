package me.kright.prostor.remote

import org.scalatest.funsuite.AnyFunSuite

import java.net.{BindException, InetAddress, NetworkInterface, Socket}
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{Callable, CountDownLatch, Executors, TimeUnit}
import scala.jdk.CollectionConverters.*
import scala.util.Using

class RemoteDoorSuite extends AnyFunSuite {
  private val json = "Content-Type: application/json"

  private def withDoor(reply: (String => String | Null, Array[Byte]) => McpReply = (_, _) => McpReply(200, Json.of()))(body: (RemoteDoor, Int) => Unit): Unit =
    Using.resource(new RemoteDoor(0, reply))(door => body(door, door.address.getPort))

  test("a program of this machine is answered, by 127.0.0.1 and by localhost") {
    withDoor((_, body) => McpReply(200, Json.Text(new String(body)))) { (_, port) =>
      for (host <- Seq("127.0.0.1", "localhost", "LocalHost")) {
        assert(RawHttp.send(port, RawHttp.post(s"$host:$port", Seq(json), "ab")) == (200, "\"ab\""))
      }
    }
  }

  test("a page of a browser and another host are refused before anything is asked") {
    val asked = new AtomicInteger
    withDoor { (_, _) =>
      asked.incrementAndGet()
      McpReply(200, Json.of())
    } { (_, port) =>
      val here = s"127.0.0.1:$port"
      def status(host: String, headers: String*): Int = RawHttp.send(port, RawHttp.post(host, json +: headers, "{}"))._1

      for (origin <- Seq("https://evil.example", "null", s"http://$here", s"http://localhost:$port", "")) assert(status(here, s"Origin: $origin") == 403, origin)
      for (host <- Seq("evil.example", s"evil.example:$port", "127.0.0.1", s"127.0.0.1.evil.example:$port", s"0.0.0.0:$port", s"127.0.0.1:${port + 1}")) assert(status(host) == 403, host)
      assert(asked.get == 0)
    }
  }

  test("what is no POST of JSON to the address is told so, and a preflight of a browser gets no leave") {
    withDoor() { (_, port) =>
      val here = s"127.0.0.1:$port"
      for (method <- Seq("GET", "DELETE", "PUT")) assert(RawHttp.send(port, RawHttp.post(here, Seq(json), "", method = method))._1 == 405, method)
      assert(RawHttp.send(port, RawHttp.post(here, Seq("Content-Type: text/plain"), "{}"))._1 == 415)
      assert(RawHttp.send(port, RawHttp.post(here, Seq(json), "{}", path = "/mcp/more"))._1 == 404)
      assert(RawHttp.send(port, RawHttp.post(here, Seq("Origin: https://evil.example", "Access-Control-Request-Method: POST"), "", method = "OPTIONS"))._1 == 403)
    }
  }

  test("it listens at the loopback address alone") {
    withDoor() { (door, port) =>
      assert(door.address.getAddress.nn.isLoopbackAddress)
      val others = NetworkInterface.getNetworkInterfaces.nn.asScala.filter(_.isUp).flatMap(_.getInetAddresses.nn.asScala).filterNot(_.isLoopbackAddress).toSeq
      if (others.isEmpty) cancel("this machine has no other address")
      for (address <- others) assertThrows[java.io.IOException](new Socket(address, port).close())
    }
  }

  test("a body without an end is cut off, one that says it is large is not read") {
    withDoor() { (_, port) =>
      val head = s"POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n$json\r\nConnection: close\r\n"
      Using.resource(new Socket(InetAddress.getLoopbackAddress, port)) { socket =>
        val out = socket.getOutputStream.nn
        out.write(s"${head}Transfer-Encoding: chunked\r\n\r\n".getBytes)
        val chunk = s"10000\r\n${"x" * 65536}\r\n".getBytes
        val sent = try {
          for (_ <- 0 until 4000) out.write(chunk)
          4000
        } catch {
          case _: java.io.IOException => 0
        }
        assert(sent == 0, "250 MB were taken")
      }
      val began = System.nanoTime()
      assert(Set(0, 413).contains(RawHttp.send(port, s"${head}Content-Length: 999999999999\r\n\r\n{}")._1))
      assert(System.nanoTime() - began < 20e9)
      assert(RawHttp.send(port, RawHttp.post(s"127.0.0.1:$port", Seq(json), "{}"))._1 == 200, "the next one is answered")
    }
  }

  test("those who begin a request and do not end it keep nobody else out, and are cut off") {
    withDoor() { (_, port) =>
      val slow = for (i <- 0 until 40) yield {
        val socket = new Socket(InetAddress.getLoopbackAddress, port)
        val head = s"POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n"
        socket.getOutputStream.nn.write((if (i % 2 == 0) head else s"$head$json\r\nContent-Length: 100\r\n\r\n{").getBytes)
        socket
      }
      try {
        Thread.sleep(300)
        slow.foreach(_.setSoTimeout(25_000))
        for (socket <- slow) RawHttp.answerOf(socket)
        assert(RawHttp.send(port, RawHttp.post(s"127.0.0.1:$port", Seq(json), "{}"))._1 == 200)
      } finally slow.foreach(_.close())
    }
  }

  test("a thousand at once: each is answered or told that there are too many, and then all is as before") {
    withDoor { (_, _) =>
      Thread.sleep(5)
      McpReply(200, Json.of())
    } { (_, port) =>
      val request = RawHttp.post(s"127.0.0.1:$port", Seq(json), "{}")
      Using.resource(Executors.newFixedThreadPool(100).nn) { threads =>
        val statuses = threads.invokeAll((0 until 1000).map(_ => (() => {
          try RawHttp.send(port, request)._1 catch { case _: java.io.IOException => 0 }
        }): Callable[Int]).asJava).nn.asScala.map(_.get)
        info(statuses.groupMapReduce(identity)(_ => 1)(_ + _).toString)
        assert(statuses.toSet.subsetOf(Set(0, 200, 503)) && statuses.count(_ == 200) > 50)
      }
      assert(RawHttp.send(port, request)._1 == 200)
    }
  }

  test("a close cuts off those who wait, and the port is free again") {
    val (isIn, never) = (new CountDownLatch(1), new CountDownLatch(1))
    val door = new RemoteDoor(0, { (_, _) =>
      isIn.countDown()
      never.await(20, TimeUnit.SECONDS)
      McpReply(200, Json.of())
    })
    val port = door.address.getPort
    assertThrows[BindException](new RemoteDoor(port, (_, _) => McpReply(200, null)))
    val waiting = Thread.ofVirtual().nn.start(() => { val _ = scala.util.Try(RawHttp.send(port, RawHttp.post(s"127.0.0.1:$port", Seq(json), "{}"))) }).nn
    isIn.await()
    door.close()
    assert(waiting.join(java.time.Duration.ofSeconds(5)))
    new RemoteDoor(port, (_, _) => McpReply(200, null)).close()
  }
}
