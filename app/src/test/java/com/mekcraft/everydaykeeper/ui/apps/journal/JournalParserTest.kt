package com.mekcraft.everydaykeeper.ui.apps.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalParserTest {

    @Test
    fun parsesMarkdownAndBareKeeperAssetReferences() {
        val md = """
            今天完成漫画前端界面设计
            ![书架截图](keeper://asset/01M9ABC123456)
            补充记录：keeper://screenshot/01M9XYZ987654
            明天继续接入同步。
        """.trimIndent()

        val blocks = parseJournalBlocks(md)
        assertEquals(5, blocks.size)
        assertEquals(JournalBlock.Paragraph("今天完成漫画前端界面设计"), blocks[0])
        assertEquals(JournalBlock.AssetImage("01M9ABC123456", "书架截图"), blocks[1])
        assertEquals(JournalBlock.Paragraph("补充记录："), blocks[2])
        assertTrue(blocks[3] is JournalBlock.AssetImage)
        assertEquals("01M9XYZ987654", (blocks[3] as JournalBlock.AssetImage).assetId)
        assertEquals(JournalBlock.Paragraph("明天继续接入同步。"), blocks[4])
    }
}
