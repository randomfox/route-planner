package app.routeplanner.scan

import org.junit.Assert.assertEquals
import org.junit.Test

class AddressTextParserTest {

    @Test
    fun oneAddressPerLine() {
        val text = """
            123 Main St, Springfield, IL 62701
            45 Oak Ave, Springfield, IL 62702
            7B Elm Rd
        """.trimIndent()
        assertEquals(
            listOf("123 Main St, Springfield, IL 62701", "45 Oak Ave, Springfield, IL 62702", "7B Elm Rd"),
            AddressTextParser.parseText(text),
        )
    }

    @Test
    fun joinsCityLineOntoStreet() {
        val text = """
            123 Main St
            Springfield, IL 62701
            45 Oak Ave
            Apt 3
            Springfield IL
        """.trimIndent()
        assertEquals(
            listOf("123 Main St, Springfield, IL 62701", "45 Oak Ave, Apt 3, Springfield IL"),
            AddressTextParser.parseText(text),
        )
    }

    @Test
    fun stripsListMarkersPhonesAndHeadings() {
        val text = """
            Tuesday deliveries
            1. 12 High Street
            2) 9 Station Road
            - 101 King's Way
            • 3/5 Bridge St
            Tel: (555) 123-4567
        """.trimIndent()
        assertEquals(
            listOf("12 High Street", "9 Station Road", "101 King's Way", "3/5 Bridge St"),
            AddressTextParser.parseText(text),
        )
    }

    @Test
    fun blocksAreSeparateAddresses() {
        val blocks = listOf(
            listOf("Flat 2, Rose Court", "London SW1A 1AA"),
            listOf("Hauptstr. 5", "10115 Berlin"),
        )
        // Second block: "10115 Berlin" starts with a number, so it splits (user can fix in review).
        assertEquals(
            listOf("Flat 2, Rose Court, London SW1A 1AA", "Hauptstr. 5", "10115 Berlin"),
            AddressTextParser.parse(blocks),
        )
    }

    @Test
    fun dropsDuplicatesAndEmpty() {
        assertEquals(listOf("1 A St"), AddressTextParser.parseText("1 A St\n\n1 A St\n\n   \n"))
    }
}
