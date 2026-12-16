package ch.difty.scipamato.core.web.paper.importing

import ch.difty.kris.RisImportProblem
import ch.difty.scipamato.core.entity.Paper
import ch.difty.scipamato.core.logic.importing.Finding
import ch.difty.scipamato.core.logic.importing.MappedPaper
import ch.difty.scipamato.core.logic.importing.PmIdSource
import ch.difty.scipamato.core.logic.importing.RisImportService
import ch.difty.scipamato.core.logic.importing.SkipReason
import ch.difty.scipamato.core.web.common.BasePageTest
import ch.difty.scipamato.core.web.paper.entry.PaperEntryPage
import ch.difty.scipamato.clickLinkSameOrigin
import ch.difty.scipamato.newFormTesterSameOrigin
import com.ninjasquad.springmockk.MockkBean
import de.agilecoders.wicket.core.markup.html.bootstrap.button.BootstrapAjaxButton
import io.mockk.every
import io.mockk.verify
import org.apache.wicket.markup.html.form.Form
import de.agilecoders.wicket.extensions.markup.html.bootstrap.form.select.BootstrapSelect
import org.apache.wicket.markup.html.form.upload.FileUploadField
import org.apache.wicket.request.mapper.parameter.PageParameters
import org.junit.jupiter.api.Test
import org.amshove.kluent.shouldBeNull
import java.io.ByteArrayOutputStream
import java.io.ObjectOutputStream
import java.util.Optional
import org.apache.wicket.util.file.File

internal class PaperImportPageTest : BasePageTest<PaperImportPage>() {

    @MockkBean
    private lateinit var risImportServiceMock: RisImportService

    override fun makePage(): PaperImportPage = PaperImportPage(PageParameters())

    override val pageClass: Class<PaperImportPage>
        get() = PaperImportPage::class.java

    @Test
    fun analysingAFile_showsOneRowPerRecord() {
        every { risImportServiceMock.analyse(any(), PmIdSource.ID) } returns listOf(
            MappedPaper(Paper().apply { title = "First title" }, firstLineNumber = 1, lastLineNumber = 20),
            MappedPaper(Paper().apply { title = "Second title" }, firstLineNumber = 22, lastLineNumber = 58),
        )
        tester.startPage(makePage())

        val formTester = tester.newFormTesterSameOrigin("form")
        formTester.setFile("file", File(java.io.File.createTempFile("import", ".ris").apply { deleteOnExit() }), "text/plain")
        formTester.select("pmIdSource", PmIdSource.ID.ordinal)
        tester.executeAjaxEvent("form:analyse", "click")

        tester.assertVisible("results")
        tester.assertLabel("results:records:0:lines", "1–20")
        tester.assertLabel("results:records:0:title", "First title")
        tester.assertLabel("results:records:1:lines", "22–58")
        tester.assertLabel("results:records:1:title", "Second title")
        verify { risImportServiceMock.analyse(any(), PmIdSource.ID) }
    }

    private fun analyse(vararg mapped: MappedPaper) {
        every { risImportServiceMock.analyse(any(), any()) } returns mapped.toList()
        tester.startPage(makePage())
        val formTester = tester.newFormTesterSameOrigin("form")
        formTester.setFile("file", File(java.io.File.createTempFile("import", ".ris").apply { deleteOnExit() }), "text/plain")
        tester.executeAjaxEvent("form:analyse", "click")
    }

    @Test
    fun analysingAFile_showsWhetherTheRecordIsImportableOrSkipped() {
        analyse(
            MappedPaper(Paper().apply { title = "T" }),
            MappedPaper(Paper(), skipReason = SkipReason.NoTitle),
            MappedPaper(Paper().apply { title = "T" }, skipReason = SkipReason.NoAuthors),
        )
        tester.assertLabel("results:records:0:status", "importable")
        tester.assertLabel("results:records:1:status", "skipped: no title")
        tester.assertLabel("results:records:2:status", "skipped: no authors")
        verify { risImportServiceMock.analyse(any(), PmIdSource.NONE) }
    }

    @Test
    fun analysingAFile_showsWhichFieldOfASkippedRecordIsADuplicate() {
        analyse(
            MappedPaper(Paper().apply { title = "T" }, skipReason = SkipReason.Duplicate(SkipReason.Duplicate.Field.PMID, listOf(3L))),
            MappedPaper(Paper().apply { title = "T" }, skipReason = SkipReason.Duplicate(SkipReason.Duplicate.Field.DOI, listOf(5L))),
            MappedPaper(Paper().apply { title = "T" }, skipReason = SkipReason.Duplicate(SkipReason.Duplicate.Field.NUMBER, listOf(9L))),
        )
        tester.assertLabel("results:records:0:status", "skipped: PMID already assigned to")
        tester.assertLabel("results:records:1:status", "skipped: DOI already assigned to")
        tester.assertLabel("results:records:2:status", "skipped: already present as")
    }

    @Test
    fun analysingAFile_showsTheNumbersOfThePapersARecordDuplicates() {
        analyse(MappedPaper(Paper().apply { title = "T" }, skipReason = SkipReason.Duplicate(SkipReason.Duplicate.Field.DOI, listOf(5L, 7L))))
        tester.assertLabel("results:records:0:duplicateLinks:0:duplicateLink:number", "#5")
        tester.assertLabel("results:records:0:duplicateLinks:1:duplicateLink:number", "#7")
    }

    @Test
    fun analysingAFile_showsTheFieldAndTheLinesOfTheRecordARecordDuplicatesInTheFile() {
        analyse(MappedPaper(Paper().apply { title = "T" }, skipReason = SkipReason.DuplicateInFile(SkipReason.Duplicate.Field.PMID, 1, 5)))
        tester.assertLabel("results:records:0:status", "skipped: same PMID as in lines 1–5")
    }

    @Test
    fun analysingAFile_showsTheFindingsOfARecord() {
        val unknownTag = RisImportProblem(RisImportProblem.Kind.UNKNOWN_TAG, 3, "XY", "unknown", "message")
        analyse(
            MappedPaper(
                Paper().apply { title = "T" },
                findings = listOf(
                    Finding.Kris(unknownTag),
                    Finding.Mapping(Finding.Mapping.Kind.PLACEHOLDER, "PY", ""),
                    Finding.Mapping(Finding.Mapping.Kind.INVALID, "DO", "not a doi"),
                ),
            ),
        )
        tester.assertLabel("results:records:0:findings:0:finding", "Line 3 – XY: unknown tag – &#039;unknown&#039;")
        tester.assertLabel("results:records:0:findings:1:finding", "PY: missing or invalid, placeholder set")
        tester.assertLabel("results:records:0:findings:2:finding", "DO: invalid, dropped – &#039;not a doi&#039;")
    }

    @Test
    fun importingAFile_showsTheNumberOfTheSavedPaper() {
        every { risImportServiceMock.importPapers(any(), PmIdSource.ID, any()) } returns listOf(
            MappedPaper(Paper().apply { id = 5L; number = 4711L; title = "T" }),
            MappedPaper(Paper(), skipReason = SkipReason.NoTitle),
        )
        tester.startPage(makePage())
        val formTester = tester.newFormTesterSameOrigin("form")
        formTester.setFile("file", File(java.io.File.createTempFile("import", ".ris").apply { deleteOnExit() }), "text/plain")
        formTester.select("pmIdSource", PmIdSource.ID.ordinal)
        tester.executeAjaxEvent("form:import", "click")

        tester.assertLabel("results:records:0:status", "saved as")
        tester.assertLabel("results:records:0:paperLink:number", "#4711")
        tester.assertLabel("results:records:1:status", "skipped: no title")
        tester.assertInvisible("results:records:1:paperLink")
        verify { risImportServiceMock.importPapers(any(), PmIdSource.ID, any()) }
    }

    @Test
    fun importingAFile_summarisesTheImportedAndSkippedRecords() {
        every { risImportServiceMock.importPapers(any(), any(), any()) } returns listOf(
            MappedPaper(Paper().apply { id = 5L; number = 4711L; title = "T" }),
            MappedPaper(Paper(), skipReason = SkipReason.NoTitle),
        )
        tester.startPage(makePage())
        val formTester = tester.newFormTesterSameOrigin("form")
        formTester.setFile("file", File(java.io.File.createTempFile("import", ".ris").apply { deleteOnExit() }), "text/plain")
        tester.executeAjaxEvent("form:import", "click")

        tester.assertInfoMessages("2 records: 1 imported, 1 skipped.")
    }

    @Test
    fun clickingTheNumberOfASavedPaper_opensThePaper() {
        val saved = Paper().apply { id = 5L; number = 4711L; title = "T" }
        every { risImportServiceMock.importPapers(any(), any(), any()) } returns listOf(MappedPaper(saved))
        every { paperServiceMock.findByNumber(4711L, any()) } returns Optional.of(saved)
        tester.startPage(makePage())
        val formTester = tester.newFormTesterSameOrigin("form")
        formTester.setFile("file", File(java.io.File.createTempFile("import", ".ris").apply { deleteOnExit() }), "text/plain")
        tester.executeAjaxEvent("form:import", "click")

        tester.clickLinkSameOrigin("results:records:0:paperLink")

        tester.assertRenderedPage(PaperEntryPage::class.java)
        verify { paperServiceMock.findByNumber(4711L, any()) }
    }

    @Test
    fun analysingAFile_showsThePossibleDuplicatesOfARecordWithLinks() {
        analyse(MappedPaper(Paper().apply { title = "T" }, findings = listOf(Finding.PossibleDuplicate(listOf(12L, 14L)))))
        tester.assertLabel("results:records:0:findings:0:finding", "TI: possible duplicate of")
        tester.assertLabel("results:records:0:findings:0:findingLinks:0:findingLink:number", "#12")
        tester.assertLabel("results:records:0:findings:0:findingLinks:1:findingLink:number", "#14")
    }

    @Test
    fun analysingAFile_showsTheLinesOfTheEarlierRecordAPossibleDuplicateInTheFileResembles() {
        analyse(MappedPaper(Paper().apply { title = "T" }, findings = listOf(Finding.PossibleDuplicateInFile(1, 5))))
        tester.assertLabel("results:records:0:findings:0:finding", "TI: possible duplicate of the record in lines 1–5")
    }

    @Test
    fun analysingAFile_summarisesTheImportableAndSkippedRecords() {
        analyse(
            MappedPaper(Paper().apply { title = "T" }),
            MappedPaper(Paper(), skipReason = SkipReason.NoTitle),
            MappedPaper(Paper().apply { title = "T" }, skipReason = SkipReason.NoAuthors),
        )
        tester.assertInfoMessages("3 records analysed: 1 importable, 2 skipped.")
    }

    @Test
    fun analysingAFile_keepsThePageSerializable() {
        analyse(MappedPaper(Paper().apply { title = "T" }))
        runCatching { ObjectOutputStream(ByteArrayOutputStream()).use { it.writeObject(tester.lastRenderedPage) } }
            .exceptionOrNull().shouldBeNull()
    }

    @Test
    fun analysingWithoutFile_asksForAFile() {
        tester.startPage(makePage())
        tester.newFormTesterSameOrigin("form")
        tester.executeAjaxEvent("form:analyse", "click")
        tester.assertErrorMessages("Please choose a RIS file.")
        tester.assertInvisible("results")
    }

    override fun assertSpecificComponents() {
        tester.assertComponent("form", Form::class.java)
        tester.assertComponent("form:file", FileUploadField::class.java)
        tester.assertComponent("form:pmIdSource", BootstrapSelect::class.java)
        tester.assertComponent("form:analyse", BootstrapAjaxButton::class.java)
        tester.assertComponent("form:import", BootstrapAjaxButton::class.java)
        tester.assertInvisible("results")
    }
}
