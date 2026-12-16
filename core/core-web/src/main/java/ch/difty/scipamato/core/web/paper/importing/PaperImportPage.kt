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
        queue(object : BootstrapAjaxButton(
            "analyse", StringResourceModel("button.analyse.label", this, null), Buttons.Type.Primary
        ) {
            override fun onSubmit(target: AjaxRequestTarget) {
                val upload = file.fileUpload ?: return
                rows.setObject(upload.inputStream.use { risImportService.analyse(it, pmIdSource.getObject()) }.map(::ImportRow))
                results.isVisible = true
                target.add(results)
                target.addChildren(page, FeedbackPanel::class.java)
            }

            override fun onError(target: AjaxRequestTarget) {
                target.addChildren(page, FeedbackPanel::class.java)
            }
        })
        queue(object : BootstrapAjaxButton(
            "import", StringResourceModel("button.import.label", this, null), Buttons.Type.Default
        ) {
            override fun onSubmit(target: AjaxRequestTarget) {
                val upload = file.fileUpload ?: return
                rows.setObject(
                    upload.inputStream.use {
                        risImportService.importPapers(it, pmIdSource.getObject(), upload.clientFileName)
                    }.map(::ImportRow)
                )
                results.isVisible = true
                target.add(results)
                target.addChildren(page, FeedbackPanel::class.java)
            }

            override fun onError(target: AjaxRequestTarget) {
                target.addChildren(page, FeedbackPanel::class.java)
            }
        })
        queue(results)
        queue(object : ListView<ImportRow>("records", rows) {
            override fun populateItem(item: ListItem<ImportRow>) {
                item.add(Label("lines", item.modelObject.lines))
                item.add(Label("title", item.modelObject.title))
                val row = item.modelObject
                val statusKey = "status.${row.skipReason?.name ?: if (row.number != null) "SAVED" else "IMPORTABLE"}"
                item.add(Label("status", StringResourceModel(statusKey, this@PaperImportPage, null)))
                item.add(object : Link<Unit>("paperLink") {
                    override fun onClick() {
                        val paper = paperService.findByNumber(row.number ?: 0, languageCode).orElse(Paper())
                        setResponsePage(PaperEntryPage(Model.of(paper), page.pageReference))
                    }
                }.apply {
                    add(Label("number", "#${row.number}"))
                    isVisible = row.number != null
                })
                item.add(object : ListView<FindingRow>("findings", item.modelObject.findings) {
                    override fun populateItem(findingItem: ListItem<FindingRow>) {
                        findingItem.add(Label("finding", findingItem.modelObject.text()))
                    }
                })
            }
        })
    }

    private fun FindingRow.text(): String = listOfNotNull(
        lineNumber?.let { "${getString("finding.line")} $it" },
        "$tag: ${getString("finding.kind.$kind")}",
        rawValue.takeIf { it.isNotEmpty() }?.let { "'$it'" },
    ).joinToString(" – ")

    companion object {
        private const val serialVersionUID = 1L
    }
}

/**
 * One analysed RIS record as shown on the [PaperImportPage].
 */
data class ImportRow(
    val lines: String,
    val title: String?,
    val skipReason: SkipReason?,
    val findings: List<FindingRow>,
    val paperId: Long?,
    val number: Long?,
) : Serializable {
    constructor(mapped: MappedPaper) : this(
        "${mapped.firstLineNumber}–${mapped.lastLineNumber}",
        mapped.paper.title,
        mapped.skipReason,
        mapped.findings.map(::FindingRow),
        mapped.paper.id,
        mapped.paper.number,
    )

    companion object {
        private const val serialVersionUID = 1L
    }
}

/**
 * One [Finding] of an analysed RIS record as shown on the [PaperImportPage], the [kind] as name of the enum.
 */
data class FindingRow(val lineNumber: Int?, val tag: String, val kind: String, val rawValue: String) : Serializable {
    constructor(finding: Finding) : this(
        finding.lineNumber,
        finding.tag,
        when (finding) {
            is Finding.Kris -> finding.problem.kind.name
            is Finding.Mapping -> finding.kind.name
        },
        finding.rawValue,
    )

    companion object {
        private const val serialVersionUID = 1L
    }
}
