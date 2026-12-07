package com.example.data.engine

/**
 * Compares strings using natural human numeric ordering (e.g., "1", "2", "10" instead of "1", "10", "2").
 */
object NaturalOrderComparator : Comparator<String> {

    override fun compare(a: String?, b: String?): Int {
        if (a === b) return 0
        if (a == null) return -1
        if (b == null) return 1

        var i = 0
        var j = 0
        val lenA = a.length
        val lenB = b.length

        while (i < lenA && j < lenB) {
            val charA = a[i]
            val charB = b[j]

            if (charA.isDigit() && charB.isDigit()) {
                // Skip leading zeros for numeric magnitude comparison, keeping count as tie-breaker
                var startA = i
                while (startA < lenA && a[startA] == '0') startA++
                var endA = startA
                while (endA < lenA && a[endA].isDigit()) endA++

                var startB = j
                while (startB < lenB && b[startB] == '0') startB++
                var endB = startB
                while (endB < lenB && b[endB].isDigit()) endB++

                val numLenA = endA - startA
                val numLenB = endB - startB
                if (numLenA != numLenB) {
                    return numLenA.compareTo(numLenB)
                }

                for (k in 0 until numLenA) {
                    val cmp = a[startA + k].compareTo(b[startB + k])
                    if (cmp != 0) return cmp
                }

                // If numeric values are equal, shorter zero-prefix comes first (e.g., "01" vs "1")
                val totalLenA = endA - i
                val totalLenB = endB - j
                if (totalLenA != totalLenB) {
                    return totalLenA.compareTo(totalLenB)
                }

                i = endA
                j = endB
            } else {
                val lowerA = charA.lowercaseChar()
                val lowerB = charB.lowercaseChar()
                if (lowerA != lowerB) {
                    return lowerA.compareTo(lowerB)
                }
                i++
                j++
            }
        }

        return (lenA - i).compareTo(lenB - j)
    }
}
