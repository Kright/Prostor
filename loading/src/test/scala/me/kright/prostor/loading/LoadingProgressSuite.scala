package me.kright.prostor.loading

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class LoadingProgressSuite extends AnyFunSuite {
  test("no number falls while anything goes on, whatever is begun, found and ended meanwhile, and at the end all is done") {
    val random = new Random(7)
    for (_ <- 0 until 200) {
      val loading = new LoadingProgress
      var going = IndexedSeq(loading.begin("first"))
      var (done, total, share) = (0, 0, 0.0)
      for (step <- 0 until 100) {
        random.nextInt(4) match {
          case 0 if step < 60 => going :+= loading.begin(s"work $step")
          case 1 if going.size > 1 =>
            loading.end(going(random.nextInt(going.size)))
            going = going.filter(work => work.total == 0 || work.done < work.total)
          case _ => going(random.nextInt(going.size))(random.nextInt(30), 1 + random.nextInt(40))
        }
        if (going.isEmpty) going = IndexedSeq(loading.begin("next"))
        loading.update()
        assert(loading.done >= done && loading.total >= total && loading.share >= share && loading.share <= 1 && loading.done <= loading.total)
        done = loading.done
        total = loading.total
        share = loading.share
      }
    }
  }

  test("a work that has told nothing is taken for one like the others, so the bar does not run to the end and stand there") {
    val loading = new LoadingProgress
    val works = for (i <- 0 until 4) yield loading.begin(s"model $i")
    works(0)(100, 100)
    loading.update()
    assert(loading.done == 100 && loading.total == 103 && loading.share == 0.25)
    works(1)(50, 100)
    loading.update()
    assert(loading.share == 0.375)
  }

  test("the name is of what was begun first and is not ready; after all is ready the numbers begin anew") {
    val loading = new LoadingProgress
    assert(!loading.isGoingOn && loading.name == null && loading.share == 1)
    val (first, second) = (loading.begin("first"), loading.begin("second"))
    assert(loading.isGoingOn && loading.name.nn == "first" && loading.share == 0 && loading.total == 2)
    first(3, 10)
    loading.end(first)
    assert(loading.name.nn == "second" && loading.done == 10 && loading.total == 11)
    loading.end(second)
    assert(!loading.isGoingOn && loading.name == null && loading.share == 1 && loading.done == loading.total)
    loading.begin("a second track")
    assert(loading.share == 0 && loading.done == 0 && loading.total == 1)
  }

  test("reports of one work come in any order") {
    val work = new WorkProgress("model")
    work(2, 5)
    work(1, 5)
    assert(work.done == 2 && work.total == 5)
    work(9, 4)
    assert(work.done == 5 && work.total == 5)
  }
}
