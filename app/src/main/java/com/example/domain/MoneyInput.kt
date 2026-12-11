package com.example.domain

/**
 * Parses an amount typed by the user. Accepts Bangla digits (০-৯), commas, spaces, "৳"/"Tk"
 * so a Bangla keyboard never turns "৫০০" into 0 and blocks a deposit / withdraw.
 */
fun parseMoneyInput(raw: String): Double? {
    val bn = "০১২৩৪৫৬৭৮৯"
    val sb = StringBuilder()
    for (ch in raw.trim()) {
        val i = bn.indexOf(ch)
        when {
            i >= 0 -> sb.append('0' + i)
            ch.isDigit() || ch == '.' -> sb.append(ch)
            ch == '٫' -> sb.append('.')
            else -> Unit // drop ৳, Tk, commas, spaces
        }
    }
    val v = sb.toString().toDoubleOrNull() ?: return null
    return if (v.isFinite() && v >= 0.0) v else null
}
