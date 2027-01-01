package com.example.util

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Exact currency arithmetic helpers using [BigDecimal] (HALF_UP, 2 decimal places) and integer
 * paise ([Long]) to eliminate IEEE-754 floating-point drift (e.g. 0.1 + 0.2 != 0.3) while keeping
 * persisted Room/Firestore [Double] fields 100% backward-compatible.
 */
object CurrencyMath {

    private val PAISE_MULTIPLIER = BigDecimal(100)

    fun toBigDecimal(value: Double): BigDecimal {
        if (!value.isFinite()) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)
    }

    fun roundRupees(value: Double): Double = toBigDecimal(value).toDouble()

    fun toPaise(value: Double): Long =
        toBigDecimal(value).multiply(PAISE_MULTIPLIER).longValueExact()

    fun fromPaise(paise: Long): Double =
        BigDecimal.valueOf(paise, 2).toDouble()

    fun sumRupees(values: Iterable<Double>): Double {
        var total = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        for (v in values) {
            total = total.add(toBigDecimal(v))
        }
        return total.setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    fun multiplyRupees(unitPrice: Double, qty: Int): Double {
        if (qty <= 0) return 0.0
        return toBigDecimal(unitPrice)
            .multiply(BigDecimal(qty))
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
    }

    fun subtractRupees(a: Double, b: Double): Double =
        toBigDecimal(a).subtract(toBigDecimal(b)).setScale(2, RoundingMode.HALF_UP).toDouble()

    fun varianceRupees(counted: Double, expected: Double): Double =
        subtractRupees(counted, expected)
}
