package ch.difty.scipamato.core.logic.importing

/**
 * The RIS tag the PubMed ID is taken from when importing, if any.
 */
enum class PmIdSource {
    /** The PubMed ID is not imported. */
    NONE,

    /** The PubMed ID is taken from the accession number (`AN`). */
    AN,

    /** The PubMed ID is taken from the reference ID (`ID`), as written by SciPaMaTo's RIS export. */
    ID,
}
