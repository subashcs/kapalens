import PDFKit
import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers

struct SignView: View {
    let onClose: () -> Void

    @State private var sourceURL: URL?
    @State private var pages: [UIImage] = []
    @State private var session = SignSession(pageCount: 0)
    @State private var activeStampPng: Data? = SignStampStore.load()
    @State private var selectedId: UUID?
    @State private var printedName = ""
    @State private var includeDate = false
    @State private var busy = false
    @State private var statusMessage: String?
    @State private var confirmDiscard = false
    @State private var showImporter = false
    @State private var showDraw = false
    @State private var showPhotoImport = false
    @State private var photoItem: PhotosPickerItem?
    @State private var shareURL: URL?
    @State private var launched = false

    var body: some View {
        ZStack {
            Palette.bench.ignoresSafeArea()
            VStack(spacing: 0) {
                topBar
                if pages.isEmpty {
                    Text("Choose a PDF to sign…")
                        .foregroundStyle(Palette.dim)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    pageCanvas
                    controls
                }
            }
            if busy {
                Color.black.opacity(0.6).ignoresSafeArea()
                ProgressView().tint(Palette.safelight)
            }
        }
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.pdf], allowsMultipleSelection: false) { result in
            switch result {
            case .success(let urls):
                guard let url = urls.first else {
                    if sourceURL == nil { onClose() }
                    return
                }
                Task { await open(url) }
            case .failure:
                statusMessage = "Could not open that PDF."
                if sourceURL == nil { onClose() }
            }
        }
        .photosPicker(isPresented: $showPhotoImport, selection: $photoItem, matching: .images)
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            photoItem = nil
            Task { await importStamp(item) }
        }
        .sheet(isPresented: $showDraw) {
            DrawSignatureSheet { png in
                activeStampPng = png
                SignStampStore.save(png)
                showDraw = false
                statusMessage = "Signature ready — tap Place."
            } onCancel: {
                showDraw = false
            }
        }
        .sheet(item: Binding(
            get: { shareURL.map(SignShareItem.init) },
            set: { if $0 == nil { shareURL = nil } }
        )) { item in
            ActivitySheet(items: [item.url])
        }
        .alert("Discard signed PDF?", isPresented: $confirmDiscard) {
            Button("Discard", role: .destructive) { onClose() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Unsaved signature placements will be lost.")
        }
        .alert(statusMessage ?? "", isPresented: Binding(get: { statusMessage != nil }, set: { if !$0 { statusMessage = nil } })) {
            Button("OK", role: .cancel) {}
        }
        .onAppear {
            if !launched {
                launched = true
                showImporter = true
            }
        }
    }

    private var topBar: some View {
        HStack {
            Button("Close") { requestClose() }
                .foregroundStyle(Palette.chalk)
            Spacer()
            Text(pages.isEmpty ? "Sign PDF" : "Page \(session.selectedPage + 1) / \(session.pageCount)")
                .foregroundStyle(Palette.chalk)
                .font(.subheadline.weight(.medium))
            Spacer()
            Button("Export") { Task { await exportSigned() } }
                .fontWeight(.bold)
                .disabled(session.placements.isEmpty)
                .foregroundStyle(session.placements.isEmpty ? Palette.dim : Palette.chalk)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
    }

    private var pageCanvas: some View {
        GeometryReader { geo in
            let page = pages[session.selectedPage]
            let scale = min(geo.size.width / page.size.width, geo.size.height / page.size.height)
            let drawW = page.size.width * scale
            let drawH = page.size.height * scale
            ZStack {
                Image(uiImage: page)
                    .resizable()
                    .interpolation(.high)
                    .frame(width: drawW, height: drawH)
                ForEach(session.placements.filter { $0.pageIndex == session.selectedPage }) { placement in
                    let rect = placement.rect.clamped()
                    if let stamp = UIImage(data: placement.assetPng) {
                        Image(uiImage: stamp)
                            .resizable()
                            .scaledToFit()
                            .frame(width: CGFloat(rect.w) * drawW, height: CGFloat(rect.h) * drawH)
                            .border(selectedId == placement.id ? Palette.safelight : Palette.edge, width: selectedId == placement.id ? 2 : 1)
                            .position(
                                x: CGFloat(rect.x + rect.w / 2) * drawW,
                                y: CGFloat(rect.y + rect.h / 2) * drawH
                            )
                            .gesture(
                                DragGesture()
                                    .onChanged { value in
                                        selectedId = placement.id
                                        var next = placement
                                        let nx = min(1 - rect.w, max(0, rect.x + Float(value.translation.width / drawW)))
                                        let ny = min(1 - rect.h, max(0, rect.y + Float(value.translation.height / drawH)))
                                        next.rect = NormalizedRect(x: nx, y: ny, w: rect.w, h: rect.h)
                                        session.update(next)
                                    }
                            )
                            .onTapGesture { selectedId = placement.id }
                    }
                }
            }
            .frame(width: drawW, height: drawH)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .padding(12)
    }

    private var controls: some View {
        VStack(spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    chip("Draw") { showDraw = true }
                    chip("Use saved") {
                        if let saved = SignStampStore.load() {
                            activeStampPng = saved
                            statusMessage = "Using saved signature."
                        } else {
                            statusMessage = "No saved signature yet."
                        }
                    }
                    chip("Import") { showPhotoImport = true }
                    chip("Place", accent: activeStampPng != nil) { placeStamp() }
                    Button("Delete") {
                        if let id = selectedId {
                            session.remove(id: id)
                            selectedId = nil
                        }
                    }
                    .disabled(selectedId == nil)
                    .foregroundStyle(selectedId == nil ? Palette.dim : Palette.chalk)
                }
            }
            HStack {
                TextField("Printed name", text: $printedName)
                    .textFieldStyle(.roundedBorder)
                    .onChange(of: printedName) { _, value in
                        if value.count > 48 { printedName = String(value.prefix(48)) }
                    }
                chip("Date", accent: includeDate) { includeDate.toggle() }
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(pages.indices, id: \.self) { idx in
                        Button("\(idx + 1)") {
                            session.selectPage(idx)
                            selectedId = nil
                        }
                        .frame(width: 48, height: 48)
                        .background(Palette.bench)
                        .overlay(
                            RoundedRectangle(cornerRadius: 6)
                                .stroke(idx == session.selectedPage ? Palette.safelight : Palette.edge, lineWidth: idx == session.selectedPage ? 2 : 1)
                        )
                        .foregroundStyle(idx == session.selectedPage ? Palette.safelight : Palette.chalk)
                    }
                }
            }
        }
        .padding(12)
        .background(Palette.tray)
    }

    private func chip(_ title: String, accent: Bool = false, action: @escaping () -> Void) -> some View {
        Button(title, action: action)
            .font(.caption)
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(Palette.bench)
            .overlay(RoundedRectangle(cornerRadius: 6).stroke(accent ? Palette.safelight : Palette.edge, lineWidth: 1))
            .foregroundStyle(accent ? Palette.safelight : Palette.chalk)
    }

    private func requestClose() {
        if session.placements.isEmpty { onClose() } else { confirmDiscard = true }
    }

    private func placeStamp() {
        guard let stamp = activeStampPng else {
            statusMessage = "Draw or import a signature first."
            return
        }
        guard session.canAddPlacement else {
            statusMessage = "Placement limit reached."
            return
        }
        let placement = SignPlacement(
            id: UUID(),
            pageIndex: session.selectedPage,
            rect: NormalizedRect(x: 0.55, y: 0.72, w: 0.35, h: 0.14),
            assetPng: stamp,
            printedName: printedName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : printedName,
            includeDate: includeDate
        )
        if session.add(placement) {
            selectedId = placement.id
        }
    }

    private func open(_ url: URL) async {
        busy = true
        defer { busy = false }
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }
        guard let doc = PDFDocument(url: url), doc.pageCount > 0, doc.pageCount <= signMaxPages else {
            statusMessage = "Could not open that PDF."
            if sourceURL == nil { onClose() }
            return
        }
        var images: [UIImage] = []
        for i in 0..<doc.pageCount {
            guard let page = doc.page(at: i) else { continue }
            let bounds = page.bounds(for: .mediaBox)
            let longest = max(bounds.width, bounds.height)
            let scale = 1650 / max(longest, 1)
            let size = CGSize(width: max(1, bounds.width * scale), height: max(1, bounds.height * scale))
            let renderer = UIGraphicsImageRenderer(size: size)
            let image = renderer.image { ctx in
                UIColor.white.setFill()
                ctx.fill(CGRect(origin: .zero, size: size))
                ctx.cgContext.saveGState()
                ctx.cgContext.translateBy(x: 0, y: size.height)
                ctx.cgContext.scaleBy(x: scale, y: -scale)
                page.draw(with: .mediaBox, to: ctx.cgContext)
                ctx.cgContext.restoreGState()
            }
            images.append(image)
        }
        guard !images.isEmpty else {
            statusMessage = "Could not open that PDF."
            if sourceURL == nil { onClose() }
            return
        }
        sourceURL = url
        pages = images
        session = SignSession(pageCount: images.count)
        selectedId = nil
    }

    private func importStamp(_ item: PhotosPickerItem) async {
        guard let data = try? await item.loadTransferable(type: Data.self) else {
            statusMessage = "Could not import that image."
            return
        }
        activeStampPng = data
        SignStampStore.save(data)
        statusMessage = "Signature stamp ready."
    }

    private func isoToday() -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: Date())
    }

    private func bakeCaption(stamp: UIImage, text: String?) -> UIImage {
        guard let text, !text.isEmpty else { return stamp }
        let font = UIFont.systemFont(ofSize: max(22, min(48, stamp.size.height * 0.22)))
        let attrs: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: UIColor.black]
        let textSize = (text as NSString).size(withAttributes: attrs)
        let width = max(stamp.size.width, textSize.width + 24)
        let height = stamp.size.height + textSize.height + 16
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: height))
        return renderer.image { _ in
            stamp.draw(at: CGPoint(x: (width - stamp.size.width) / 2, y: 0))
            (text as NSString).draw(
                at: CGPoint(x: (width - textSize.width) / 2, y: stamp.size.height + 8),
                withAttributes: attrs
            )
        }
    }

    private func exportSigned() async {
        guard !session.placements.isEmpty else { return }
        busy = true
        defer { busy = false }
        if let annotated = tryAnnotate(), let url = writeTemp(annotated, prefix: "kapalens-signed") {
            shareURL = url
            statusMessage = "Signed (kept text)."
            return
        }
        if let flat = flattenExport(), let url = writeTemp(flat, prefix: "kapalens-signed") {
            shareURL = url
            statusMessage = "Signed (flattened for compatibility)."
        } else {
            statusMessage = "Could not save signed PDF."
        }
    }

    private func tryAnnotate() -> Data? {
        guard let sourceURL else { return nil }
        let accessed = sourceURL.startAccessingSecurityScopedResource()
        defer { if accessed { sourceURL.stopAccessingSecurityScopedResource() } }
        guard let doc = PDFDocument(url: sourceURL) else { return nil }
        let date = isoToday()
        for placement in session.placements {
            guard let page = doc.page(at: placement.pageIndex),
                  let stamp = UIImage(data: placement.assetPng) else { continue }
            let captionText = SignEngine.caption(printedName: placement.printedName, includeDate: placement.includeDate, isoDate: date)
            let image = bakeCaption(stamp: stamp, text: captionText)
            let bounds = page.bounds(for: .mediaBox)
            let r = placement.rect.clamped()
            let w = CGFloat(r.w) * bounds.width
            let h = CGFloat(r.h) * bounds.height
            let x = CGFloat(r.x) * bounds.width
            let y = bounds.height - (CGFloat(r.y) * bounds.height + h)
            let annotation = ImageStampAnnotation(image: image, bounds: CGRect(x: x, y: y, width: w, height: h))
            page.addAnnotation(annotation)
        }
        return doc.dataRepresentation()
    }

    private func flattenExport() -> Data? {
        let date = isoToday()
        var pdfPages: [PdfPage] = []
        for (index, page) in pages.enumerated() {
            guard var pixels = argbPixels(from: page) else { return nil }
            for placement in session.placements where placement.pageIndex == index {
                guard let stampImg = UIImage(data: placement.assetPng) else { continue }
                let captionText = SignEngine.caption(printedName: placement.printedName, includeDate: placement.includeDate, isoDate: date)
                let stamped = bakeCaption(stamp: stampImg, text: captionText)
                guard let stampPixels = argbPixels(from: stamped) else { continue }
                pixels = SignEngine.compositeArgb(
                    page: pixels,
                    pageW: Int(page.size.width.rounded()),
                    pageH: Int(page.size.height.rounded()),
                    stamp: stampPixels,
                    stampW: Int(stamped.size.width.rounded()),
                    stampH: Int(stamped.size.height.rounded()),
                    rect: placement.rect
                )
            }
            let w = Int(page.size.width.rounded())
            let h = Int(page.size.height.rounded())
            guard let composed = image(fromArgb: pixels, width: w, height: h),
                  let jpeg = composed.jpegData(compressionQuality: 0.85) else { return nil }
            pdfPages.append(PdfPage(jpeg: jpeg, width: w, height: h))
        }
        return PdfWriter.build(pages: pdfPages)
    }

    private func writeTemp(_ data: Data, prefix: String) -> URL? {
        let stamp = ISO8601DateFormatter().string(from: Date()).replacingOccurrences(of: ":", with: "-")
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(prefix)-\(stamp).pdf")
        do {
            try data.write(to: url, options: .atomic)
            return url
        } catch {
            return nil
        }
    }
}

private final class ImageStampAnnotation: PDFAnnotation {
    private let image: UIImage

    init(image: UIImage, bounds: CGRect) {
        self.image = image
        super.init(bounds: bounds, forType: .stamp, withProperties: nil)
    }

    required init?(coder: NSCoder) { nil }

    override func draw(with box: PDFDisplayBox, in context: CGContext) {
        UIGraphicsPushContext(context)
        image.draw(in: bounds)
        UIGraphicsPopContext()
    }
}

private enum SignStampStore {
    private static var url: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("signature-stamp.png")
    }

    static func load() -> Data? {
        try? Data(contentsOf: url)
    }

    static func save(_ data: Data) {
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? data.write(to: url, options: .atomic)
    }
}

private struct SignShareItem: Identifiable {
    let id = UUID()
    let url: URL
}

private struct ActivitySheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

private struct DrawSignatureSheet: View {
    let onUse: (Data) -> Void
    let onCancel: () -> Void
    @State private var strokes: [[CGPoint]] = []
    @State private var current: [CGPoint] = []

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                DrawPad(strokes: $strokes, current: $current)
                    .frame(height: 220)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 6))
                    .overlay(RoundedRectangle(cornerRadius: 6).stroke(Palette.edge))
                HStack {
                    Button("Clear") { strokes = []; current = [] }
                    Spacer()
                    Button("Cancel", action: onCancel)
                    Button("Use") {
                        if let data = rasterize(strokes: strokes + (current.isEmpty ? [] : [current]), size: CGSize(width: 900, height: 360)) {
                            onUse(data)
                        }
                    }
                    .fontWeight(.bold)
                }
            }
            .padding()
            .background(Palette.tray)
            .navigationTitle("Draw signature")
            .navigationBarTitleDisplayMode(.inline)
        }
    }
}

private struct DrawPad: View {
    @Binding var strokes: [[CGPoint]]
    @Binding var current: [CGPoint]

    var body: some View {
        GeometryReader { _ in
            Path { path in
                for stroke in strokes + (current.isEmpty ? [] : [current]) {
                    guard let first = stroke.first else { continue }
                    path.move(to: first)
                    for point in stroke.dropFirst() { path.addLine(to: point) }
                }
            }
            .stroke(Color.black, style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round))
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        current.append(value.location)
                    }
                    .onEnded { _ in
                        if !current.isEmpty { strokes.append(current) }
                        current = []
                    }
            )
        }
    }
}

private func rasterize(strokes: [[CGPoint]], size: CGSize) -> Data? {
    let all = strokes.flatMap { $0 }
    guard let minX = all.map(\.x).min(), let maxX = all.map(\.x).max(),
          let minY = all.map(\.y).min(), let maxY = all.map(\.y).max(),
          maxX - minX > 2, maxY - minY > 2 else { return nil }
    let renderer = UIGraphicsImageRenderer(size: size)
    let image = renderer.image { ctx in
        UIColor.clear.setFill()
        ctx.fill(CGRect(origin: .zero, size: size))
        let pad: CGFloat = 24
        let scale = min((size.width - pad * 2) / (maxX - minX), (size.height - pad * 2) / (maxY - minY))
        ctx.cgContext.setStrokeColor(UIColor.black.cgColor)
        ctx.cgContext.setLineWidth(5)
        ctx.cgContext.setLineCap(.round)
        ctx.cgContext.setLineJoin(.round)
        for stroke in strokes {
            guard let first = stroke.first else { continue }
            let mapped = { (p: CGPoint) -> CGPoint in
                CGPoint(
                    x: pad + (p.x - minX) * scale + (size.width - pad * 2 - (maxX - minX) * scale) / 2,
                    y: pad + (p.y - minY) * scale + (size.height - pad * 2 - (maxY - minY) * scale) / 2
                )
            }
            ctx.cgContext.move(to: mapped(first))
            for point in stroke.dropFirst() { ctx.cgContext.addLine(to: mapped(point)) }
            ctx.cgContext.strokePath()
        }
    }
    return image.pngData()
}

private func argbPixels(from image: UIImage) -> [UInt32]? {
    guard let cg = image.cgImage else { return nil }
    let w = cg.width
    let h = cg.height
    var rgba = [UInt8](repeating: 0, count: w * h * 4)
    guard let ctx = CGContext(
        data: &rgba,
        width: w,
        height: h,
        bitsPerComponent: 8,
        bytesPerRow: w * 4,
        space: CGColorSpaceCreateDeviceRGB(),
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
    ) else { return nil }
    ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
    var out = [UInt32](repeating: 0, count: w * h)
    for i in 0..<(w * h) {
        let o = i * 4
        let r = UInt32(rgba[o])
        let g = UInt32(rgba[o + 1])
        let b = UInt32(rgba[o + 2])
        let a = UInt32(rgba[o + 3])
        out[i] = (a << 24) | (r << 16) | (g << 8) | b
    }
    return out
}

private func image(fromArgb pixels: [UInt32], width: Int, height: Int) -> UIImage? {
    var rgba = [UInt8](repeating: 0, count: width * height * 4)
    for i in 0..<(width * height) {
        let p = pixels[i]
        let o = i * 4
        rgba[o] = UInt8((p >> 16) & 255)
        rgba[o + 1] = UInt8((p >> 8) & 255)
        rgba[o + 2] = UInt8(p & 255)
        rgba[o + 3] = UInt8((p >> 24) & 255)
    }
    guard let ctx = CGContext(
        data: &rgba,
        width: width,
        height: height,
        bitsPerComponent: 8,
        bytesPerRow: width * 4,
        space: CGColorSpaceCreateDeviceRGB(),
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
    ), let cg = ctx.makeImage() else { return nil }
    return UIImage(cgImage: cg)
}
