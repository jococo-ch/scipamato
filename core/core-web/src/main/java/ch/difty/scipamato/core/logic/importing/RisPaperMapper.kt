package ch.difty.scipamato.core.logic.importing

import ch.difty.kris.RisImportResult
import ch.difty.kris.domain.RisRecord
import ch.difty.scipamato.core.entity.Paper
import ch.difty.scipamato.core.logic.parsing.AuthorParserFactory
import jakarta.validation.Validator

private const val YEAR_DIGITS = 4

/** Upper bound of `Paper.publicationYear` validation (`@Max`). */
private const val MAX_PUBLICATION_YEAR = 2100

private val doiUrlPrefix = Regex("^https?://(dx\\.)?doi\\.org/")

/**
 * Maps a [RisImportResult] (a RIS record as imported by KRis) to a [MappedPaper].
 * The PubMed ID is taken from the tag defined by [pmIdSource].
 */
class RisPaperMapper(
    private val authorParserFactory: AuthorParserFactory,
    private val validator: Validator,
    private val pmIdSource: PmIdSource = PmIdSource.NONE,
) {

    fun map(result: RisImportResult): MappedPaper = with(result.record) {
        MappedPaper(
            Paper().also { paper ->
                paper.title = title
                paper.authors = scipamatoAuthors()
                paper.firstAuthor = authorParserFactory.createParser(paper.authors).firstAuthor
                paper.publicationYear = validPublicationYear() ?: Paper.NA_PUBL_YEAR
                paper.location = location() ?: Paper.NA_STRING
                paper.originalAbstract = abstr
                paper.doi = validDoi()
                paper.pmId = pmId()
                paper.goals = Paper.NA_STRING
                paper.resultExposureRange = "μg/m3"
            },
            skipReason = when {
                title.isNullOrBlank() -> SkipReason.NO_TITLE
                authors.isEmpty() -> SkipReason.NO_AUTHORS
                else -> null
            },
            findings = result.problems.map { Finding.Kris(it) } + listOfNotNull(
                Finding.Mapping(Finding.Mapping.Kind.PLACEHOLDER, "PY", publicationYear ?: "")
                    .takeIf { validPublicationYear() == null },
                Finding.Mapping(Finding.Mapping.Kind.PLACEHOLDER, "JO", "")
                    .takeIf { periodicalNameFullFormatJO == null },
                doi?.let { Finding.Mapping(Finding.Mapping.Kind.INVALID, "DO", it) }
                    ?.takeIf { validDoi() == null },
                rawPmId()?.let { Finding.Mapping(Finding.Mapping.Kind.INVALID, pmIdSource.name, it) }
                    ?.takeIf { pmId() == null },
            ),
            firstLineNumber = result.firstLineNumber,
            lastLineNumber = result.lastLineNumber,
        )
    }

    private fun RisRecord.validPublicationYear(): Int? =
        publicationYear?.take(YEAR_DIGITS)?.toIntOrNull()?.takeIf { it in Paper.NA_PUBL_YEAR..MAX_PUBLICATION_YEAR }

    private fun RisRecord.validDoi(): String? =
        doi?.replace(doiUrlPrefix, "")
            ?.takeIf { validator.validateValue(Paper::class.java, Paper.PaperFields.DOI.fieldName, it).isEmpty() }

    private fun RisRecord.scipamatoAuthors(): String =
        authors.joinToString(", ", postfix = ".") { author ->
            author.split(',').joinToString(" ") { it.removeSuffix(".") }
        }

    private fun RisRecord.location(): String? {
        if (periodicalNameFullFormatJO == null || volumeNumber == null) return periodicalNameFullFormatJO
        val issuePart = issue?.let { " ($it)" } ?: ""
        val endPagePart = endPage?.let { "-$it" } ?: ""
        val year = validPublicationYear() ?: Paper.NA_PUBL_YEAR
        return "$periodicalNameFullFormatJO. $year; $volumeNumber$issuePart: $startPage$endPagePart."
    }

    private fun RisRecord.pmId(): Int? = rawPmId()?.toIntOrNull()

    private fun RisRecord.rawPmId(): String? = when (pmIdSource) {
        PmIdSource.NONE -> null
        PmIdSource.AN -> accessionNumber
        PmIdSource.ID -> referenceId
    }
}

/**
 * The [paper] mapped from a RIS record. A [skipReason] other than null means the paper must not be imported.
 */
data class MappedPaper(
    val paper: Paper,
    val skipReason: SkipReason? = null,
    val findings: List<Finding> = emptyList(),
    val firstLineNumber: Int = 0,
    val lastLineNumber: Int = 0,
)

/**
 * The reason a RIS record is not imported.
 */
enum class SkipReason {
    /** The record has no title. */
    NO_TITLE,

    /** The record has no authors. */
    NO_AUTHORS,
}
