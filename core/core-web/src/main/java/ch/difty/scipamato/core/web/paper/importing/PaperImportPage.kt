package ch.difty.scipamato.core.web.paper.importing

import ch.difty.scipamato.core.auth.Roles
import ch.difty.scipamato.core.web.common.BasePage
import org.apache.wicket.authroles.authorization.strategies.role.annotations.AuthorizeInstantiation
import org.apache.wicket.request.mapper.parameter.PageParameters

/**
 * Imports papers from a RIS file.
 */
@AuthorizeInstantiation(Roles.USER, Roles.ADMIN)
class PaperImportPage(parameters: PageParameters) : BasePage<Unit>(parameters) {

    companion object {
        private const val serialVersionUID = 1L
    }
}
