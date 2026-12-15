package ch.difty.scipamato.core.logic.importing

import ch.difty.kris.RisImportProblem

/**
 * Something noteworthy about a RIS record found while importing it, located by [lineNumber] and [tag]
 * with the [rawValue] concerned.
 */
sealed interface Finding {
    val lineNumber: Int?
    val tag: String
    val rawValue: String

    /** A [problem] reported by KRis while parsing the RIS lines. */
    data class Kris(val problem: RisImportProblem) : Finding {
        override val lineNumber: Int get() = problem.lineNumber
        override val tag: String get() = problem.tag
        override val rawValue: String get() = problem.rawValue
    }
}
