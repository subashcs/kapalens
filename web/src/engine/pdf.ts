export interface PdfPage {
  jpeg: Uint8Array;
  width: number;
  height: number;
}

const enc = new TextEncoder();

function strBytes(s: string): Uint8Array {
  return enc.encode(s);
}

/**
 * Builds a minimal, valid PDF 1.4 document embedding each JPEG directly as a /DCTDecode XObject.
 * Page dimensions are sized at 150 DPI (in PDF points: px * 72 / 150) with zero margins.
 */
export function buildPdf(pages: readonly PdfPage[]): Uint8Array {
  if (pages.length === 0) throw new Error("Cannot build an empty PDF.");

  const chunks: Uint8Array[] = [];
  let offset = 0;
  const push = (b: Uint8Array) => {
    chunks.push(b);
    offset += b.length;
  };
  const pushStr = (s: string) => push(strBytes(s));

  pushStr("%PDF-1.4\n%\xE2\xE3\xCF\xD3\n");

  // Object numbering:
  // 1 = Catalog
  // 2 = Pages
  // For page i (0-based):
  //   3 + i*3     = Page
  //   3 + i*3 + 1 = Image XObject
  //   3 + i*3 + 2 = Content stream
  const totalObjects = 2 + pages.length * 3;
  const offsets = new Array<number>(totalObjects + 1).fill(0);

  const beginObj = (id: number) => {
    offsets[id] = offset;
    pushStr(`${id} 0 obj\n`);
  };

  // 1: Catalog
  beginObj(1);
  pushStr("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

  // 2: Pages
  const kids = pages.map((_, i) => `${3 + i * 3} 0 R`).join(" ");
  beginObj(2);
  pushStr(`<< /Type /Pages /Kids [ ${kids} ] /Count ${pages.length} >>\nendobj\n`);

  for (let i = 0; i < pages.length; i++) {
    const { jpeg, width, height } = pages[i];
    const pageId = 3 + i * 3;
    const imgId = pageId + 1;
    const contentId = pageId + 2;

    const ptW = +((width * 72) / 150).toFixed(2);
    const ptH = +((height * 72) / 150).toFixed(2);

    // Page object
    beginObj(pageId);
    pushStr(
      `<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${ptW} ${ptH}] ` +
      `/Resources << /XObject << /Im0 ${imgId} 0 R >> >> /Contents ${contentId} 0 R >>\nendobj\n`,
    );

    // Image XObject
    beginObj(imgId);
    pushStr(
      `<< /Type /XObject /Subtype /Image /Width ${width} /Height ${height} ` +
      `/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.length} >>\nstream\n`,
    );
    push(jpeg);
    pushStr("\nendstream\nendobj\n");

    // Content stream drawing image full-bleed
    const streamStr = `q ${ptW} 0 0 ${ptH} 0 0 cm /Im0 Do Q\n`;
    const streamBytes = strBytes(streamStr);
    beginObj(contentId);
    pushStr(`<< /Length ${streamBytes.length} >>\nstream\n`);
    push(streamBytes);
    pushStr("endstream\nendobj\n");
  }

  const xrefOffset = offset;
  pushStr(`xref\n0 ${totalObjects + 1}\n`);
  pushStr("0000000000 65535 f \n");
  for (let id = 1; id <= totalObjects; id++) {
    pushStr(`${String(offsets[id]).padStart(10, "0")} 00000 n \n`);
  }
  pushStr(
    `trailer\n<< /Size ${totalObjects + 1} /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF\n`,
  );

  const out = new Uint8Array(offset);
  let pos = 0;
  for (const c of chunks) {
    out.set(c, pos);
    pos += c.length;
  }
  return out;
}
