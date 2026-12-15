package ch.difty.scipamato.core.logic.importing

import ch.difty.kris.RisImportResult
import ch.difty.scipamato.core.entity.Paper

/**
 * Maps a [RisImportResult] (a RIS record as imported by KRis) to a [MappedPaper].
 */
class RisPaperMapper {

    fun map(result: RisImportResult): MappedPaper = MappedPaper(
        Paper().apply {
            title = result.record.title
            publicationYear = result.record.publicationYear?.toInt()
            with(result.record) {
                location = "$periodicalNameFullFormatJO. $publicationYear; $volumeNumber ($issue): $startPage-$endPage."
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
