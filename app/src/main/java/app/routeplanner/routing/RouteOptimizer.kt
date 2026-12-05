package app.routeplanner.routing

/**
 * Solves the fixed-endpoint travelling-salesman path problem:
 * node 0 is the start, node n-1 is the end, and every node in between must be
 * visited exactly once in whatever order minimises total cost.
 *
 * The cost matrix may be asymmetric (real drive times usually are: one-way streets,
 * turn restrictions), so every move is evaluated on actual directed costs.
 *
 * - Up to [exactLimit] intermediate stops: Held-Karp dynamic programming, provably optimal.
 * - Above that: nearest-neighbour construction followed by 2-opt and Or-opt local search
 *   until no improving move remains. Not guaranteed optimal, but typically within a few percent.
 */
class RouteOptimizer(private val exactLimit: Int = 15) {

    init {
        require(exactLimit in 0..20) { "exactLimit must be in 0..20 (memory is O(2^n * n))" }
    }

    /** Returns node indices in visiting order, always starting with 0 and ending with n-1. */
    fun optimize(cost: Array<DoubleArray>): List<Int> {
        val n = cost.size
        require(n >= 2) { "Need at least a start and an end node" }
        require(cost.all { it.size == n }) { "Cost matrix must be square" }

        val stops = n - 2
        return when {
            stops == 0 -> listOf(0, n - 1)
            stops <= exactLimit -> heldKarp(cost)
            else -> localSearch(cost, nearestNeighbour(cost))
        }
    }

    // ---------------------------------------------------------------- exact

    private fun heldKarp(c: Array<DoubleArray>): List<Int> {
        val n = c.size
        val m = n - 2            // intermediate stops, mapped to bits 0..m-1 (node = bit + 1)
        val end = n - 1
        val states = 1 shl m
        val full = states - 1
        // dp[mask * m + j]: cheapest cost from start, visiting exactly `mask`, ending at stop j.
        val dp = DoubleArray(states * m) { INF }
        val parent = IntArray(states * m) { -1 }

        for (j in 0 until m) dp[(1 shl j) * m + j] = c[0][j + 1]

        for (mask in 1..full) {
            for (j in 0 until m) {
                if (mask and (1 shl j) == 0) continue
                val cur = dp[mask * m + j]
                if (cur == INF) continue
                for (k in 0 until m) {
                    if (mask and (1 shl k) != 0) continue
                    val next = mask or (1 shl k)
                    val v = cur + c[j + 1][k + 1]
                    if (v < dp[next * m + k]) {
                        dp[next * m + k] = v
                        parent[next * m + k] = j
                    }
                }
            }
        }

        var best = INF
        var last = 0
        for (j in 0 until m) {
            val v = dp[full * m + j] + c[j + 1][end]
            if (v < best) { best = v; last = j }
        }

        val order = ArrayList<Int>(n)
        var mask = full
        var j = last
        while (j != -1) {
            order.add(j + 1)
            val p = parent[mask * m + j]
            mask = mask xor (1 shl j)
            j = p
        }
        order.reverse()
        return listOf(0) + order + listOf(end)
    }

    // ----------------------------------------------------------- heuristic

    private fun nearestNeighbour(c: Array<DoubleArray>): IntArray {
        val n = c.size
        val visited = BooleanArray(n).also { it[0] = true; it[n - 1] = true }
        val path = IntArray(n)
        path[n - 1] = n - 1
        var cur = 0
        for (pos in 1 until n - 1) {
            var best = -1
            for (k in 1 until n - 1) {
                if (!visited[k] && (best == -1 || c[cur][k] < c[cur][best])) best = k
            }
            visited[best] = true
            path[pos] = best
            cur = best
        }
        return path
    }

    private fun localSearch(c: Array<DoubleArray>, initial: IntArray): List<Int> {
        var path = initial
        var cost = pathCost(c, path)
        var improved = true
        while (improved) {
            improved = false

            // 2-opt: reverse path[i..k]. Endpoints (positions 0 and n-1) never move.
            val n = path.size
            for (i in 1 until n - 2) {
                for (k in i + 1 until n - 1) {
                    val cand = path.copyOf()
                    cand.reverse(i, k + 1)
                    val cc = pathCost(c, cand)
                    if (cc < cost - EPS) { path = cand; cost = cc; improved = true }
                }
            }

            // Or-opt: move a run of 1..3 consecutive stops to another position (kept in order).
            for (len in 1..3) {
                var i = 1
                while (i + len - 1 <= n - 2) {
                    val segment = path.copyOfRange(i, i + len)
                    val rest = path.copyOfRange(0, i) + path.copyOfRange(i + len, n)
                    // Insert before rest[p], p in 1..rest.size-1 (after start, before end).
                    for (p in 1 until rest.size) {
                        if (p == i) continue // same place
                        val cand = rest.copyOfRange(0, p) + segment + rest.copyOfRange(p, rest.size)
                        val cc = pathCost(c, cand)
                        if (cc < cost - EPS) { path = cand; cost = cc; improved = true; break }
                    }
                    i++
                }
            }
        }
        return path.toList()
    }

    companion object {
        private const val INF = Double.MAX_VALUE
        private const val EPS = 1e-9

        fun pathCost(c: Array<DoubleArray>, path: IntArray): Double {
            var total = 0.0
            for (i in 0 until path.size - 1) total += c[path[i]][path[i + 1]]
            return total
        }

        fun pathCost(c: Array<DoubleArray>, path: List<Int>): Double = pathCost(c, path.toIntArray())
    }
}
