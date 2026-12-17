package ch.difty.scipamato.core.logic.importing

import ch.difty.kris.toRisImportResults
import ch.difty.scipamato.core.entity.Paper
import ch.difty.scipamato.core.logic.exporting.DefaultRisAdapter
import ch.difty.scipamato.core.logic.exporting.DistillerSrRisAdapter
import ch.difty.scipamato.core.logic.parsing.AuthorParserFactory
import ch.difty.scipamato.core.logic.parsing.AuthorParserStrategy
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe
import jakarta.validation.Validation

internal class RisPaperMapperTest : FunSpec({

    val exporter = DefaultRisAdapter(dbName = "scipamato", internalUrl = null, publicUrl = null)
    val authorParserFactory = AuthorParserFactory.create(AuthorParserStrategy.PUBMED)
    val validator = Validation.buildDefaultValidatorFactory().validator
    val mapper = RisPaperMapper(authorParserFactory, validator)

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

    test("round trip keeps the PMID if taken from ID") {
        val paper = newPaper().apply { pmId = 33471938 }
        val ris = exporter.build(listOf(paper))
        val mapperUsingId = RisPaperMapper(authorParserFactory, validator, pmIdSource = PmIdSource.ID)
        ris.lineSequence().toRisImportResults().map(mapperUsingId::map).single().paper.pmId shouldBe 33471938
    }

    test("takes the PMID from AN if so configured") {
        val lines = sequenceOf("TY  - JOUR", "AN  - 33471938", "ID  - 42", "ER  - ")
        val mapperUsingAn = RisPaperMapper(authorParserFactory, validator, pmIdSource = PmIdSource.AN)
        lines.toRisImportResults().map(mapperUsingAn::map).single().paper.pmId shouldBe 33471938
    }

    test("a record without DB carries no exported number, even without a brand") {
        val lines = sequenceOf("TY  - JOUR", "M1  - 9323", "ER  - ")
        lines.toRisImportResults().map(mapper::map).single().exportedNumber shouldBe null
    }

    test("skips a record without title") {
        val lines = sequenceOf("TY  - JOUR", "AU  - Pace,BS.", "ER  - ")
        lines.toRisImportResults().map(mapper::map).single().skipReason shouldBe SkipReason.NoTitle
    }

    test("skips a record without authors") {
        val lines = sequenceOf("TY  - JOUR", "TI  - A title", "ER  - ")
        lines.toRisImportResults().map(mapper::map).single().skipReason shouldBe SkipReason.NoAuthors
    }

    test("reports a KRis problem as finding with line number and tag") {
        val lines = sequenceOf("TY  - JOUR", "TI  - A title", "XY  - unknown", "AU  - Pace,BS.", "ER  - ")
        val findings = lines.toRisImportResults().map(mapper::map).single().findings.filterIsInstance<Finding.Kris>()
        findings.map { Triple(it.lineNumber, it.tag, it.rawValue) } shouldBe listOf(Triple(3, "XY", "unknown"))
    }

    test("keeps the line range of the record") {
        val lines = sequenceOf("TY  - JOUR", "TI  - first", "AU  - A,B.", "ER  - ", "", "TY  - JOUR", "TI  - second", "ER  - ")
        val mapped = lines.toRisImportResults().map(mapper::map).toList()
        mapped.map { it.firstLineNumber..it.lastLineNumber } shouldBe listOf(1..4, 6..8)
    }

    test("derives the first author from the authors") {
        roundTrip(newPaper()).firstAuthor shouldBe "Pace"
    }

    fun mapLines(vararg lines: String): MappedPaper = lines.asSequence().toRisImportResults().map(mapper::map).single()

    fun MappedPaper.findingsFor(tag: String): List<Finding> = findings.filter { it.tag == tag }

    test("sets the publication year placeholder if the year is missing") {
        mapLines("TY  - JOUR", "TI  - A title", "AU  - Pace,BS.", "ER  - ").paper.publicationYear shouldBe Paper.NA_PUBL_YEAR
    }

    context("takes the publication year from the first four digits") {
        withData("2020", "2020///", "2020/05/01/", "2020/05/01/Spring") { py ->
            mapLines("TY  - JOUR", "TI  - A title", "AU  - Pace,BS.", "PY  - $py", "ER  - ").paper.publicationYear shouldBe 2020
        }
    }

    context("sets the year placeholder with finding for an invalid year") {
        withData("1499", "2101", "Spring 2020") { py ->
            val mapped = mapLines("TY  - JOUR", "TI  - A title", "AU  - Pace,BS.", "PY  - $py", "ER  - ")
            mapped.paper.publicationYear to mapped.findingsFor("PY") shouldBe
                (Paper.NA_PUBL_YEAR to listOf(Finding.Mapping(Finding.Mapping.Kind.PLACEHOLDER, tag = "PY", rawValue = py)))
        }
    }

    test("sets the location placeholder with finding if the periodical is missing") {
        val mapped = mapLines("TY  - JOUR", "TI  - A title", "AU  - Pace,BS.", "PY  - 2021", "VL  - 12", "ER  - ")
        mapped.paper.location to mapped.findingsFor("JO") shouldBe
            (Paper.NA_STRING to listOf(Finding.Mapping(Finding.Mapping.Kind.PLACEHOLDER, tag = "JO", rawValue = "")))
    }

    test("uses the parsed publication year in the location") {
        mapLines("TY  - JOUR", "TI  - T", "AU  - A,B.", "PY  - 2020///", "JO  - J", "VL  - 12", "SP  - 6", "ER  - ")
            .paper.location shouldBe "J. 2020; 12: 6."
    }

    context("strips the URL prefix from a DOI") {
        withData("https://doi.org/10.1111/bjh.17312", "http://dx.doi.org/10.1111/bjh.17312") { doi ->
            mapLines("TY  - JOUR", "TI  - T", "AU  - A,B.", "DO  - $doi", "ER  - ").paper.doi shouldBe "10.1111/bjh.17312"
        }
    }

    test("drops an invalid DOI with finding") {
        val mapped = mapLines("TY  - JOUR", "TI  - T", "AU  - A,B.", "DO  - not a doi", "ER  - ")
        mapped.paper.doi to mapped.findingsFor("DO") shouldBe
            (null to listOf(Finding.Mapping(Finding.Mapping.Kind.INVALID, tag = "DO", rawValue = "not a doi")))
    }

    test("reports the year placeholder as finding") {
        mapLines("TY  - JOUR", "TI  - A title", "AU  - Pace,BS.", "ER  - ").findingsFor("PY") shouldBe
            listOf(Finding.Mapping(Finding.Mapping.Kind.PLACEHOLDER, tag = "PY", rawValue = ""))
    }

    test("sets the goals to n.a. as for a new paper") {
        roundTrip(newPaper()).goals shouldBe Paper.NA_STRING
    }

    test("sets the result exposure range as for a new paper") {
        roundTrip(newPaper()).resultExposureRange shouldBe "μg/m3"
    }

    test("drops a non-numeric PMID with finding") {
        val lines = sequenceOf("TY  - JOUR", "TI  - T", "AU  - A,B.", "AN  - WOS:000123", "ER  - ")
        val mapperUsingAn = RisPaperMapper(authorParserFactory, validator, pmIdSource = PmIdSource.AN)
        val mapped = lines.toRisImportResults().map(mapperUsingAn::map).single()
        mapped.paper.pmId to mapped.findingsFor("AN") shouldBe
            (null to listOf(Finding.Mapping(Finding.Mapping.Kind.INVALID, tag = "AN", rawValue = "WOS:000123")))
    }

    test("keeps tags not mapped to a paper field in intern") {
        mapLines(
            "TY  - JOUR", "TI  - T", "AU  - A,B.", "PY  - 2021", "JO  - J",
            "UR  - https://example.org", "N1  - A note", "KW  - air", "KW  - pollution", "ER  - ",
        ).paper.intern shouldBe "KW  - air\nKW  - pollution\nN1  - A note\nUR  - https://example.org"
    }

    test("keeps a reference type other than JOUR in intern") {
        mapLines("TY  - BOOK", "TI  - T", "AU  - A,B.", "PY  - 2021", "JO  - J", "ER  - ").paper.intern shouldBe "TY  - BOOK"
    }

    context("maps the export of the sample database (export.ris)") {
        val mapperUsingId = RisPaperMapper(authorParserFactory, validator, pmIdSource = PmIdSource.ID)
        val mapped = RisPaperMapperTest::class.java.getResourceAsStream("export.ris")!!.bufferedReader().use { reader ->
            reader.lineSequence().toRisImportResults().map(mapperUsingId::map).toList()
        }

        test("all six records are importable without findings") {
            mapped.map { it.skipReason to it.findings } shouldBe List(6) { null to emptyList() }
        }

        test("the record with a structured abstract is mapped completely") {
            val paper = mapped[2].paper
            paper.authors shouldBe "Kocer A, Sasmaz S, Ince N, Kutlar M, Cagirici S."
            paper.firstAuthor shouldBe "Kocer"
            paper.title shouldBe "Skin findings related to chronic usage of anti-epileptic drugs."
            paper.location shouldBe "Neurosciences (Riyadh). 2005; 10 (4): 268-271."
            paper.publicationYear shouldBe 2005
            paper.pmId shouldBe 22473137
            paper.originalAbstract!!.lines().map { it.substringBefore(':') } shouldBe
                listOf("OBJECTIVE", "METHODS", "RESULTS", "CONCLUSION")
        }
    }

    test("round trip with the DistillerSR export keeps the location") {
        val distillerSrExporter = DistillerSrRisAdapter(dbName = "scipamato", internalUrl = null, publicUrl = null)
        val paper = newPaper()
        val ris = distillerSrExporter.build(listOf(paper))
        ris.lineSequence().toRisImportResults().map(mapper::map).single().paper.location shouldBe paper.location
    }

    test("round trip keeps the DOI") {
        roundTrip(newPaper().apply { doi = "10.1111/bjh.17312" }).doi shouldBe "10.1111/bjh.17312"
    }

    test("round trip keeps a structured multi-line abstract") {
        val abstract = "BACKGROUND: Background.\nMETHODS: Methods.\nRESULTS: Results.\nCONCLUSIONS: Conclusions."
        roundTrip(newPaper().apply { originalAbstract = abstract }).originalAbstract shouldBe abstract
    }

    context("round trip keeps location variants") {
        withData(
            "Int J Hyg Environ Health. 2021; 219 (4-5): 356-363.",
            "Part Fibre Toxicol. 2021; 12: 6.",
            "Environ Int. 2021; 164: 107262.",
            "unparseable location",
        ) { location ->
            roundTrip(newPaper().apply { this.location = location }).location shouldBe location
        }
    }
})
