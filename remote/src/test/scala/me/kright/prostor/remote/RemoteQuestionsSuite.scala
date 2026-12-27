package me.kright.prostor.remote

import org.scalatest.funsuite.AnyFunSuite

import java.util.concurrent.{CompletableFuture, TimeUnit}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The thread of a test is the loop. */
class RemoteQuestionsSuite extends AnyFunSuite {
  private def withQuestions(beginS: Double = 10, answerS: Double = 10)(body: RemoteQuestions => Unit): Unit =
    Using.resource(new RemoteQuestions(Thread.currentThread, beginS, answerS))(body)

  private def tool(answer: RemoteArguments => RemoteAnswering): RemoteTool = RemoteTool("test", "for a test")(answer)

  private def asked(questions: RemoteQuestions, tool: RemoteTool): CompletableFuture[RemoteReply] =
    CompletableFuture.supplyAsync(() => questions.ask(tool, tool.argumentsOf(Json.of())), task => { val _ = Thread.ofVirtual().nn.start(task) }).nn

  private def textOf(reply: CompletableFuture[RemoteReply]): String = reply.get(20, TimeUnit.SECONDS).nn.answer.content.text

  /** @return how many turns it took */
  private def turnUntil(questions: RemoteQuestions, reply: CompletableFuture[RemoteReply]): Int = {
    var turns = 0
    while (!reply.isDone && turns < 10_000) {
      questions.turn(waitNs = 0)
      turns += 1
      Thread.sleep(1)
    }
    turns
  }

  private final class Slow(var turns: Int) extends RemoteAnswering {
    var isClosed = false

    override def poll(): RemoteAnswer | Null = {
      turns -= 1
      if (turns > 0) null else RemoteAnswer("at last")
    }

    override def close(): Unit = isClosed = true
  }

  test("a tool answers on the thread of the loop, one question a turn, in their order") {
    withQuestions() { questions =>
      val loop = Thread.currentThread
      val order = ArraySeq.newBuilder[Int]
      val replies = for (i <- 0 until 5) yield {
        val reply = asked(questions, tool { _ =>
          assert(Thread.currentThread eq loop)
          order += i
          RemoteAnswer(i.toString)
        })
        Thread.sleep(30)
        reply
      }
      for (i <- 0 until 5) {
        questions.turn(waitNs = 0)
        assert(order.result() == ArraySeq.range(0, i + 1))
      }
      assert(replies.map(textOf) == Seq("0", "1", "2", "3", "4"))
    }
  }

  test("an answer that takes many turns holds none of them up, and is closed at its end") {
    withQuestions() { questions =>
      val slow = new Slow(50)
      val reply = asked(questions, tool(_ => slow))
      assert(turnUntil(questions, reply) >= 50 && textOf(reply) == "at last" && slow.isClosed)
    }
  }

  test("what a tool throws is told to who asks, and the loop goes on: a refusal by its words, a fault by its place") {
    withQuestions() { questions =>
      val refused = asked(questions, tool(_ => throw new IllegalArgumentException("no such car")))
      turnUntil(questions, refused)
      assert(refused.get.nn.isError && textOf(refused) == "no such car")
      val failed = asked(questions, tool(_ => throw new RuntimeException("oh")))
      turnUntil(questions, failed)
      assert(failed.get.nn.isError && textOf(failed).contains("oh") && textOf(failed).contains("RemoteQuestionsSuite"))
      val next = asked(questions, tool(_ => RemoteAnswer("fine")))
      turnUntil(questions, next)
      assert(textOf(next) == "fine")
    }
  }

  test("a program that never answers does not keep who asks: it is told where the loop stands, and the question is not answered later") {
    withQuestions(beginS = 0.2) { questions =>
      var isAnswered = false
      val reply = asked(questions, tool { _ =>
        isAnswered = true
        RemoteAnswer("late")
      })
      val text = textOf(reply)
      assert(reply.get.nn.isError && text.contains("never has since its start") && text.contains("RemoteQuestionsSuite"), text)
      for (_ <- 0 until 3) questions.turn(waitNs = 0)
      assert(!isAnswered)
      val second = textOf(asked(questions, tool(_ => RemoteAnswer("late"))))
      assert(second.contains("stopped by a debugger") && !second.contains("never has"))
    }
  }

  test("an answer that does not come is given up, and its work is closed") {
    withQuestions(answerS = 0.2) { questions =>
      val slow = new Slow(Int.MaxValue)
      val reply = asked(questions, tool(_ => slow))
      turnUntil(questions, reply)
      assert(textOf(reply).contains("no answer after 0.2 s"))
      questions.turn(waitNs = 0)
      assert(slow.isClosed)
    }
  }

  test("of many questions at once sixteen wait, the others are told so at once") {
    withQuestions(beginS = 3) { questions =>
      val replies = for (_ <- 0 until 100) yield asked(questions, tool(_ => RemoteAnswer("fine")))
      Thread.sleep(500)
      assert(replies.count(_.isDone) == 84 && replies.filter(_.isDone).forall(textOf(_).startsWith("16 questions wait already")))
      for (_ <- 0 until 16) questions.turn(waitNs = 0)
      assert(replies.map(textOf).count(_ == "fine") == 16)
    }
  }

  test("at the end of the program all who wait are told, and those who come after") {
    val questions = new RemoteQuestions(Thread.currentThread, 10, 10)
    val slow = new Slow(Int.MaxValue)
    val first = asked(questions, tool(_ => slow))
    while (slow.turns == Int.MaxValue) questions.turn(waitNs = 0)
    val second = asked(questions, tool(_ => RemoteAnswer("fine")))
    Thread.sleep(50)
    questions.close()
    assert(textOf(first).startsWith("The door is shut") && textOf(second) == textOf(first) && slow.isClosed)
    assert(textOf(asked(questions, tool(_ => RemoteAnswer("fine")))) == textOf(first))
  }

  test("a loop that has nothing else to do stands still until a question comes, or its time is over") {
    withQuestions() { questions =>
      val began = System.nanoTime()
      questions.turn(waitNs = 100_000_000)
      assert(System.nanoTime() - began > 90_000_000)
      CompletableFuture.delayedExecutor(50, TimeUnit.MILLISECONDS).nn.execute(() => { val _ = asked(questions, tool(_ => RemoteAnswer("fine"))) })
      val again = System.nanoTime()
      questions.turn(waitNs = 10_000_000_000L)
      assert(System.nanoTime() - again < 5e9)
    }
  }
}
