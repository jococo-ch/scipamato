package ch.difty.scipamato.core.logic.importing

import ch.difty.scipamato.common.DateTimeService
import ch.difty.scipamato.core.config.ApplicationCoreProperties
import ch.difty.scipamato.core.entity.Paper
import ch.difty.scipamato.core.entity.search.PaperFilter
import ch.difty.scipamato.core.logic.parsing.AuthorParserFactory
import ch.difty.scipamato.core.logic.parsing.AuthorParserStrategy
import ch.difty.scipamato.core.persistence.PaperService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.validation.Validation
import java.time.LocalDateTime
import java.util.Optional

internal class KRisImportServiceTest : FunSpec({

    val paperService = mockk<PaperService>()
    val applicationProperties = mockk<ApplicationCoreProperties>()
    val dateTimeService = mockk<DateTimeService>()

    val service = KRisImportService(
        AuthorParserFactory.create(AuthorParserStrategy.PUBMED),
        Validation.buildDefaultValidatorFactory().validator,
        paperService,
        applicationProperties,
        dateTimeService,
    )

    beforeTest {
        clearMocks(paperService)
        every { paperService.saveOrUpdate(any()) } answers { firstArg() }
        every { applicationProperties.minimumPaperNumberToBeRecycled } returns 8L
        every { paperService.findLowestFreeNumberStartingFrom(8L) } returns 4711L
        every { dateTimeService.currentDateTime } returns LocalDateTime.parse("2026-12-16T10:15:42")
        every { paperService.hasDuplicateFieldNextToCurrent(any(), any(), null) } returns Optional.empty()
        every { applicationProperties.brand } returns "SciPaMaTo"
        every { applicationProperties.defaultLocalization } returns "en"
        every { paperService.findByNumber(any(), any()) } returns Optional.empty()
        every { paperService.findPageByFilter(any(), any()) } returns emptyList()
    }

    test("analysing the export of the sample database maps all six records") {
        val mapped = KRisImportServiceTest::class.java.getResourceAsStream("export.ris")!!.use { input ->
            service.analyse(input, PmIdSource.ID)
        }
        mapped.map { it.paper.pmId } shouldBe listOf(33471938, 35569389, 22473137, 28763933, 28243681, 24297858)
    }

    test("importing saves the importable records only") {
        val ris = "TY  - JOUR\nTI  - First\nAU  - A,B.\nER  - \n\nTY  - JOUR\nAU  - A,B.\nER  - \n"
        service.importPapers(ris.byteInputStream(), PmIdSource.NONE, "test.ris")
        verify(exactly = 1) { paperService.saveOrUpdate(any<Paper>()) }
        verify { paperService.saveOrUpdate(match<Paper> { it.title == "First" }) }
    }

    test("importing assigns the lowest free paper number") {
        val ris = "TY  - JOUR\nTI  - First\nAU  - A,B.\nER  - \n"
        service.importPapers(ris.byteInputStream(), PmIdSource.NONE, "test.ris").single().paper.number shouldBe 4711L
    }

    test("importing notes the provenance in intern, followed by the unmapped tags") {
        val ris = "TY  - JOUR\nTI  - First\nAU  - A,B.\nN1  - A note\nER  - \n"
        service.importPapers(ris.byteInputStream(), PmIdSource.NONE, "test.ris").single().paper.intern shouldBe
            "RIS import 2026-12-16 10:15, file test.ris, lines 1\u20135\nN1  - A note"
    }

    test("analysing skips a record whose PMID is assigned to an existing paper") {
        every { paperService.hasDuplicateFieldNextToCurrent("pmId", 123, null) } returns Optional.of("3")
        val ris = "TY  - JOUR\nTI  - First\nAU  - A,B.\nID  - 123\nER  - \n"
        service.analyse(ris.byteInputStream(), PmIdSource.ID).single().skipReason shouldBe
            SkipReason.Duplicate(SkipReason.Duplicate.Field.PMID, listOf(3L))
    }

    test("analysing skips a record whose DOI is assigned to an existing paper") {
        every { paperService.hasDuplicateFieldNextToCurrent("doi", "10.1000/xyz", null) } returns Optional.of("5,7")
        val ris = "TY  - JOUR\nTI  - First\nAU  - A,B.\nDO  - 10.1000/xyz\nER  - \n"
        service.analyse(ris.byteInputStream(), PmIdSource.NONE).single().skipReason shouldBe
            SkipReason.Duplicate(SkipReason.Duplicate.Field.DOI, listOf(5L, 7L))
    }

    test("analysing skips a record exported by this SciPaMaTo whose number exists") {
        every { paperService.findByNumber(9323L, "en") } returns Optional.of(Paper())
        val ris = "TY  - JOUR\nTI  - First\nAU  - A,B.\nM1  - 9323\nDB  - SciPaMaTo\nER  - \n"
        service.analyse(ris.byteInputStream(), PmIdSource.NONE).single().skipReason shouldBe
            SkipReason.Duplicate(SkipReason.Duplicate.Field.NUMBER, listOf(9323L))
    }

    test("analysing skips a record whose PMID occurs in an earlier record of the file") {
        val record = "TY  - JOUR\nTI  - First\nAU  - A,B.\nID  - 123\nER  - \n"
        service.analyse("$record\n$record".byteInputStream(), PmIdSource.ID).map { it.skipReason } shouldBe
            listOf(null, SkipReason.DuplicateInFile(SkipReason.Duplicate.Field.PMID, 1, 5))
    }

    test("analysing skips a record whose DOI occurs in an earlier record of the file") {
        val record = "TY  - JOUR\nTI  - First\nAU  - A,B.\nDO  - 10.1000/xyz\nER  - \n"
        service.analyse("$record\n$record".byteInputStream(), PmIdSource.NONE).map { it.skipReason } shouldBe
            listOf(null, SkipReason.DuplicateInFile(SkipReason.Duplicate.Field.DOI, 1, 5))
    }

    test("analysing skips a record whose exported number occurs in an earlier record of the file") {
        val record = "TY  - JOUR\nTI  - First\nAU  - A,B.\nM1  - 9323\nDB  - SciPaMaTo\nER  - \n"
        service.analyse("$record\n$record".byteInputStream(), PmIdSource.NONE).map { it.skipReason } shouldBe
            listOf(null, SkipReason.DuplicateInFile(SkipReason.Duplicate.Field.NUMBER, 1, 6))
    }

    test("importing does not save a record whose PMID is assigned to an existing paper") {
        every { paperService.hasDuplicateFieldNextToCurrent("pmId", 123, null) } returns Optional.of("3")
        val ris = "TY  - JOUR\nTI  - First\nAU  - A,B.\nID  - 123\nER  - \n"
        service.importPapers(ris.byteInputStream(), PmIdSource.ID, "test.ris")
        verify(exactly = 0) { paperService.saveOrUpdate(any<Paper>()) }
    }

    test("analysing flags a record with first author, year and title of an existing paper as possible duplicate") {
        every { paperService.findPageByFilter(any(), any()) } returns listOf(
            Paper().apply { number = 12L; firstAuthor = "Pace"; publicationYear = 2021; title = "First" },
        )
        val ris = "TY  - JOUR\nTI  - First\nAU  - Pace,BS.\nPY  - 2021\nER  - \n"
        val mapped = service.analyse(ris.byteInputStream(), PmIdSource.NONE).single()
        mapped.skipReason shouldBe null
        mapped.findings.filterIsInstance<Finding.PossibleDuplicate>() shouldBe listOf(Finding.PossibleDuplicate(listOf(12L)))
    }

    test("analysing looks for possible duplicates among the papers of the same first author and year") {
        val ris = "TY  - JOUR\nTI  - First\nAU  - Pace,BS.\nPY  - 2021\nER  - \n"
        service.analyse(ris.byteInputStream(), PmIdSource.NONE)
        verify {
            paperService.findPageByFilter(
                match<PaperFilter> { it.authorMask == "Pace" && it.publicationYearFrom == 2021 && it.publicationYearUntil == 2021 },
                any(),
            )
        }
    }

    test("analysing does not flag a paper of the same first author and year with another title") {
        every { paperService.findPageByFilter(any(), any()) } returns listOf(
            Paper().apply { number = 12L; firstAuthor = "Pace"; publicationYear = 2021; title = "Other" },
        )
        val ris = "TY  - JOUR\nTI  - First\nAU  - Pace,BS.\nPY  - 2021\nER  - \n"
        service.analyse(ris.byteInputStream(), PmIdSource.NONE).single().findings.filterIsInstance<Finding.PossibleDuplicate>() shouldBe
            emptyList()
    }

    test("analysing compares the titles in lower case and by letters and digits only") {
        every { paperService.findPageByFilter(any(), any()) } returns listOf(
            Paper().apply { number = 12L; firstAuthor = "Pace"; publicationYear = 2021; title = "Sickle-cell disease: progress (2nd)." },
        )
        val ris = "TY  - JOUR\nTI  - Sickle cell disease progress 2nd\nAU  - Pace,BS.\nPY  - 2021\nER  - \n"
        service.analyse(ris.byteInputStream(), PmIdSource.NONE).single().findings.filterIsInstance<Finding.PossibleDuplicate>() shouldBe
            listOf(Finding.PossibleDuplicate(listOf(12L)))
    }

    test("analysing does not flag a paper whose first author only contains the one of the record") {
        every { paperService.findPageByFilter(any(), any()) } returns listOf(
            Paper().apply { number = 12L; firstAuthor = "Pacelli"; publicationYear = 2021; title = "First" },
        )
        val ris = "TY  - JOUR\nTI  - First\nAU  - Pace,BS.\nPY  - 2021\nER  - \n"
        service.analyse(ris.byteInputStream(), PmIdSource.NONE).single().findings.filterIsInstance<Finding.PossibleDuplicate>() shouldBe
            emptyList()
    }

    test("analysing flags a record with first author, year and title of an earlier record of the file as possible duplicate") {
        val record = "TY  - JOUR\nTI  - First\nAU  - Pace,BS.\nPY  - 2021\nER  - \n"
        val mapped = service.analyse("$record\n$record".byteInputStream(), PmIdSource.NONE)
        mapped.map { it.skipReason } shouldBe listOf(null, null)
        mapped.map { it.findings.filterIsInstance<Finding.PossibleDuplicateInFile>() } shouldBe
            listOf(emptyList(), listOf(Finding.PossibleDuplicateInFile(1, 5)))
    }
})
