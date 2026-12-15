package ch.difty.scipamato.core.web.paper.importing

import ch.difty.scipamato.core.auth.Roles
import ch.difty.scipamato.core.logic.importing.PmIdSource
import ch.difty.scipamato.core.web.common.BasePage
import de.agilecoders.wicket.core.markup.html.bootstrap.button.BootstrapButton
import de.agilecoders.wicket.core.markup.html.bootstrap.button.Buttons
import org.apache.wicket.authroles.authorization.strategies.role.annotations.AuthorizeInstantiation
import org.apache.wicket.markup.html.WebMarkupContainer
import org.apache.wicket.markup.html.form.EnumChoiceRenderer
import org.apache.wicket.markup.html.form.Form
import org.apache.wicket.markup.html.form.RadioChoice
import org.apache.wicket.markup.html.form.upload.FileUploadField
import org.apache.wicket.model.Model
import org.apache.wicket.model.StringResourceModel
import org.apache.wicket.request.mapper.parameter.PageParameters

/**
 * Imports papers from a RIS file.
 */
@AuthorizeInstantiation(Roles.USER, Roles.ADMIN)
class PaperImportPage(parameters: PageParameters) : BasePage<Unit>(parameters) {

    override fun onInitialize() {
        super.onInitialize()
        queue(Form<Unit>("form").apply { isMultiPart = true })
        queue(FileUploadField("file"))
        queue(
            RadioChoice("pmIdSource", Model.of(PmIdSource.NONE), PmIdSource.entries, EnumChoiceRenderer(this))
        )
        queue(BootstrapButton("analyse", StringResourceModel("button.analyse.label", this, null), Buttons.Type.Primary))
        queue(WebMarkupContainer("results").apply { isVisible = false })
    }

    companion object {
        private const val serialVersionUID = 1L
    }
}
