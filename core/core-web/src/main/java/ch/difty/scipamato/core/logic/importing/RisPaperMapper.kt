package ch.difty.scipamato.core.logic.importing

import ch.difty.kris.RisImportResult
import ch.difty.scipamato.core.entity.Paper

/**
 * Maps a [RisImportResult] (a RIS record as imported by KRis) to a [MappedPaper].
 */
class RisPaperMapper(private val pmIdSource: PmIdSource = PmIdSource.NONE) {

    fun map(result: RisImportResult): MappedPaper = MappedPaper(
        Paper().apply {
            title = result.record.title
            publicationYear = result.record.publicationYear?.toInt()
            originalAbstract = result.record.abstr
            doi = result.record.doi
            pmId = when (pmIdSource) {
                PmIdSource.NONE -> null
                PmIdSource.AN -> result.record.accessionNumber?.toInt()
                PmIdSource.ID -> result.record.referenceId?.toInt()
            }
            with(result.record) {
                location = if (volumeNumber == null) {
                    periodicalNameFullFormatJO
                } else {
                    val issuePart = issue?.let { " ($it)" } ?: ""
                    val endPagePart = endPage?.let { "-$it" } ?: ""
                    "$periodicalNameFullFormatJO. $publicationYear; $volumeNumber$issuePart: $startPage$endPagePart."
                }
            }
            authors = result.record.authors.joinToString(", ", postfix = ".") { author ->
                author.split(',').joinToString(" ") { it.removeSuffix(".") }
            }
        }
    )
}

/**
 * The [paper] mapped from a RIS record.
 */
data class MappedPaper(val paper: Paper)
