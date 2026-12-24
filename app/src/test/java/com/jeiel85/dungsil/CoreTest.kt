package com.jeiel85.dungsil

import com.jeiel85.dungsil.core.BODY
import com.jeiel85.dungsil.core.Book
import com.jeiel85.dungsil.core.Course
import com.jeiel85.dungsil.core.DRIFT
import com.jeiel85.dungsil.core.Flight
import com.jeiel85.dungsil.core.HARD
import com.jeiel85.dungsil.core.HEAD
import com.jeiel85.dungsil.core.HIGH
import com.jeiel85.dungsil.core.REACH
import com.jeiel85.dungsil.core.SKIP
import com.jeiel85.dungsil.core.TICK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    /** Flies a course with a flame that is told for every tick, to its end. */
    private fun fly(course: Course, flame: (tick: Int, flight: Flight) -> Boolean): Flight {
        val f = Flight(course); var t = 0
        while (!f.done) { f.step(flame(t, f)); t++; assertTrue("a flight ends", t < 200_000) }
        return f
    }

    @Test fun `a course is the same every time, and grows with its number`() {
        for (n in listOf(1, 2, 7, 30)) {
            val a = Course(n); val b = Course(n)
            assertEquals(a.length, b.length, 0f); assertEquals(a.stars.map { it.x to it.y }, b.stars.map { it.x to it.y }); assertTrue(a.pilot.contentEquals(b.pilot))
            for (x in 0..a.length.toInt() step 7) assertEquals(a.ground(x.toFloat()), b.ground(x.toFloat()), 0f)
        }
        assertTrue(Course(1).stars.map { it.y } != Course(2).stars.map { it.y })
        assertEquals(420f, Course(1).length, 0f); assertEquals(900f, Course(13).length, 0f); assertEquals(900f, Course(40).length, 0f)
        assertTrue(Course(13).stars.size > Course(1).stars.size); assertEquals(listOf(0, 1, 2, 3, 0), (1..5).map { Course(it).season })
        // A flight lasts between a quarter of a minute and three quarters.
        for (n in 1..40) assertTrue(Course(n).length / DRIFT in 15f..45f)
    }

    @Test fun `the hills leave room to fly, and the stars hang in it`() {
        for (n in 1..60) {
            val c = Course(n); var x = 0f; var highest = 0f
            while (x <= c.length) { val g = c.ground(x); assertTrue("course $n at $x: $g", g in 7.9f..52f); highest = maxOf(highest, g); x += .5f }
            assertEquals(8f, c.ground(0f), .01f); assertEquals(8f, c.ground(c.length), .01f)   // flat where a flight begins and ends
            assertTrue("course $n has hills: $highest", highest > 16f)
            assertTrue("course $n has ${c.stars.size} stars", c.stars.size in 15..90)
            for (s in c.stars) {
                assertTrue(s.x in 40f..c.length - 30f)
                assertTrue("course $n: a star at ${s.x} hangs at ${s.y} over ground ${c.ground(s.x)}", s.y >= c.ground(s.x) + BODY && s.y <= HIGH - HEAD)
            }
            assertEquals(c.stars.map { it.x }.sorted(), c.stars.map { it.x })
            assertTrue(c.stars.zipWithNext().all { (a, b) -> b.x - a.x >= 8.5f })
        }
    }

    @Test fun `every star of every course can be gathered in one flight, without touching anything`() {
        for (n in (1..80) + (81..2000 step 37) + listOf(9999)) {
            val c = Course(n); val f = fly(c) { t, _ -> c.pilot.getOrElse(t) { false } }
            assertEquals("course $n", c.stars.size, f.gathered); assertEquals("course $n", 0, f.bumps); assertEquals(c.stars.size, f.best); assertTrue(f.got.all { it })
        }
    }

    @Test fun `the flame lifts, the cool air sinks, and hills and sky only turn the lantern back`() {
        val c = Course(3)
        // Never burning: the lantern comes down onto the hills with a bump and rides along them to the end. Where a hill falls away under it, it comes down again;
        // the little skips after a bump are not bumps of their own.
        val down = Flight(c); val at = ArrayList<Int>(); var t = 0
        while (!down.done) { if (down.step(false).bumped) at += t; t++; assertTrue(down.y >= c.ground(down.x) + BODY - .01f) }
        assertEquals(at.size, down.bumps); assertTrue("bumps at $at", at.size in 1..12 && at.zipWithNext().all { (a, b) -> b - a >= SKIP }); assertTrue(down.gathered < c.stars.size)
        // Coming down slowly is no bump: lowered onto flat ground with a little flame, the lantern only settles.
        val gentle = Course(1); val soft = Flight(gentle); var touched = false
        while (soft.x < 250f) { soft.step(soft.rising < -HARD * .6f); if (soft.y <= gentle.ground(soft.x) + BODY + .01f) touched = true }
        assertTrue(touched); assertEquals(0, soft.bumps)
        // Always burning: it rises to the top of the sky and stays under it.
        var top = 0f; val up = fly(c) { _, f -> top = maxOf(top, f.y); assertTrue(f.y <= HIGH - HEAD + .01f); true }
        assertEquals(HIGH - HEAD, top, .01f); assertEquals(0, up.bumps)
        // A second of flame from rest lifts it, and it goes on rising for a moment after the flame is out.
        val f = Flight(Course(1)); val from = f.y; repeat(120) { f.step(true) }; val lit = f.y; assertTrue(lit > from + 10f); assertTrue(f.rising > 0f)
        repeat(30) { f.step(false) }; assertTrue(f.y > lit); repeat(240) { f.step(false) }; assertTrue(f.y < lit)
        // Time is counted in ticks: so many ticks, so far to the right.
        assertEquals(DRIFT * TICK * 390, f.x, .01f)
    }

    @Test fun `a run of stars ends with a star missed or a hill touched`() {
        val c = Course(1); val f = Flight(c); var t = 0
        // The pilot's way up to the sixth star, then the flame is left out until the lantern has come down.
        while (f.gathered < 6) { val now = f.step(c.pilot[t++]); assertFalse(now.bumped) }
        assertEquals(6, f.run); assertEquals(6, f.best)
        var bumped = false; while (!bumped && !f.done) bumped = f.step(false).bumped
        assertTrue(bumped); assertEquals(0, f.run); assertTrue(f.best >= 6); assertTrue(f.bumps >= 1)
        // A star passed too far away is lost for this flight, and a step after the end does nothing.
        val all = fly(c) { _, _ -> true }; assertTrue(all.gathered < c.stars.size); assertTrue(all.best <= all.gathered)
        val x = all.x; val n = all.step(true); assertEquals(0, n.gathered); assertEquals(x, all.x, 0f)
        // Gathering is by nearness to the middle of the lantern.
        val g = Flight(c); var k = 0; while (g.gathered == 0) g.step(c.pilot[k++])
        val s = c.stars[0]; assertTrue((s.x - g.x) * (s.x - g.x) + (s.y - g.y) * (s.y - g.y) <= REACH * REACH + .01f); assertTrue(g.got[0])
    }

    @Test fun `a hand that is not the pilot's gathers some stars and loses some`() {
        // Someone who holds and lets go at their own pace, steering roughly at the next star: most of the stars, seldom all.
        var sum = 0; var of = 0
        for (n in 1..20) {
            val c = Course(n); val random = Random(n); var hold = false
            val f = fly(c) { t, f ->
                if (t % 18 == 0) { val next = c.stars.firstOrNull { it.x > f.x + 2f }; hold = if (next == null) random.nextBoolean() else f.y + f.rising * .3f < next.y + random.nextDouble(-4.0, 4.0) }
                hold
            }
            sum += f.gathered; of += c.stars.size; assertTrue("course $n: ${f.gathered} of ${c.stars.size}", f.gathered >= c.stars.size / 3)
            // The longest run is never longer than the longest unbroken row of gathered stars, and is that row when nothing was touched:
            // a star missed breaks the run even though it is only known to be missed after the next one is in hand.
            var row = 0; var longest = 0; for (g in f.got) { row = if (g) row + 1 else 0; longest = maxOf(longest, row) }
            assertTrue("course $n: best ${f.best}, longest row $longest", f.best <= longest); if (f.bumps == 0) assertEquals("course $n", longest, f.best)
            assertTrue(f.gathered < c.stars.size || f.best == c.stars.size)
        }
        assertTrue("$sum of $of", sum > of * .6)
    }

    @Test fun `the run is counted by the order of the stars, not by the moment each is known to be missed`() {
        // Flown by the pilot, but with the flame held back for a while in the middle of a row, so that a star is missed and the ones after it are gathered again.
        var seen = 0
        for (n in 1..40) for (after in listOf(3, 7, 12)) for (gap in listOf(14, 20, 26, 32)) {
            val c = Course(n); val f = Flight(c); var t = 0; var until = -1; var missed = false
            while (!f.done) {
                if (until < 0 && f.gathered == after) until = t + gap
                val flame = if (t < until) false else c.pilot.getOrElse(t) { false }
                f.step(flame); t++
                // After every tick: the run is the unbroken row ending at the last star gathered, unless a later star is already behind or a hill was touched since.
                val lastGot = f.got.lastIndexOf(true); var row = 0; var j = lastGot; while (j >= 0 && f.got[j]) { row++; j-- }
                val behind = c.stars.indices.lastOrNull { c.stars[it].x < f.x - 7.5f } ?: -1
                if (f.bumps == 0) assertEquals("course $n, after $after, gap $gap, tick $t", if (behind > lastGot) 0 else row, f.run) else assertTrue(f.run <= row)
                if (f.got.indices.any { it < lastGot && !f.got[it] }) missed = true
            }
            if (missed && f.bumps == 0) seen++
        }
        assertTrue("flights with a star missed in the middle and no bump: $seen", seen >= 10)
    }

    @Test fun `what is kept between flights`() {
        val book = Book(); assertEquals(1, book.next); assertEquals(0, book.flown); assertNull(book.most(1)); assertEquals("1;1;", book.log)
        val first = fly(Course(1)) { _, _ -> false }; book.keep(first)
        assertEquals(2, book.next); assertEquals(1, book.flown); assertEquals(first.gathered, book.most(1)); assertNull(book.most(2))
        // Flown again and better, the count rises; flown again and worse, it stays.
        val c = Course(1); val well = fly(c) { t, _ -> c.pilot.getOrElse(t) { false } }; book.choose(1); assertEquals(1, book.next); book.keep(well)
        assertEquals(c.stars.size, book.most(1)); assertEquals(2, book.next); book.choose(1); book.keep(first); assertEquals(c.stars.size, book.most(1))
        // Only courses flown, and the first not flown, can be chosen.
        book.choose(3); assertEquals(2, book.next); book.choose(0); assertEquals(2, book.next)
        book.keep(fly(Course(2)) { _, _ -> true }); book.keep(fly(Course(3)) { _, _ -> true }); assertEquals(4, book.next); assertEquals(3, book.flown)
        // A course far ahead is not kept.
        book.keep(fly(Course(9)) { _, _ -> true }); assertEquals(3, book.flown)
        book.choose(2); val back = Book(book.log); assertEquals(book.log, back.log); assertEquals(2, back.next); assertEquals(3, back.flown); assertEquals(book.most(3), back.most(3))
        for (nonsense in listOf("", "x", "2;1;", "1;0;", "1;3;5", "1;1;5.x", "1;1;999", "1;2;-1", "1;;", "1;1", "1;1;5;7")) assertEquals(nonsense, "1;1;", Book(nonsense).log)
        assertEquals("1;1;5", Book("1;1;5").log); assertEquals("1;2;5", Book("1;2;5").log)
    }
}
