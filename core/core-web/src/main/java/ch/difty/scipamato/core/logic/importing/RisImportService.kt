package ch.difty.scipamato.core.logic.importing

import ch.difty.kris.toRisImportResults
import ch.difty.scipamato.common.DateTimeService
import ch.difty.scipamato.core.config.ApplicationCoreProperties
import ch.difty.scipamato.core.entity.Paper
import ch.difty.scipamato.core.logic.parsing.AuthorParserFactory
import ch.difty.scipamato.core.persistence.PaperService
import jakarta.validation.Validator
import org.springframework.stereotype.Service
import java.io.InputStream
import java.time.format.DateTimeFormatter
import kotlin.jvm.optionals.getOrNull

private val provenanceTimeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/**
 * Imports papers from RIS files.
 */
interface RisImportService {

    /**
     * Reads the RIS records from the UTF-8 encoded [input] and maps them to papers without saving them,
     * taking the PubMed ID from the tag defined by [pmIdSource].
     */
    fun analyse(input: InputStream, pmIdSource: PmIdSource): List<MappedPaper>

    /**
     * Reads the RIS records from the UTF-8 encoded [input] of the file named [fileName], maps them to papers
     * as [analyse] does and saves each importable paper.
     */
    fun importPapers(input: InputStream, pmIdSource: PmIdSource, fileName: String): List<MappedPaper>
}

/**
 * [RisImportService] based on the graceful import of KRis.
 */
@Service
class KRisImportService(
    private val authorParserFactory: AuthorParserFactory,
    private val validator: Validator,
    private val paperService: PaperService,
    private val applicationProperties: ApplicationCoreProperties,
    private val dateTimeService: DateTimeService,
) : RisImportService {

    override fun analyse(input: InputStream, pmIdSource: PmIdSource): List<MappedPaper> =
        mapRecords(input, pmIdSource) { it }

    override fun importPapers(input: InputStream, pmIdSource: PmIdSource, fileName: String): List<MappedPaper> =
        mapRecords(input, pmIdSource) { mapped ->
            if (mapped.skipReason == null) mapped.copy(paper = save(mapped.withProvenance(fileName))) else mapped
        }

    private fun mapRecords(
        input: InputStream,
        pmIdSource: PmIdSource,
        handle: (MappedPaper) -> MappedPaper,
    ): List<MappedPaper> {
        val mapper = RisPaperMapper(authorParserFactory, validator, pmIdSource, applicationProperties.brand)
        val seen = mutableMapOf<Pair<SkipReason.Duplicate.Field, Any>, MappedPaper>()
        return input.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.toRisImportResults().map(mapper::map).map { it.checkedForDuplicates(seen) }.map(handle).toList()
        }
    }

    private fun MappedPaper.checkedForDuplicates(seen: MutableMap<Pair<SkipReason.Duplicate.Field, Any>, MappedPaper>): MappedPaper {
        val duplicate = if (skipReason == null) inFileDuplicate(seen) ?: existingDuplicate() else null
        if (skipReason == null && duplicate == null) identifiers().forEach { seen[it] = this }
        return duplicate?.let { copy(skipReason = it) } ?: this
    }

    private fun MappedPaper.identifiers(): List<Pair<SkipReason.Duplicate.Field, Any>> = listOfNotNull(
        paper.pmId?.let { SkipReason.Duplicate.Field.PMID to it },
        paper.doi?.let { SkipReason.Duplicate.Field.DOI to it },
        exportedNumber?.let { SkipReason.Duplicate.Field.NUMBER to it },
    )

    private fun MappedPaper.inFileDuplicate(seen: Map<Pair<SkipReason.Duplicate.Field, Any>, MappedPaper>): SkipReason? =
        identifiers().firstNotNullOfOrNull { id -> seen[id]?.let { SkipReason.DuplicateInFile(id.first, it.firstLineNumber, it.lastLineNumber) } }

    private fun MappedPaper.existingDuplicate(): SkipReason.Duplicate? =
        existingNumbers("pmId", paper.pmId)?.let { SkipReason.Duplicate(SkipReason.Duplicate.Field.PMID, it) }
            ?: existingNumbers("doi", paper.doi)?.let { SkipReason.Duplicate(SkipReason.Duplicate.Field.DOI, it) }
            ?: exportedNumber?.takeIf { paperService.findByNumber(it, applicationProperties.defaultLocalization).isPresent }
                ?.let { SkipReason.Duplicate(SkipReason.Duplicate.Field.NUMBER, listOf(it)) }

    private fun existingNumbers(fieldName: String, value: Any?): List<Long>? =
        paperService.hasDuplicateFieldNextToCurrent(fieldName, value, null).getOrNull()?.split(',')?.map(String::toLong)

    private fun MappedPaper.withProvenance(fileName: String): Paper = paper.also {
        val time = dateTimeService.currentDateTime.format(provenanceTimeFormat)
        val header = "RIS import $time, file $fileName, lines $firstLineNumber–$lastLineNumber"
        it.intern = listOfNotNull(header, it.intern).joinToString("\n")
    }

    private fun save(paper: Paper): Paper {
        paper.number = paperService.findLowestFreeNumberStartingFrom(applicationProperties.minimumPaperNumberToBeRecycled)
        return paperService.saveOrUpdate(paper) ?: paper
    }
}
