import Foundation

struct PdfPage {
    let jpeg: Data
    let width: Int
    let height: Int
}

/// Minimal, dependency-free PDF 1.4 writer embedding each JPEG as a /DCTDecode image XObject.
enum PdfWriter {

    static func build(pages: [PdfPage]) -> Data {
        precondition(!pages.isEmpty, "Cannot build an empty PDF.")
        var out = Data()
        func appendAscii(_ s: String) {
            if let d = s.data(using: .isoLatin1) { out.append(d) }
        }

        appendAscii("%PDF-1.4\n%\u{00E2}\u{00E3}\u{00CF}\u{00D3}\n")

        let totalObjects = 2 + pages.count * 3
        var offsets = [Int](repeating: 0, count: totalObjects + 1)

        func beginObj(_ id: Int) {
            offsets[id] = out.count
            appendAscii("\(id) 0 obj\n")
        }

        beginObj(1)
        appendAscii("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        let kids = (0..<pages.count).map { "\(3 + $0 * 3) 0 R" }.joined(separator: " ")
        beginObj(2)
        appendAscii("<< /Type /Pages /Kids [ \(kids) ] /Count \(pages.count) >>\nendobj\n")

        for (i, page) in pages.enumerated() {
            let pageId = 3 + i * 3
            let imgId = pageId + 1
            let contentId = pageId + 2
            let ptW = String(format: "%.2f", Double(page.width) * 72.0 / 150.0)
            let ptH = String(format: "%.2f", Double(page.height) * 72.0 / 150.0)

            beginObj(pageId)
            appendAscii(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 \(ptW) \(ptH)] " +
                "/Resources << /XObject << /Im0 \(imgId) 0 R >> >> /Contents \(contentId) 0 R >>\nendobj\n"
            )

            beginObj(imgId)
            appendAscii(
                "<< /Type /XObject /Subtype /Image /Width \(page.width) /Height \(page.height) " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length \(page.jpeg.count) >>\nstream\n"
            )
            out.append(page.jpeg)
            appendAscii("\nendstream\nendobj\n")

            let stream = "q \(ptW) 0 0 \(ptH) 0 0 cm /Im0 Do Q\n"
            let streamData = stream.data(using: .isoLatin1) ?? Data()
            beginObj(contentId)
            appendAscii("<< /Length \(streamData.count) >>\nstream\n")
            out.append(streamData)
            appendAscii("endstream\nendobj\n")
        }

        let xrefOffset = out.count
        appendAscii("xref\n0 \(totalObjects + 1)\n")
        appendAscii("0000000000 65535 f \n")
        for id in 1...totalObjects {
            appendAscii(String(format: "%010d 00000 n \n", offsets[id]))
        }
        appendAscii("trailer\n<< /Size \(totalObjects + 1) /Root 1 0 R >>\nstartxref\n\(xrefOffset)\n%%EOF\n")
        return out
    }
}
