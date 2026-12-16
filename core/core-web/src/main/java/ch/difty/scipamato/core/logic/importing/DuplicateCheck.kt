package ch.difty.scipamato.core.logic.importing

import ch.difty.scipamato.common.persistence.paging.PaginationRequest
import ch.difty.scipamato.common.persistence.paging.Sort
import ch.difty.scipamato.core.entity.Paper
import ch.difty.scipamato.core.entity.search.PaperFilter
import ch.difty.scipamato.core.logic.importing.SkipReason.Duplicate.Field
import ch.difty.scipamato.core.persistence.PaperService
import kotlin.jvm.optionals.getOrNull

/**
 * Checks the records of one RIS file, passed in file order, for duplicates: first against the earlier importable
 * records of the file, then against the existing papers of [paperService], looked up in [languageCode].
 */
internal class DuplicateCheck(private val paperService: PaperService, private val languageCode: String) {

    private val seen = mutableMapOf<Pair<Field, Any>, MappedPaper>()
    private val seenSimilar = mutableMapOf<Triple<String?, Int?, String>, MappedPaper>()

    /**
     * Returns [mapped] skipped as duplicate if it is one; otherwise remembers it, if importable, for the later records.
     */
    fun check(mapped: MappedPaper): MappedPaper {
        if (mapped.skipReason != null) return mapped
        val duplicate = mapped.inFileDuplicate() ?: mapped.existingDuplicate()
        if (duplicate == null) mapped.identifiers().forEach { seen[it] = mapped }
        return duplicate?.let { mapped.copy(skipReason = it) } ?: mapped.withPossibleDuplicates()
    }

    private fun MappedPaper.withPossibleDuplicates(): MappedPaper {
        val earlier = seenSimilar.getOrPut(paper.similarityKey()) { this }
        if (earlier !== this) return copy(findings = findings + Finding.PossibleDuplicateInFile(earlier.firstLineNumber, earlier.lastLineNumber))
        val filter = PaperFilter().apply {
            authorMask = paper.firstAuthor
            publicationYearFrom = paper.publicationYear
            publicationYearUntil = paper.publicationYear
        }
        val numbers = paperService.findPageByFilter(filter, PaginationRequest(Sort.Direction.ASC, "number"))
            .filter { it.similarityKey() == paper.similarityKey() }
            .mapNotNull { it.number }
        return if (numbers.isEmpty()) this else copy(findings = findings + Finding.PossibleDuplicate(numbers))
    }

    private fun MappedPaper.identifiers(): List<Pair<Field, Any>> = listOfNotNull(
        paper.pmId?.let { Field.PMID to it },
        paper.doi?.let { Field.DOI to it },
        exportedNumber?.let { Field.NUMBER to it },
    )

    private fun MappedPaper.inFileDuplicate(): SkipReason? =
        identifiers().firstNotNullOfOrNull { id ->
            seen[id]?.let { SkipReason.DuplicateInFile(id.first, it.firstLineNumber, it.lastLineNumber) }
        }

    private fun MappedPaper.existingDuplicate(): SkipReason? =
        existingNumbers("pmId", paper.pmId)?.let { SkipReason.Duplicate(Field.PMID, it) }
            ?: existingNumbers("doi", paper.doi)?.let { SkipReason.Duplicate(Field.DOI, it) }
            ?: exportedNumber?.takeIf { paperService.findByNumber(it, languageCode).isPresent }
                ?.let { SkipReason.Duplicate(Field.NUMBER, listOf(it)) }

    private fun existingNumbers(fieldName: String, value: Any?): List<Long>? =
        paperService.hasDuplicateFieldNextToCurrent(fieldName, value, null).getOrNull()?.split(',')?.map(String::toLong)
}

private fun Paper.similarityKey() = Triple(firstAuthor?.lowercase(), publicationYear, title.normalised())

private fun String?.normalised(): String = orEmpty().filter(Char::isLetterOrDigit).lowercase()
