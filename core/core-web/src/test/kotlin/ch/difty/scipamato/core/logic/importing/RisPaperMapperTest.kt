package ch.difty.scipamato.core.logic.importing

import ch.difty.kris.toRisImportResults
import ch.difty.scipamato.core.entity.Paper
import ch.difty.scipamato.core.logic.exporting.DefaultRisAdapter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

internal class RisPaperMapperTest : FunSpec({

    val exporter = DefaultRisAdapter(dbName = "scipamato", internalUrl = null, publicUrl = null)
    val mapper = RisPaperMapper()

    fun roundTrip(paper: Paper): Paper =
        exporter.build(listOf(paper)).lineSequence().toRisImportResults().map(mapper::map).single().paper

    fun newPaper() = Paper().apply {
        title = "Sickle cell disease: progress towards combination drug therapy."
        authors = "Pace BS, Starlard-Davenport A, Kutlar A."
        publicationYear = 2021
        location = "Br J Haematol. 2021; 194 (2): 240-251."
    }

    test("round trip keeps the title") {
        val paper = newPaper()
        roundTrip(paper).title shouldBe paper.title
    }

    test("round trip keeps the authors") {
        val paper = newPaper()
        roundTrip(paper).authors shouldBe paper.authors
    }

    test("round trip keeps authors with multi-word names, Sr, initials and a collective") {
        val authors = "Bond J, Künzli N, Kutlar Joss M, Probst-Hensch N, D'Agostino RB Sr, Nhung NTT, Some Institute."
        roundTrip(newPaper().apply { this.authors = authors }).authors shouldBe authors
    }

    test("round trip keeps the publication year") {
        roundTrip(newPaper()).publicationYear shouldBe 2021
    }

    test("round trip keeps the location") {
        val paper = newPaper()
        roundTrip(paper).location shouldBe paper.location
    }
})
