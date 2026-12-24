package com.jeiel85.dungsil.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/*
 * A paper lantern drifts to the right over hills, at night. While a finger is on the screen its flame burns and it rises; let go and it sinks.
 * Stars hang along a way that can be flown, and the lantern gathers the ones it passes close to.
 * Nothing ends a flight early: the hills and the top of the sky only turn the lantern back, and it loses the run of stars it had going.
 *
 * Lengths are in "paces": the sky is HIGH paces from the ground's lowest point to its top, whatever the screen, and a course is some hundreds of paces long.
 * Time moves in ticks of 1/120 of a second, so that a flight goes the same way on every screen and can be flown again in a test.
 */
/** How high the sky is. */
const val HIGH = 100f
/** One tick, in seconds. */
const val TICK = 1f / 120
/** How fast the lantern drifts to the right, in paces a second. */
const val DRIFT = 22f
/** How hard the flame lifts and the cool air pulls, in paces a second every second, and the fastest the lantern rises or sinks. */
const val LIFT = 60f
const val SINK = 34f
const val FASTEST = 30f
/** Half the lantern's height and width, for touching hills and the top of the sky. */
const val BODY = 5f
/** How near the lantern's middle has to pass to gather a star. */
const val REACH = 7.5f
/** The lantern never comes nearer the top of the sky than this. */
const val HEAD = 6f
/** Coming down on a hill faster than this, in paces a second, is a bump; slower, the lantern only settles on it. */
const val HARD = 9f
/** After a bump the lantern skips along the hill a little: for this many ticks that is still the same bump. */
const val SKIP = 90

class Star(val x: Float, val y: Float)

/**
 * One night's way: hills along the bottom, and stars to gather. Every number gives the same course.
 * Later courses are longer, their hills higher and their stars rise and fall more.
 */
class Course(val number: Int) {
    private val random = Random(number * 7919L + 11)
    /** The season of the course, for the colours of its sky: they come round every four. */
    val season = (number - 1) % 4
    val length = 420f + 40f * minOf(number - 1, 12)
    private val swell = 8f + 1.5f * minOf(number - 1, 10)  // how high the hills swell
    private val waves = List(3) { k -> Triple(random.nextDouble(.012, .02) * (k + 1), random.nextDouble(0.0, 2 * PI), 1f / (k + 1)) }

    /** How high the ground is at a place along the way: gentle hills, flat for a while at the start and the end. */
    fun ground(x: Float): Float {
        val hills = waves.sumOf { (often, shift, share) -> (sin(x * often + shift) * .5 + .5) * share } / waves.sumOf { it.third.toDouble() }
        val ease = (minOf(x, length - x) / 60f).coerceIn(0f, 1f)
        return 8f + (swell + 14f) * hills.toFloat() * ease
    }

    /** The stars, from left to right. They hang along a way a lantern can fly, so all of them can be gathered in one flight. */
    val stars: List<Star>
    /** The flame for every tick of that way: a pilot who gathers every star. */
    val pilot: BooleanArray

    init {
        // The way is flown here once, by a pilot who steers towards a height that wanders, and stars are hung where it went.
        val found = ArrayList<Star>(); val flame = ArrayList<Boolean>()
        val bends = 3 + minOf(number, 9) / 3; val reachOfBends = 14f + 2.2f * minOf(number - 1, 10)
        val drift = listOf(random.nextDouble(.012, .02), random.nextDouble(.02, .03) * (1 + (bends - 3) * .2)).map { it to random.nextDouble(0.0, 2 * PI) }
        var x = 0f; var y = START; var vy = 0f; var next = 40f; var cluster = 0
        while (x < length) {
            // The height the pilot wants: over the hills, swaying, never where the lantern cannot be.
            val floor = ground(x + 6f) + BODY + 6f
            val sway = drift.sumOf { (often, shift) -> sin(x * often + shift) } .toFloat() / drift.size
            val wish = (floor + 22f + reachOfBends * sway).coerceIn(floor, HIGH - HEAD - BODY - 4f)
            // It burns when it is below where it wants to be, looking a little ahead of its own fall.
            val on = y + vy * .35f < wish
            flame += on
            vy = (vy + (if (on) LIFT else -SINK) * TICK).coerceIn(-FASTEST, FASTEST); y += vy * TICK; x += DRIFT * TICK
            if (x >= next && x < length - 30f) {
                found += Star(x, y)
                // Stars come in little rows, with a longer stretch of dark between the rows.
                cluster++; next = x + if (cluster % 5 == 0) random.nextDouble(26.0, 40.0).toFloat() else 9f
            }
        }
        stars = found; pilot = flame.toBooleanArray()
    }

    companion object {
        /** Where a flight begins: a little above the flat ground of the start. */
        const val START = 40f
    }
}

/** What one tick did, for the screen and the sounds. */
class Tick(val gathered: Int, val bumped: Boolean)

/**
 * A lantern on its way over a course. `step` moves it one tick. A flight is not written down while it lasts: one left in the middle begins again.
 */
class Flight(val course: Course) {
    var x = 0f; private set
    var y = Course.START; private set
    var rising = 0f; private set
    /** Which stars have been gathered, by their place in the course's list. */
    val got = BooleanArray(course.stars.size)
    var gathered = 0; private set
    /**
     * How many stars in a row without missing one or touching anything, and the longest such run of the flight.
     * In a row means by their order along the way: the run is the unbroken row of gathered stars that ends with the last one gathered,
     * and it is nothing once a star after that one has been left behind.
     */
    var run = 0; private set
    var best = 0; private set
    var bumps = 0; private set
    /** The first star the lantern has not yet passed. */
    private var ahead = 0
    /** The last star gathered, by its place in the list, and the first star that can count towards the run (those before a bump do not). */
    private var last = -1
    private var from = 0
    /** Ticks since the last bump. */
    private var since = SKIP
    val done get() = x >= course.length

    /** One tick with the flame burning or not. */
    fun step(flame: Boolean): Tick {
        if (done) return Tick(0, false)
        rising = (rising + (if (flame) LIFT else -SINK) * TICK).coerceIn(-FASTEST, FASTEST)
        y += rising * TICK; x += DRIFT * TICK
        // The hills and the top of the sky turn it back, gently.
        var bumped = false
        val floor = course.ground(x) + BODY; val top = HIGH - HEAD
        if (y < floor) { y = floor; if (rising < -HARD && since >= SKIP) bumped = true; rising = abs(rising) * .2f }
        since = if (bumped) 0 else minOf(since + 1, SKIP)
        if (y > top) { y = top; rising = -abs(rising) * .2f }
        var now = 0
        // Stars near enough are gathered; one left behind ungathered ends the run.
        var k = ahead
        while (k < course.stars.size && course.stars[k].x <= x + REACH) {
            val s = course.stars[k]
            if (!got[k] && (s.x - x) * (s.x - x) + (s.y - y) * (s.y - y) <= REACH * REACH) { got[k] = true; gathered++; now++; if (k > last) last = k }
            k++
        }
        while (ahead < course.stars.size && course.stars[ahead].x < x - REACH) ahead++
        if (bumped) { bumps++; from = last + 1 }
        // The run is counted anew from what has been gathered. A star is only known to be missed once it is behind, and by then the next one may already be in hand:
        // counting as stars come would let a run go on over a gap, and then throw away the star after it.
        var row = 0
        if (ahead <= last + 1) { var j = last; while (j >= from && got[j]) { row++; j-- } }
        run = row; if (run > best) best = run
        return Tick(now, bumped)
    }
}

/**
 * What is kept between flights: which course comes next, and the most stars gathered on each course flown.
 * Written as "1;next;best of course 1.best of course 2…".
 */
class Book(saved: String = "") {
    private companion object { /** No more nights than this are kept. */ const val NIGHTS = 9999 }

    var next = 1; private set
    private val most = ArrayList<Int>()

    init {
        val parts = saved.split(";")
        if (parts.size == 3 && parts[0] == "1") {
            val n = parts[1].toIntOrNull(); val list = if (parts[2].isEmpty()) emptyList() else parts[2].split(".").map { it.toIntOrNull() }
            // Every course before the next one has been flown, and none can hold more stars than it has.
            if (n != null && null !in list && list.size <= NIGHTS && n in 1..minOf(list.size + 1, NIGHTS) && list.indices.all { list[it]!! in 0..Course(it + 1).stars.size }) { next = n; most += list.filterNotNull() }
        }
    }

    /** The most stars gathered on a course so far, or nothing if it has not been flown to its end. */
    fun most(course: Int) = most.getOrNull(course - 1)
    /** How many courses have been flown to the end. */
    val flown get() = most.size

    /** A flight came to its end. The course after it becomes the next one, if it was the newest. */
    fun keep(flight: Flight) {
        check(flight.done)
        val n = flight.course.number
        if (n > most.size + 1 || n > NIGHTS) return  // a course cannot be flown before the one before it
        if (n == most.size + 1) most += flight.gathered else if (flight.gathered > most[n - 1]) most[n - 1] = flight.gathered
        if (n == next && n < NIGHTS) next = n + 1
    }
    /** Chooses the course to fly next: any that has been flown, or the first that has not. */
    fun choose(course: Int) { if (course in 1..minOf(most.size + 1, NIGHTS)) next = course }

    val log get() = "1;$next;${most.joinToString(".")}"
}
