package me.kright.prostor.vulkan

import java.lang.foreign.{Arena, FunctionDescriptor, Linker, SymbolLookup, ValueLayout}
import java.lang.invoke.MethodHandle
import java.util.concurrent.CountDownLatch

import scala.util.Using

/** A thread that answers no handshake of the JVM for some seconds: it is in a native call that the JVM takes for Java code. What waits for all threads, as the
 * close of a shared arena, ends after it. */
final class DeafThread(seconds: Int = 1) extends AutoCloseable {
  private val isBegun = new CountDownLatch(1)
  private val beganNs = System.nanoTime()

  private val thread = Thread.ofPlatform().daemon().start { () =>
    isBegun.countDown()
    val _ = DeafThread.sleep(seconds)
  }
  isBegun.await()
  Thread.sleep(50)

  /** by the clock: who has waited for this thread goes on together with it */
  def isDeaf: Boolean = System.nanoTime() - beganNs < 900_000_000L * seconds

  override def close(): Unit = thread.join()
}


object DeafThread {
  /** whether `work` ends without waiting for other threads: once of five times is enough, for the JVM itself stops all of them now and then */
  def isFree(work: => Unit): Boolean = Iterator.range(0, 5).exists { _ =>
    Using.resource(new DeafThread) { other =>
      work
      other.isDeaf
    }
  }

  private val isWindows = System.getProperty("os.name").nn.startsWith("Windows")
  private val native: MethodHandle = {
    val linker = Linker.nativeLinker()
    val function = if (isWindows) SymbolLookup.libraryLookup("kernel32", Arena.global()).find("Sleep") else linker.defaultLookup().find("sleep")
    linker.downcallHandle(function.orElseThrow(), FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT), Linker.Option.critical(false))
  }
  // what the first call loads and links may wait for all threads itself
  sleep(0)

  private def sleep(seconds: Int): Unit = {
    val _ = native.invokeWithArguments(Integer.valueOf(if (isWindows) 1000 * seconds else seconds))
  }
}
