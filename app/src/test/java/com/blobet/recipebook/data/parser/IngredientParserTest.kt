package com.blobet.recipebook.data.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class IngredientParserTest {

    @Test
    fun parse_frenchSpoonAbbreviations() {
        val cac = IngredientParser.parse("1 càc de levure chimique")
        assertEquals(1.0, cac.quantity!!, 0.0)
        assertEquals("c. à c.", cac.unit)
        assertEquals("levure chimique", cac.name)

        val cas = IngredientParser.parse("2 c. à s. d'huile d'olive")
        assertEquals("c. à s.", cas.unit)
        assertEquals("huile d'olive", cas.name)

        val cuillere = IngredientParser.parse("3 cuillères à soupe de sucre")
        assertEquals(3.0, cuillere.quantity!!, 0.0)
        assertEquals("c. à s.", cuillere.unit)
        assertEquals("sucre", cuillere.name)
    }

    @Test
    fun parse_frenchCountUnits() {
        val pincee = IngredientParser.parse("1 pincée de sel")
        assertEquals("pincée", pincee.unit)
        assertEquals("sel", pincee.name)

        val cl = IngredientParser.parse("20 cl de crème liquide")
        assertEquals("cl", cl.unit)
        assertEquals("crème liquide", cl.name)
    }

    @Test
    fun parse_addsSecondAmountInSameUnit() {
        val juice = IngredientParser.parse("20 ml + 15 ml de jus de citron")
        assertEquals(35.0, juice.quantity!!, 0.0)
        assertEquals("ml", juice.unit)
        assertEquals("jus de citron", juice.name)
    }

    @Test
    fun parse_keepsUnitlessCountsAndPlainWords() {
        val eggs = IngredientParser.parse("4 œufs")
        assertEquals(4.0, eggs.quantity!!, 0.0)
        assertEquals(null, eggs.unit)
        assertEquals("œufs", eggs.name)

        // "cas" is a normal French word, not treated as "càs"
        val other = IngredientParser.parse("2 casseroles")
        assertEquals(null, other.unit)
        assertEquals("casseroles", other.name)
    }
}
