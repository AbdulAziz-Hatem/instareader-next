package com.instareader.next.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeExtractorTest {

    @Test
    fun parseDocxDocumentXml_skipsDeletedTrackedChangesAndSeparatesTableCells() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:r><w:t>Hello </w:t></w:r>
                  <w:del><w:r><w:delText>removed text </w:delText></w:r></w:del>
                  <w:r><w:t>world</w:t></w:r>
                </w:p>
                <w:tbl><w:tr>
                  <w:tc><w:p><w:r><w:t>CellA</w:t></w:r></w:p></w:tc>
                  <w:tc><w:p><w:r><w:t>CellB</w:t></w:r></w:p></w:tc>
                </w:tr></w:tbl>
              </w:body>
            </w:document>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val parsed = OfficeExtractor.parseDocxDocumentXml(xml)
        assertTrue(parsed.contains("Hello"))
        assertTrue(parsed.contains("world"))
        assertTrue(parsed.contains("CellA"))
        assertTrue(parsed.contains("CellB"))
        assertFalse(parsed.contains("removed text"))
    }

    @Test
    fun parseXlsx_resolvesSharedAndInlineStrings() {
        val sharedXml = """
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>Product</t></si>
              <si><t>Price</t></si>
            </sst>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val sheetXml = """
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="inlineStr"><is><t>Book</t></is></c>
                  <c r="B2"><v>42</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val shared = OfficeExtractor.parseXlsxSharedStrings(sharedXml)
        assertEquals(listOf("Product", "Price"), shared)
        val parsed = OfficeExtractor.parseXlsxSheet(sheetXml, shared)
        assertTrue(parsed.contains("Product, Price"))
        assertTrue(parsed.contains("Book, 42"))
    }
}
