package app.routeplanner.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RouteOptimizerTest {

    private fun randomMatrix(n: Int, rnd: Random, symmetric: Boolean): Array<DoubleArray> {
        val xs = DoubleArray(n) { rnd.nextDouble(0.0, 100.0) }
        val ys = DoubleArray(n) { rnd.nextDouble(0.0, 100.0) }
        return Array(n) { i ->
            DoubleArray(n) { j ->
                if (i == j) 0.0 else {
                    val d = Math.hypot(xs[i] - xs[j], ys[i] - ys[j])
                    if (symmetric) d else d * rnd.nextDouble(0.8, 1.5) // one-way-street style asymmetry
                }
            }
        }
    }

    private fun bruteForce(c: Array<DoubleArray>): Double {
        val n = c.size
        val stops = (1 until n - 1).toMutableList()
        var best = Double.MAX_VALUE
        fun permute(k: Int) {
            if (k == stops.size) {
                best = minOf(best, RouteOptimizer.pathCost(c, listOf(0) + stops + listOf(n - 1)))
                return
            }
            for (i in k until stops.size) {
                java.util.Collections.swap(stops, k, i)
                permute(k + 1)
                java.util.Collections.swap(stops, k, i)
            }
        }
        permute(0)
        return best
    }

    private fun assertValidPath(path: List<Int>, n: Int) {
        assertEquals(n, path.size)
        assertEquals(0, path.first())
        assertEquals(n - 1, path.last())
        assertEquals((0 until n).toSet(), path.toSet())
    }

    @Test
    fun noStops() {
        val c = arrayOf(doubleArrayOf(0.0, 5.0), doubleArrayOf(5.0, 0.0))
        assertEquals(listOf(0, 1), RouteOptimizer().optimize(c))
    }

    @Test
    fun obviousLineOrder() {
        // Points on a line at x = 0, 3, 1, 2, 4 -> should visit 0,2,3,1,4.
        val x = doubleArrayOf(0.0, 3.0, 1.0, 2.0, 4.0)
        val c = Array(5) { i -> DoubleArray(5) { j -> Math.abs(x[i] - x[j]) } }
        assertEquals(listOf(0, 2, 3, 1, 4), RouteOptimizer().optimize(c))
    }

    @Test
    fun exactMatchesBruteForce() {
        val rnd = Random(42)
        repeat(40) {
            val n = rnd.nextInt(3, 10) // up to 8 stops
            val c = randomMatrix(n, rnd, symmetric = it % 2 == 0)
            val path = RouteOptimizer().optimize(c)
            assertValidPath(path, n)
            assertEquals(bruteForce(c), RouteOptimizer.pathCost(c, path), 1e-6)
        }
    }

    @Test
    fun startEqualsEndLocation() {
        // Round trip: start and end are the same physical place (distance 0 between them).
        val rnd = Random(7)
        val c = randomMatrix(8, rnd, symmetric = true)
        for (i in 0 until 8) { c[7][i] = c[0][i]; c[i][7] = c[i][0] }
        c[0][7] = 0.0; c[7][0] = 0.0
        val path = RouteOptimizer().optimize(c)
        assertValidPath(path, 8)
        assertEquals(bruteForce(c), RouteOptimizer.pathCost(c, path), 1e-6)
    }

    @Test
    fun heuristicIsValidAndNearOptimal() {
        val rnd = Random(1234)
        var worstGap = 0.0
        repeat(25) {
            val n = 10 // 8 stops -> brute force is cheap
            val c = randomMatrix(n, rnd, symmetric = it % 2 == 0)
            val path = RouteOptimizer(exactLimit = 0).optimize(c) // force heuristic
            assertValidPath(path, n)
            val opt = bruteForce(c)
            worstGap = maxOf(worstGap, RouteOptimizer.pathCost(c, path) / opt - 1)
        }
        assertTrue("heuristic worst gap too large: $worstGap", worstGap < 0.15)
    }

    @Test
    fun heuristicHandlesLargeInput() {
        val rnd = Random(99)
        val n = 120
        val c = randomMatrix(n, rnd, symmetric = false)
        val start = System.nanoTime()
        val path = RouteOptimizer().optimize(c)
        val ms = (System.nanoTime() - start) / 1e6
        assertValidPath(path, n)
        assertTrue("took $ms ms", ms < 10_000)
    }

    @Test
    fun exactAtLimitIsFast() {
        val rnd = Random(5)
        val c = randomMatrix(17, rnd, symmetric = false) // 15 stops -> Held-Karp
        val path = RouteOptimizer().optimize(c)
        assertValidPath(path, 17)
        // Exact result must be no worse than the heuristic.
        val heuristic = RouteOptimizer(exactLimit = 0).optimize(c)
        assertTrue(RouteOptimizer.pathCost(c, path) <= RouteOptimizer.pathCost(c, heuristic) + 1e-9)
    }
}
