import Photos
import PhotosUI
import SwiftUI
import UIKit
import Vision
import VisionKit

private let maxScanPages = 30

struct ScannedPage: Identifiable {
    let id = UUID()
    let image: UIImage
    var turns: Int = 0
    var modeOverride: ScanMode? = nil
}

struct ScanView: View {
    let onClose: () -> Void

    @State private var pages: [ScannedPage] = []
    @State private var selected = 0
    @State private var defaultMode: ScanMode = .color
    @State private var applyToAll = true
    @State private var preview: UIImage?
    @State private var showVisionKit = false
    @State private var showPhotoPicker = false
    @State private var pickedItems: [PhotosPickerItem] = []
    @State private var pendingCrop: (UIImage, ScanQuad)?
    @State private var confirmDiscard = false
    @State private var shareUrl: URL?
    @State private var statusMessage: String?
    @State private var busy = false

    private var currentPage: ScannedPage? {
        pages.indices.contains(selected) ? pages[selected] : nil
    }

    private var effectiveMode: ScanMode {
        currentPage?.modeOverride ?? defaultMode
    }

    var body: some View {
        ZStack {
            Palette.bench.ignoresSafeArea()
            if let crop = pendingCrop {
                CornerAdjustView(image: crop.0, initialQuad: crop.1) { quad in
                    let warped = warpUIImage(crop.0, quad: quad)
                    pages.append(ScannedPage(image: warped))
                    selected = pages.count - 1
                    pendingCrop = nil
                } onCancel: {
                    pendingCrop = nil
                }
            } else {
                VStack(spacing: 0) {
                    topBar
                    if pages.isEmpty {
                        emptyState
                    } else {
                        previewStage
                        controlsBar
                    }
                }
            }
            if busy {
                Color.black.opacity(0.6).ignoresSafeArea()
                ProgressView().tint(Palette.safelight)
            }
        }
        .photosPicker(isPresented: $showPhotoPicker, selection: $pickedItems, maxSelectionCount: 1, matching: .images)
        .onChange(of: pickedItems) { _, items in
            guard let item = items.first else { return }
            pickedItems = []
            Task { await loadPhotoForCrop(item) }
        }
        .sheet(isPresented: $showVisionKit) {
            VisionKitScanner { scanned in
                showVisionKit = false
                let room = max(0, maxScanPages - pages.count)
                let keep = scanned.prefix(room)
                pages.append(contentsOf: keep.map { ScannedPage(image: $0) })
                if !pages.isEmpty { selected = pages.count - 1 }
            } onCancel: {
                showVisionKit = false
            }
        }
        .sheet(item: Binding(
            get: { shareUrl.map(ScanShareItem.init) },
            set: { if $0 == nil { shareUrl = nil } }
        )) { item in
            ActivitySheet(items: [item.url])
        }
        .alert("Discard scanned pages?", isPresented: $confirmDiscard) {
            Button("Discard", role: .destructive) { onClose() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Unsaved pages in this scan will be lost.")
        }
        .alert(statusMessage ?? "", isPresented: Binding(get: { statusMessage != nil }, set: { if !$0 { statusMessage = nil } })) {
            Button("OK", role: .cancel) {}
        }
        .task(id: "\(currentPage?.id.uuidString ?? "none")-\(currentPage?.turns ?? 0)-\(effectiveMode.rawValue)") {
            await refreshPreview()
        }
    }

    private var topBar: some View {
        HStack {
            Button("Close") {
                if pages.isEmpty { onClose() } else { confirmDiscard = true }
            }
            .foregroundStyle(Palette.chalk)
            Spacer()
            Text(pages.isEmpty ? "Document scanner" : "Page \(selected + 1) / \(pages.count)")
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Palette.chalk)
            Spacer()
            if !pages.isEmpty {
                Button("JPEGs") { Task { await saveJpegs() } }
                    .foregroundStyle(Palette.chalk)
                    .padding(.trailing, 8)
                Button("Save PDF") { Task { await exportPdf() } }
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(Palette.safelight)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
    }

    private var emptyState: some View {
        VStack(spacing: 16) {
            Spacer()
            Text("Capture pages with your camera or choose an existing photo. Straighten corners, clean up lighting, and export as a multi-page PDF or JPEGs.")
                .font(.body)
                .foregroundStyle(Palette.dim)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 28)
            VStack(spacing: 10) {
                if VNDocumentCameraViewController.isSupported {
                    Button { showVisionKit = true } label: {
                        Text("Scan with camera")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(PrimaryButton())
                }
                Button { showPhotoPicker = true } label: {
                    Text("Choose a photo")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(QuietButton())
            }
            .frame(maxWidth: 320)
            Spacer()
        }
    }

    private var previewStage: some View {
        ZStack {
            if let img = preview {
                Image(uiImage: img)
                    .resizable()
                    .scaledToFit()
                    .padding(12)
            } else {
                ProgressView().tint(Palette.safelight)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var controlsBar: some View {
        VStack(spacing: 10) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(ScanMode.allCases) { mode in
                        let active = effectiveMode == mode
                        Button(mode.label) {
                            if applyToAll {
                                defaultMode = mode
                                for i in pages.indices { pages[i].modeOverride = nil }
                            } else if pages.indices.contains(selected) {
                                pages[selected].modeOverride = mode
                            }
                        }
                        .font(.caption.weight(.medium))
                        .foregroundStyle(active ? Palette.safelight : Palette.chalk)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .overlay(RoundedRectangle(cornerRadius: 6).stroke(active ? Palette.safelight : Palette.edge))
                    }
                }
                .padding(.horizontal, 12)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    Button(applyToAll ? "All pages" : "This page") { applyToAll.toggle() }
                        .font(.caption)
                        .foregroundStyle(applyToAll ? Palette.safelight : Palette.chalk)
                    Button("Rotate") {
                        if pages.indices.contains(selected) {
                            pages[selected].turns = (pages[selected].turns + 1) % 4
                        }
                    }.font(.caption).foregroundStyle(Palette.chalk)
                    Button("←") {
                        if selected > 0 {
                            pages.swapAt(selected, selected - 1)
                            selected -= 1
                        }
                    }.disabled(selected == 0).foregroundStyle(selected > 0 ? Palette.chalk : Palette.dim)
                    Button("→") {
                        if selected < pages.count - 1 {
                            pages.swapAt(selected, selected + 1)
                            selected += 1
                        }
                    }.disabled(selected >= pages.count - 1).foregroundStyle(selected < pages.count - 1 ? Palette.chalk : Palette.dim)
                    Button("Delete") {
                        pages.remove(at: selected)
                        selected = max(0, min(selected, pages.count - 1))
                    }.font(.caption).foregroundStyle(Palette.chalk)
                }
                .padding(.horizontal, 12)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    if pages.count < maxScanPages {
                        if VNDocumentCameraViewController.isSupported {
                            Button("+ Cam") { showVisionKit = true }
                                .font(.caption.weight(.medium))
                                .foregroundStyle(Palette.chalk)
                                .frame(width: 52, height: 48)
                                .overlay(RoundedRectangle(cornerRadius: 6).stroke(Palette.edge))
                        }
                        Button("+ Photo") { showPhotoPicker = true }
                            .font(.caption.weight(.medium))
                            .foregroundStyle(Palette.chalk)
                            .frame(width: 56, height: 48)
                            .overlay(RoundedRectangle(cornerRadius: 6).stroke(Palette.edge))
                    }
                    ForEach(Array(pages.enumerated()), id: \.element.id) { idx, _ in
                        Button("\(idx + 1)") { selected = idx }
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(idx == selected ? Palette.safelight : Palette.chalk)
                            .frame(width: 48, height: 48)
                            .background(Palette.bench)
                            .overlay(RoundedRectangle(cornerRadius: 6).stroke(idx == selected ? Palette.safelight : Palette.edge, lineWidth: idx == selected ? 2 : 1))
                    }
                }
                .padding(.horizontal, 12)
            }
        }
        .padding(.vertical, 10)
        .background(Palette.tray)
    }

    private func refreshPreview() async {
        guard let page = currentPage else { preview = nil; return }
        let mode = effectiveMode
        let img = await Task.detached(priority: .userInitiated) {
            renderScanUIImage(page.image, turns: page.turns, mode: mode, maxSide: 1200)
        }.value
        guard !Task.isCancelled else { return }
        preview = img
    }

    private func loadPhotoForCrop(_ item: PhotosPickerItem) async {
        busy = true
        defer { busy = false }
        guard let data = try? await item.loadTransferable(type: Data.self),
              let picked = UIImage(data: data) else { return }
        let ui = normalizedImage(picked)
        let quad = await Task.detached { detectVisionQuad(ui) }.value
        pendingCrop = (ui, quad)
    }

    private func exportPdf() async {
        busy = true
        defer { busy = false }
        let snapshot = pages
        let defMode = defaultMode
        let url: URL? = await Task.detached(priority: .userInitiated) {
            var pdfPages: [PdfPage] = []
            for p in snapshot {
                guard let rendered = renderScanUIImage(p.image, turns: p.turns, mode: p.modeOverride ?? defMode, maxSide: nil),
                      let jpeg = rendered.jpegData(compressionQuality: 0.88) else { continue }
                pdfPages.append(PdfPage(jpeg: jpeg, width: Int(rendered.size.width * rendered.scale), height: Int(rendered.size.height * rendered.scale)))
            }
            guard !pdfPages.isEmpty else { return nil }
            let data = PdfWriter.build(pages: pdfPages)
            let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("kapalens-scan-\(UUID().uuidString).pdf")
            do {
                try data.write(to: tmp, options: .atomic)
                return tmp
            } catch {
                return nil
            }
        }.value
        if let url { shareUrl = url } else { statusMessage = "Could not build PDF." }
    }

    private func saveJpegs() async {
        busy = true
        defer { busy = false }
        let snapshot = pages
        let defMode = defaultMode
        let images: [UIImage] = await Task.detached(priority: .userInitiated) {
            snapshot.compactMap { p in
                renderScanUIImage(p.image, turns: p.turns, mode: p.modeOverride ?? defMode, maxSide: nil)
            }
        }.value
        guard !images.isEmpty else {
            statusMessage = "Could not prepare the scanned images."
            return
        }

        let authorization = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard authorization == .authorized || authorization == .limited else {
            statusMessage = "Photos permission is needed to save JPEGs."
            return
        }

        var saved = 0
        for img in images {
            do {
                try await saveToPhotoLibrary(img)
                saved += 1
            } catch {
                // Keep trying the remaining pages and report the actual saved count below.
            }
        }

        if saved == images.count {
            statusMessage = saved == 1 ? "Saved JPEG to Photos." : "Saved \(saved) JPEGs to Photos."
        } else if saved > 0 {
            statusMessage = "Saved \(saved) of \(images.count) JPEGs to Photos."
        } else {
            statusMessage = "Could not save the scanned images."
        }
    }

    private func saveToPhotoLibrary(_ image: UIImage) async throws {
        try await withCheckedThrowingContinuation { continuation in
            PHPhotoLibrary.shared().performChanges({
                PHAssetChangeRequest.creationRequestForAsset(from: image)
            }) { success, error in
                if success {
                    continuation.resume()
                } else if let error {
                    continuation.resume(throwing: error)
                } else {
                    continuation.resume(throwing: NSError(domain: "Kapalens.ScanSave", code: 1, userInfo: [NSLocalizedDescriptionKey: "Could not save image."]))
                }
            }
        }
    }
}

private struct ScanShareItem: Identifiable {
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

private struct VisionKitScanner: UIViewControllerRepresentable {
    let onFinish: ([UIImage]) -> Void
    let onCancel: () -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish, onCancel: onCancel) }

    func makeUIViewController(context: Context) -> VNDocumentCameraViewController {
        let vc = VNDocumentCameraViewController()
        vc.delegate = context.coordinator
        return vc
    }

    func updateUIViewController(_ uiViewController: VNDocumentCameraViewController, context: Context) {}

    final class Coordinator: NSObject, VNDocumentCameraViewControllerDelegate {
        let onFinish: ([UIImage]) -> Void
        let onCancel: () -> Void
        init(onFinish: @escaping ([UIImage]) -> Void, onCancel: @escaping () -> Void) {
            self.onFinish = onFinish
            self.onCancel = onCancel
        }
        func documentCameraViewController(_ controller: VNDocumentCameraViewController, didFinishWith scan: VNDocumentCameraScan) {
            let imgs = (0..<scan.pageCount).map { scan.imageOfPage(at: $0) }
            onFinish(imgs)
        }
        func documentCameraViewControllerDidCancel(_ controller: VNDocumentCameraViewController) { onCancel() }
        func documentCameraViewController(_ controller: VNDocumentCameraViewController, didFailWithError error: Error) { onCancel() }
    }
}

private struct CornerAdjustView: View {
    let image: UIImage
    @State var quad: ScanQuad
    let onConfirm: (ScanQuad) -> Void
    let onCancel: () -> Void

    init(image: UIImage, initialQuad: ScanQuad, onConfirm: @escaping (ScanQuad) -> Void, onCancel: @escaping () -> Void) {
        self.image = image
        self._quad = State(initialValue: initialQuad)
        self.onConfirm = onConfirm
        self.onCancel = onCancel
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Button("Cancel", action: onCancel).foregroundStyle(Palette.chalk)
                Spacer()
                Text("Adjust corners").font(.subheadline.weight(.medium)).foregroundStyle(Palette.chalk)
                Spacer()
                Button("Keep page") { onConfirm(quad) }
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(Palette.safelight)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)

            GeometryReader { geo in
                let aspect = image.size.width / max(1, image.size.height)
                let boxAspect = geo.size.width / max(1, geo.size.height)
                let fitted = aspect > boxAspect
                    ? CGSize(width: geo.size.width, height: geo.size.width / aspect)
                    : CGSize(width: geo.size.height * aspect, height: geo.size.height)
                let ox = (geo.size.width - fitted.width) / 2
                let oy = (geo.size.height - fitted.height) / 2

                ZStack {
                    Image(uiImage: image)
                        .resizable()
                        .frame(width: fitted.width, height: fitted.height)
                        .position(x: geo.size.width / 2, y: geo.size.height / 2)

                    Path { p in
                        let pts = quad.array.map { CGPoint(x: ox + $0.x * fitted.width, y: oy + $0.y * fitted.height) }
                        p.move(to: pts[0])
                        for pt in pts.dropFirst() { p.addLine(to: pt) }
                        p.closeSubpath()
                    }
                    .stroke(Palette.safelight, lineWidth: 2.5)

                    cornerHandle(pt: $quad.tl, ox: ox, oy: oy, w: fitted.width, h: fitted.height)
                    cornerHandle(pt: $quad.tr, ox: ox, oy: oy, w: fitted.width, h: fitted.height)
                    cornerHandle(pt: $quad.br, ox: ox, oy: oy, w: fitted.width, h: fitted.height)
                    cornerHandle(pt: $quad.bl, ox: ox, oy: oy, w: fitted.width, h: fitted.height)
                }
                .frame(width: geo.size.width, height: geo.size.height)
                .coordinateSpace(name: "scanCrop")
            }
            .padding(12)
        }
    }

    private func cornerHandle(pt: Binding<ScanPoint>, ox: CGFloat, oy: CGFloat, w: CGFloat, h: CGFloat) -> some View {
        Circle()
            .fill(Palette.safelight)
            .frame(width: 24, height: 24)
            .overlay(Circle().stroke(Palette.bench, lineWidth: 2))
            .frame(width: 44, height: 44)
            .contentShape(Circle())
            .position(x: ox + pt.wrappedValue.x * w, y: oy + pt.wrappedValue.y * h)
            .gesture(
                DragGesture(coordinateSpace: .named("scanCrop"))
                    .onChanged { val in
                        let nx = min(1, max(0, (val.location.x - ox) / max(1, w)))
                        let ny = min(1, max(0, (val.location.y - oy) / max(1, h)))
                        pt.wrappedValue = ScanPoint(x: nx, y: ny)
                    }
            )
            .accessibilityLabel("Document corner")
            .accessibilityValue("\(Int(pt.wrappedValue.x * 100)), \(Int(pt.wrappedValue.y * 100))")
    }
}

private func normalizedImage(_ image: UIImage) -> UIImage {
    guard image.imageOrientation != .up else { return image }
    let format = UIGraphicsImageRendererFormat()
    format.scale = image.scale
    format.opaque = true
    let renderer = UIGraphicsImageRenderer(size: image.size, format: format)
    return renderer.image { _ in
        image.draw(in: CGRect(origin: .zero, size: image.size))
    }
}

private func detectVisionQuad(_ image: UIImage) -> ScanQuad {
    guard let cg = image.cgImage else { return .defaultInset }
    let req = VNDetectRectanglesRequest()
    req.maximumObservations = 1
    req.minimumConfidence = 0.5
    let handler = VNImageRequestHandler(cgImage: cg, options: [:])
    try? handler.perform([req])
    guard let rect = req.results?.first else { return .defaultInset }
    // Vision uses bottom-left origin; flip Y for top-left UI coordinates.
    return ScanQuad(
        tl: ScanPoint(x: rect.topLeft.x, y: 1 - rect.topLeft.y),
        tr: ScanPoint(x: rect.topRight.x, y: 1 - rect.topRight.y),
        br: ScanPoint(x: rect.bottomRight.x, y: 1 - rect.bottomRight.y),
        bl: ScanPoint(x: rect.bottomLeft.x, y: 1 - rect.bottomLeft.y)
    )
}

private func uiImageToArgb(_ image: UIImage, maxSide: Int?) -> ([UInt32], Int, Int)? {
    let origW = Int(image.size.width * image.scale)
    let origH = Int(image.size.height * image.scale)
    guard origW > 0, origH > 0 else { return nil }
    var w = origW
    var h = origH
    if let maxSide, max(w, h) > maxSide {
        let s = Double(maxSide) / Double(max(w, h))
        w = max(1, Int((Double(w) * s).rounded()))
        h = max(1, Int((Double(h) * s).rounded()))
    }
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
    UIGraphicsPushContext(ctx)
    image.draw(in: CGRect(x: 0, y: 0, width: w, height: h))
    UIGraphicsPopContext()

    var argb = [UInt32](repeating: 0, count: w * h)
    for i in 0..<(w * h) {
        let r = UInt32(rgba[i * 4])
        let g = UInt32(rgba[i * 4 + 1])
        let b = UInt32(rgba[i * 4 + 2])
        argb[i] = (0xFF << 24) | (r << 16) | (g << 8) | b
    }
    return (argb, w, h)
}

private func argbToUIImage(_ pixels: [UInt32], width: Int, height: Int) -> UIImage? {
    var rgba = [UInt8](repeating: 0, count: width * height * 4)
    for i in 0..<(width * height) {
        let p = pixels[i]
        rgba[i * 4] = UInt8((p >> 16) & 255)
        rgba[i * 4 + 1] = UInt8((p >> 8) & 255)
        rgba[i * 4 + 2] = UInt8(p & 255)
        rgba[i * 4 + 3] = 255
    }
    guard let provider = CGDataProvider(data: Data(rgba) as CFData),
          let cg = CGImage(
            width: width,
            height: height,
            bitsPerComponent: 8,
            bitsPerPixel: 32,
            bytesPerRow: width * 4,
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.noneSkipLast.rawValue),
            provider: provider,
            decode: nil,
            shouldInterpolate: true,
            intent: .defaultIntent
          ) else { return nil }
    return UIImage(cgImage: cg)
}

private func warpUIImage(_ image: UIImage, quad: ScanQuad) -> UIImage {
    guard let (argb, w, h) = uiImageToArgb(image, maxSide: nil) else { return image }
    let warped = ScanEngine.warpPerspective(argb, width: w, height: h, quad: quad)
    return argbToUIImage(warped.pixels, width: warped.width, height: warped.height) ?? image
}

private func renderScanUIImage(_ image: UIImage, turns: Int, mode: ScanMode, maxSide: Int?) -> UIImage? {
    guard let (argb, w, h) = uiImageToArgb(image, maxSide: maxSide) else { return nil }
    let rotated = ScanEngine.rotateArgb(argb, width: w, height: h, turns: turns)
    let cleaned = ScanEngine.applyScanMode(rotated.pixels, width: rotated.width, height: rotated.height, mode: mode)
    return argbToUIImage(cleaned, width: rotated.width, height: rotated.height)
}
