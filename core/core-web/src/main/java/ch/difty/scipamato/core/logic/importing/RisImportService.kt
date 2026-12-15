package ch.difty.scipamato.core.logic.importing

import ch.difty.kris.toRisImportResults
import ch.difty.scipamato.core.logic.parsing.AuthorParserFactory
import jakarta.validation.Validator
import org.springframework.stereotype.Service
import java.io.InputStream

/**
 * Imports papers from RIS files.
 */
interface RisImportService {

    /**
     * Reads the RIS records from the UTF-8 encoded [input] and maps them to papers without saving them,
     * taking the PubMed ID from the tag defined by [pmIdSource].
     */
    fun analyse(input: InputStream, pmIdSource: PmIdSource): List<MappedPaper>
}

/**
 * [RisImportService] based on the graceful import of KRis.
 */
@Service
class KRisImportService(
    private val authorParserFactory: AuthorParserFactory,
    private val validator: Validator,
) : RisImportService {

    override fun analyse(input: InputStream, pmIdSource: PmIdSource): List<MappedPaper> {
        val mapper = RisPaperMapper(authorParserFactory, validator, pmIdSource)
        return input.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.toRisImportResults().map(mapper::map).toList()
        }
    }
}
