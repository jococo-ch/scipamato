package ch.difty.scipamato.core.web.paper.importing

import ch.difty.scipamato.core.logic.importing.RisImportService
import ch.difty.scipamato.core.web.common.BasePageTest
import com.ninjasquad.springmockk.MockkBean
import de.agilecoders.wicket.core.markup.html.bootstrap.button.BootstrapButton
import org.apache.wicket.markup.html.form.Form
import org.apache.wicket.markup.html.form.RadioChoice
import org.apache.wicket.markup.html.form.upload.FileUploadField
import org.apache.wicket.request.mapper.parameter.PageParameters

internal class PaperImportPageTest : BasePageTest<PaperImportPage>() {

    @MockkBean
    private lateinit var risImportServiceMock: RisImportService

    override fun makePage(): PaperImportPage = PaperImportPage(PageParameters())

    override val pageClass: Class<PaperImportPage>
        get() = PaperImportPage::class.java

    override fun assertSpecificComponents() {
        tester.assertComponent("form", Form::class.java)
        tester.assertComponent("form:file", FileUploadField::class.java)
        tester.assertComponent("form:pmIdSource", RadioChoice::class.java)
        tester.assertComponent("form:analyse", BootstrapButton::class.java)
        tester.assertInvisible("results")
    }
}
