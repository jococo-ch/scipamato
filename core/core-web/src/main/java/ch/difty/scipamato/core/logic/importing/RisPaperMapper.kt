package ch.difty.scipamato.core.logic.importing

import ch.difty.kris.RisImportResult
import ch.difty.kris.domain.RisRecord
import ch.difty.kris.domain.RisTag
import ch.difty.kris.domain.RisType
import ch.difty.scipamato.core.entity.Paper
import ch.difty.scipamato.core.logic.parsing.AuthorParserFactory
import jakarta.validation.Validator
import java.io.Serializable

private const val YEAR_DIGITS = 4

/** Upper bound of `Paper.publicationYear` validation (`@Max`). */
private const val MAX_PUBLICATION_YEAR = 2100

private val doiUrlPrefix = Regex("^https?://(dx\\.)?doi\\.org/")

private val mappedTags = setOf(
    RisTag.TI, RisTag.AU, RisTag.PY, RisTag.JO, RisTag.VL, RisTag.IS, RisTag.SP, RisTag.EP, RisTag.AB, RisTag.DO,
)

/**
 * Maps a [RisImportResult] (a RIS record as imported by KRis) to a [MappedPaper].
 * The PubMed ID is taken from the tag defined by [pmIdSource].
 * A record exported by the SciPaMaTo instance of the [brand] carries the [MappedPaper.exportedNumber].
 */
class RisPaperMapper(
    private val authorParserFactory: AuthorParserFactory,
    private val validator: Validator,
    private val pmIdSource: PmIdSource = PmIdSource.NONE,
    private val brand: String? = null,
) {

    fun map(result: RisImportResult): MappedPaper = with(result.record) {
        MappedPaper(
            paper = toPaper(),
            skipReason = skipReason(),
            findings = result.problems.map { Finding.Kris(it) } + mappingFindings(),
            firstLineNumber = result.firstLineNumber,
            lastLineNumber = result.lastLineNumber,
            exportedNumber = miscellaneous1?.toLongOrNull()?.takeIf { databaseName != null && databaseName == brand },
        )
    }

    private fun RisRecord.toPaper(): Paper = Paper().also { paper ->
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
        paper.intern = unmappedTagLines()
    }

    private fun RisRecord.unmappedTagLines(): String? =
        tagValues()
            .filter { (tag, value) -> tag !in mappedTags && tag.name != pmIdSource.name && value != RisType.JOUR }
            .flatMap { (tag, value) -> (value as? List<*> ?: listOf(value)).map { "$tag  - $it" } }
            .joinToString("\n")
            .ifEmpty { null }

    private fun RisRecord.mappingFindings(): List<Finding> = listOfNotNull(
        placeholder("PY", publicationYear).takeIf { validPublicationYear() == null },
        placeholder("JO", null).takeIf { periodicalNameFullFormatJO == null },
        doi?.let { invalid("DO", it) }?.takeIf { validDoi() == null },
        rawPmId()?.let { invalid(pmIdSource.name, it) }?.takeIf { pmId() == null },
    )

    private fun RisRecord.validDoi(): String? =
        doi?.replace(doiUrlPrefix, "")
            ?.takeIf { validator.validateValue(Paper::class.java, Paper.PaperFields.DOI.fieldName, it).isEmpty() }

    private fun RisRecord.pmId(): Int? = rawPmId()?.toIntOrNull()

    private fun RisRecord.rawPmId(): String? = when (pmIdSource) {
        PmIdSource.NONE -> null
        PmIdSource.AN -> accessionNumber
        PmIdSource.ID -> referenceId
    }
}

private fun RisRecord.skipReason(): SkipReason? = when {
    title.isNullOrBlank() -> SkipReason.NoTitle
    authors.isEmpty() -> SkipReason.NoAuthors
    else -> null
}

private fun placeholder(tag: String, rawValue: String?) =
    Finding.Mapping(Finding.Mapping.Kind.PLACEHOLDER, tag, rawValue ?: "")

private fun invalid(tag: String, rawValue: String) = Finding.Mapping(Finding.Mapping.Kind.INVALID, tag, rawValue)

private fun RisRecord.validPublicationYear(): Int? =
    publicationYear?.take(YEAR_DIGITS)?.toIntOrNull()?.takeIf { it in Paper.NA_PUBL_YEAR..MAX_PUBLICATION_YEAR }

private fun RisRecord.scipamatoAuthors(): String =
    authors.joinToString(", ", postfix = ".") { author ->
        author.split(',').joinToString(" ") { it.removeSuffix(".") }
    }

private fun RisRecord.location(): String? {
    if (periodicalNameFullFormatJO == null || volumeNumber == null) return periodicalNameFullFormatJO
    val issuePart = issue?.let { " ($it)" } ?: ""
    val endPagePart = endPage?.takeUnless { startPage?.contains('-') == true }?.let { "-$it" } ?: ""
    val year = validPublicationYear() ?: Paper.NA_PUBL_YEAR
    return "$periodicalNameFullFormatJO. $year; $volumeNumber$issuePart: $startPage$endPagePart."
}

/**
 * The [paper] mapped from a RIS record. A [skipReason] other than null means the paper must not be imported.
 * [exportedNumber] is the number of the paper in this SciPaMaTo instance if the record was exported from it.
 */
data class MappedPaper(
    val paper: Paper,
    val skipReason: SkipReason? = null,
    val findings: List<Finding> = emptyList(),
    val firstLineNumber: Int = 0,
    val lastLineNumber: Int = 0,
    val exportedNumber: Long? = null,
)

/**
 * The reason a RIS record is not imported.
 */
sealed interface SkipReason : Serializable {

    /** The record has no title. */
    data object NoTitle : SkipReason

    /** The record has no authors. */
    data object NoAuthors : SkipReason

    /** The [field] of the record is already assigned to the existing papers with the [numbers]. */
    data class Duplicate(val field: Field, val numbers: List<Long>) : SkipReason {

        /** The field identifying a paper. */
        enum class Field { PMID, DOI, NUMBER }
    }

    /** The [field] of the record equals the one of the earlier record of the file in lines [firstLineNumber] to [lastLineNumber]. */
    data class DuplicateInFile(val field: Duplicate.Field, val firstLineNumber: Int, val lastLineNumber: Int) : SkipReason
}
