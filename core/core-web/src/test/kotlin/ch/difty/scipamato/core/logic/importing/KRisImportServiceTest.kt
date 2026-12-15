package ch.difty.scipamato.core.logic.importing

import ch.difty.scipamato.core.logic.parsing.AuthorParserFactory
import ch.difty.scipamato.core.logic.parsing.AuthorParserStrategy
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import jakarta.validation.Validation

internal class KRisImportServiceTest : FunSpec({

    val service = KRisImportService(
        AuthorParserFactory.create(AuthorParserStrategy.PUBMED),
        Validation.buildDefaultValidatorFactory().validator,
    )

    test("analysing the export of the sample database maps all six records") {
        val mapped = KRisImportServiceTest::class.java.getResourceAsStream("export.ris")!!.use { input ->
            service.analyse(input, PmIdSource.ID)
        }
        mapped.map { it.paper.pmId } shouldBe listOf(33471938, 35569389, 22473137, 28763933, 28243681, 24297858)
    }
})
