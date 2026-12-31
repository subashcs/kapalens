package com.kapalens.app.engine

import java.io.ByteArrayOutputStream
import java.util.Locale

data class PdfPage(
    val jpeg: ByteArray,
    val width: Int,
    val height: Int,
)

/**
 * Minimal, dependency-free PDF 1.4 writer embedding each JPEG as a /DCTDecode image XObject.
 */
object PdfWriter {

    fun build(pages: List<PdfPage>): ByteArray {
        require(pages.isNotEmpty()) { "Cannot build an empty PDF." }
        val out = ByteArrayOutputStream()
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))

        writeAscii("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")

        val totalObjects = 2 + pages.size * 3
        val offsets = IntArray(totalObjects + 1)

        fun beginObj(id: Int) {
            offsets[id] = out.size()
            writeAscii("$id 0 obj\n")
        }

        // 1: Catalog
        beginObj(1)
        writeAscii("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        // 2: Pages
        val kids = pages.indices.joinToString(" ") { "${3 + it * 3} 0 R" }
        beginObj(2)
        writeAscii("<< /Type /Pages /Kids [ $kids ] /Count ${pages.size} >>\nendobj\n")

        for ((i, page) in pages.withIndex()) {
            val pageId = 3 + i * 3
            val imgId = pageId + 1
            val contentId = pageId + 2
            val ptW = String.format(Locale.US, "%.2f", page.width * 72.0 / 150.0)
            val ptH = String.format(Locale.US, "%.2f", page.height * 72.0 / 150.0)

            beginObj(pageId)
            writeAscii(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $ptW $ptH] " +
                    "/Resources << /XObject << /Im0 $imgId 0 R >> >> /Contents $contentId 0 R >>\nendobj\n",
            )

            beginObj(imgId)
            writeAscii(
                "<< /Type /XObject /Subtype /Image /Width ${page.width} /Height ${page.height} " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${page.jpeg.size} >>\nstream\n",
            )
            out.write(page.jpeg)
            writeAscii("\nendstream\nendobj\n")

            val stream = "q $ptW 0 0 $ptH 0 0 cm /Im0 Do Q\n".toByteArray(Charsets.ISO_8859_1)
            beginObj(contentId)
            writeAscii("<< /Length ${stream.size} >>\nstream\n")
            out.write(stream)
            writeAscii("endstream\nendobj\n")
        }

        val xrefOffset = out.size()
        writeAscii("xref\n0 ${totalObjects + 1}\n")
        writeAscii("0000000000 65535 f \n")
        for (id in 1..totalObjects) {
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", offsets[id]))
        }
        writeAscii("trailer\n<< /Size ${totalObjects + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }
}
