package ch.difty.scipamato.core.web.paper.importing

import ch.difty.scipamato.core.auth.Roles
import ch.difty.scipamato.core.entity.Paper
import ch.difty.scipamato.core.logic.importing.Finding
import ch.difty.scipamato.core.logic.importing.MappedPaper
import ch.difty.scipamato.core.logic.importing.PmIdSource
import ch.difty.scipamato.core.logic.importing.RisImportService
import ch.difty.scipamato.core.logic.importing.SkipReason
import ch.difty.scipamato.core.persistence.PaperService
import ch.difty.scipamato.core.web.common.BasePage
import ch.difty.scipamato.core.web.paper.entry.PaperEntryPage
import de.agilecoders.wicket.core.markup.html.bootstrap.button.BootstrapAjaxButton
import de.agilecoders.wicket.core.markup.html.bootstrap.button.Buttons
import de.agilecoders.wicket.extensions.markup.html.bootstrap.form.select.BootstrapSelect
import org.apache.wicket.ajax.AjaxRequestTarget
import org.apache.wicket.authroles.authorization.strategies.role.annotations.AuthorizeInstantiation
import org.apache.wicket.markup.html.WebMarkupContainer
import org.apache.wicket.markup.html.basic.Label
import org.apache.wicket.markup.html.panel.FeedbackPanel
import org.apache.wicket.markup.html.form.EnumChoiceRenderer
import org.apache.wicket.markup.html.form.Form
import org.apache.wicket.markup.html.form.upload.FileUploadField
import org.apache.wicket.markup.html.link.Link
import org.apache.wicket.markup.html.list.ListItem
import org.apache.wicket.markup.html.list.ListView
import org.apache.wicket.model.Model
import org.apache.wicket.model.StringResourceModel
import org.apache.wicket.model.util.ListModel
import org.apache.wicket.request.mapper.parameter.PageParameters
import org.apache.wicket.spring.injection.annot.SpringBean
import java.io.Serializable

/**
 * Imports papers from a RIS file.
 */
@AuthorizeInstantiation(Roles.USER, Roles.ADMIN)
class PaperImportPage(parameters: PageParameters) : BasePage<Unit>(parameters) {

    @SpringBean
    private lateinit var risImportService: RisImportService

    @SpringBean
    private lateinit var paperService: PaperService

    private val rows = ListModel<ImportRow>(mutableListOf())
    private val pmIdSource = Model.of(PmIdSource.NONE)

    override fun onInitialize() {
        super.onInitialize()
        val file = FileUploadField("file").apply { isRequired = true }
        val results = WebMarkupContainer("results").apply {
            isVisible = false
            outputMarkupPlaceholderTag = true
        }
        queue(Form<Unit>("form").apply { isMultiPart = true })
        queue(file)
        queue(BootstrapSelect("pmIdSource", pmIdSource, PmIdSource.entries, EnumChoiceRenderer(this)))
        queue(newProcessingButton("analyse", Buttons.Type.Primary, file, results, importing = false))
        queue(newProcessingButton("import", Buttons.Type.Default, file, results, importing = true))
        queue(results)
        queue(object : ListView<ImportRow>("records", rows) {
            override fun populateItem(item: ListItem<ImportRow>) {
                val row = item.modelObject
                item.add(Label("lines", row.lines))
                item.add(Label("title", row.title))
                item.add(Label("status", row.status()))
                item.add(newPaperLink("paperLink", row.number))
                item.add(newDuplicateLinks("duplicateLinks", row))
                item.add(object : ListView<FindingRow>("findings", row.findings) {
                    override fun populateItem(findingItem: ListItem<FindingRow>) {
                        findingItem.add(Label("finding", findingItem.modelObject.text()))
                        findingItem.add(object : ListView<Long>("findingLinks", findingItem.modelObject.numbers) {
                            override fun populateItem(linkItem: ListItem<Long>) {
                                linkItem.add(newPaperLink("findingLink", linkItem.modelObject))
                            }
                        })
                    }
                })
            }
        })
    }

    private fun newProcessingButton(
        id: String,
        type: Buttons.Type,
        file: FileUploadField,
        results: WebMarkupContainer,
        importing: Boolean,
    ) = object : BootstrapAjaxButton(id, StringResourceModel("button.$id.label", this, null), type) {
        override fun onSubmit(target: AjaxRequestTarget) {
            val upload = file.fileUpload ?: return
            val mapped = upload.inputStream.use {
                if (importing) risImportService.importPapers(it, pmIdSource.getObject(), upload.clientFileName)
                else risImportService.analyse(it, pmIdSource.getObject())
            }
            rows.setObject(mapped.map(::ImportRow))
            info(summary(mapped, importing))
            results.isVisible = true
            target.add(results)
            target.addChildren(page, FeedbackPanel::class.java)
        }

        override fun onError(target: AjaxRequestTarget) {
            target.addChildren(page, FeedbackPanel::class.java)
        }
    }

    private fun summary(mapped: List<MappedPaper>, importing: Boolean): String {
        val importable = mapped.count { it.skipReason == null }
        return StringResourceModel(if (importing) "summary.imported" else "summary.analysed", this, null)
            .setParameters(mapped.size, importable, mapped.size - importable).string
    }

    private fun newPaperLink(id: String, number: Long?) = object : Link<Unit>(id) {
        override fun onClick() {
            val paper = paperService.findByNumber(number ?: 0, languageCode).orElse(Paper())
            setResponsePage(PaperEntryPage(Model.of(paper), page.pageReference))
        }
    }.apply {
        add(Label("number", "#$number"))
        isVisible = number != null
    }

    private fun ImportRow.status() = StringResourceModel(statusKey(), this@PaperImportPage, null).apply {
        (skipReason as? SkipReason.DuplicateInFile)?.let { setParameters(lines(it.firstLineNumber, it.lastLineNumber)) }
    }

    private fun newDuplicateLinks(id: String, row: ImportRow) =
        object : ListView<Long>(id, (row.skipReason as? SkipReason.Duplicate)?.numbers ?: emptyList()) {
            override fun populateItem(item: ListItem<Long>) {
                item.add(newPaperLink("duplicateLink", item.modelObject))
            }
        }

    private fun ImportRow.statusKey(): String = "status." + when (skipReason) {
        SkipReason.NoTitle -> "NO_TITLE"
        SkipReason.NoAuthors -> "NO_AUTHORS"
        is SkipReason.Duplicate -> "DUPLICATE.${skipReason.field}"
        is SkipReason.DuplicateInFile -> "DUPLICATE_IN_FILE.${skipReason.field}"
        null -> if (number != null) "SAVED" else "IMPORTABLE"
    }

    private fun FindingRow.text(): String = listOfNotNull(
        lineNumber?.let { "${getString("finding.line")} $it" },
        "$tag: ${StringResourceModel("finding.kind.$kind", this@PaperImportPage, null).apply { lines?.let { setParameters(it) } }.string}",
        rawValue.takeIf { it.isNotEmpty() }?.let { "'$it'" },
    ).joinToString(" – ")

    companion object {
        private const val serialVersionUID = 1L
    }
}

private fun lines(first: Int, last: Int) = "$first–$last"

/**
 * One analysed RIS record as shown on the [PaperImportPage].
 */
data class ImportRow(
    val lines: String,
    val title: String?,
    val skipReason: SkipReason?,
    val findings: List<FindingRow>,
    val number: Long?,
) : Serializable {
    constructor(mapped: MappedPaper) : this(
        lines(mapped.firstLineNumber, mapped.lastLineNumber),
        mapped.paper.title,
        mapped.skipReason,
        mapped.findings.map(::FindingRow),
        mapped.paper.number,
    )

    companion object {
        private const val serialVersionUID = 1L
    }
}

/**
 * One [Finding] of an analysed RIS record as shown on the [PaperImportPage], the [kind] as name of the enum.
 */
data class FindingRow(
    val lineNumber: Int?,
    val tag: String,
    val kind: String,
    val rawValue: String,
    val numbers: List<Long> = emptyList(),
    val lines: String? = null,
) : Serializable {
    constructor(finding: Finding) : this(
        finding.lineNumber,
        finding.tag,
        when (finding) {
            is Finding.Kris -> finding.problem.kind.name
            is Finding.Mapping -> finding.kind.name
            is Finding.PossibleDuplicate -> "POSSIBLE_DUPLICATE"
            is Finding.PossibleDuplicateInFile -> "POSSIBLE_DUPLICATE_IN_FILE"
        },
        finding.rawValue,
        (finding as? Finding.PossibleDuplicate)?.numbers ?: emptyList(),
        (finding as? Finding.PossibleDuplicateInFile)?.let { lines(it.firstLineNumber, it.lastLineNumber) },
    )

    companion object {
        private const val serialVersionUID = 1L
    }
}
