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

    /** The record has the first author, publication year and title of the existing papers with the [numbers]. */
    data class PossibleDuplicate(val numbers: List<Long>) : Finding {
        override val lineNumber: Int? get() = null
        override val tag: String get() = "TI"
        override val rawValue: String get() = ""
    }

    /**
     * The record has the first author, publication year and title of the earlier record of the file
     * in lines [firstLineNumber] to [lastLineNumber].
     */
    data class PossibleDuplicateInFile(val firstLineNumber: Int, val lastLineNumber: Int) : Finding {
        override val lineNumber: Int? get() = null
        override val tag: String get() = "TI"
        override val rawValue: String get() = ""
    }

    /** A finding of the [kind] made by SciPaMaTo while mapping the RIS record to a paper. */
    data class Mapping(val kind: Kind, override val tag: String, override val rawValue: String) : Finding {
        override val lineNumber: Int? get() = null

        /** The kind of mapping finding. */
        enum class Kind {
            /** The value is missing or invalid, a placeholder was set instead. */
            PLACEHOLDER,

            /** The value is invalid for SciPaMaTo and was dropped. */
            INVALID,
        }
    }
}
