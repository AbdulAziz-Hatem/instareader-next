package com.instareader.next.extraction

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeExtractorTest {

    @Test
    fun parseDocxDocumentXml_skipsDeletedTrackedChanges() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:r><w:t>Hello </w:t></w:r>
                  <w:del><w:r><w:delText>removed text </w:delText></w:r></w:del>
                  <w:r><w:t>world</w:t></w:r>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val parsed = OfficeExtractor.parseDocxDocumentXml(xml)
        assertTrue(parsed.contains("Hello"))
        assertTrue(parsed.contains("world"))
        assertFalse(parsed.contains("removed text"))
    }
}
