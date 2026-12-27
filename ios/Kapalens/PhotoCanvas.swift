import SwiftUI

struct PhotoStage: View {
    @EnvironmentObject var model: EditorModel
    @Binding var compare: Bool
    var cropShape: Float?
    var maskKind: MaskKind
    @Binding var selectedMask: Int
    @Binding var selectedText: Int

    @State private var dragStart: CGPoint?
    @State private var lastPoint: CGPoint?
    @State private var holdTask: Task<Void, Never>?
    @State private var mode: StageMode = .none
    @State private var stroke: [Pt] = []
    @State private var draftMask: Mask?
    @State private var cropCorner: (Bool, Bool)?
    @State private var moved = false

    var body: some View {
        GeometryReader { geo in
            let frame = model.previewFrame
            let aspect = frame.map { CGFloat($0.width) / CGFloat(max($0.height, 1)) } ?? 1
            let width = min(geo.size.width, geo.size.height * aspect)
            let height = width / max(aspect, 0.01)
            ZStack {
                Palette.ink
                if let frame {
                    ZStack {
                        Image(uiImage: frame.image)
                            .resizable()
                            .interpolation(.high)
                            .frame(width: width, height: height)
                        if model.clipping && !compare {
                            Image(uiImage: PhotoRenderer.clipOverlay(Histogram.read(frame.pixels, width: frame.width, height: frame.height)))
                                .resizable()
                                .interpolation(.none)
                                .frame(width: width, height: height)
                                .allowsHitTesting(false)
                        }
                        overlay(size: CGSize(width: width, height: height))
                            .frame(width: width, height: height)
                            .allowsHitTesting(false)
                        Color.clear
                            .frame(width: width, height: height)
                            .contentShape(Rectangle())
                            .gesture(drag(in: CGSize(width: width, height: height)))
                            .accessibilityLabel(compare ? "Original photo" : "Your edited photo")
                            .accessibilityHint(model.docs.count > 1 ? "Hold to compare. Swipe to change photo." : "Hold to compare.")
                        if model.histogram {
                            HistogramStrip(pixels: frame.pixels, width: frame.width, height: frame.height)
                                .frame(width: min(96, width * 0.34), height: 56)
                                .padding(8)
                                .frame(width: width, height: height, alignment: model.tool == "Crop" ? .top : .topTrailing)
                                .allowsHitTesting(false)
                                .accessibilityLabel("Histogram")
                        }
                        if !model.fullscreen {
                            Button {
                                model.fullscreen = true
                            } label: {
                                KapalensIcon.fullscreen
                                    .foregroundStyle(Palette.chalk)
                                    .frame(width: 20, height: 20)
                                    .frame(width: 44, height: 44)
                                    .background(Color.black.opacity(0.7))
                                    .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                            }
                            .accessibilityLabel("Full screen")
                            .frame(width: width, height: height, alignment: .bottom)
                            .padding(.bottom, 8)
                        }
                    }
                    .frame(width: width, height: height)
                }
                if model.fullscreen {
                    Button {
                        model.fullscreen = false
                    } label: {
                        Image(systemName: "xmark")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(Palette.chalk)
                            .frame(width: 44, height: 44)
                            .background(Color.black.opacity(0.7))
                            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                    }
                    .accessibilityLabel("Exit full screen")
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .padding(12)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
    }

    @ViewBuilder private func overlay(size: CGSize) -> some View {
        Canvas { context, canvas in
            guard let doc = model.current, !compare else { return }
            if model.tool == "Crop" {
                let crop = doc.framing.crop
                let rect = CGRect(
                    x: CGFloat(crop.left) * canvas.width,
                    y: CGFloat(crop.top) * canvas.height,
                    width: CGFloat(crop.width) * canvas.width,
                    height: CGFloat(crop.height) * canvas.height
                )
                var dim = Path(CGRect(origin: .zero, size: canvas))
                dim.addRect(rect)
                context.fill(dim, with: .color(.black.opacity(0.45)), style: FillStyle(eoFill: true))
                context.stroke(Path(rect), with: .color(Palette.safelight), lineWidth: 2)
                let handle: CGFloat = 18
                for point in [
                    CGPoint(x: rect.minX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.minY),
                    CGPoint(x: rect.minX, y: rect.maxY), CGPoint(x: rect.maxX, y: rect.maxY),
                ] {
                    context.stroke(Path { path in
                        path.move(to: CGPoint(x: point.x, y: point.y))
                        path.addLine(to: CGPoint(x: point.x + (point.x == rect.minX ? handle : -handle), y: point.y))
                        path.move(to: CGPoint(x: point.x, y: point.y))
                        path.addLine(to: CGPoint(x: point.x, y: point.y + (point.y == rect.minY ? handle : -handle)))
                    }, with: .color(Palette.safelight), lineWidth: 3)
                }
            }
            if model.tool == "Local" {
                let crop = doc.framing.crop
                for (i, mask) in doc.masks.enumerated() {
                    let shown = inPicture(mask, cropLeft: crop.left, cropTop: crop.top, cropWidth: crop.width, cropHeight: crop.height)
                    drawMask(shown, selected: i == selectedMask, context: &context, size: canvas)
                }
                if let draftMask {
                    let shown = inPicture(draftMask, cropLeft: crop.left, cropTop: crop.top, cropWidth: crop.width, cropHeight: crop.height)
                    drawMask(shown, selected: true, context: &context, size: canvas)
                }
            }
            if model.tool == "Text", doc.texts.indices.contains(selectedText) {
                let t = doc.texts[selectedText]
                let em = max(CGFloat(t.size) * canvas.width, 1)
                let box = CGRect(x: CGFloat(t.x) * canvas.width - em * 1.6, y: CGFloat(t.y) * canvas.height - em * 0.7, width: em * 3.2, height: em * 1.4)
                context.stroke(Path(box), with: .color(Palette.safelight), lineWidth: 1.5)
            }
        }
    }

    private func drawMask(_ mask: Mask, selected: Bool, context: inout GraphicsContext, size: CGSize) {
        let rect = CGRect(
            x: CGFloat(mask.left) * size.width,
            y: CGFloat(mask.top) * size.height,
            width: CGFloat(mask.width) * size.width,
            height: CGFloat(mask.height) * size.height
        )
        let color = selected ? Palette.safelight : Palette.chalk.opacity(0.8)
        switch mask.kind {
        case .oval:
            context.stroke(Path(ellipseIn: rect), with: .color(color), lineWidth: selected ? 2 : 1)
        case .rect:
            context.stroke(Path(rect), with: .color(color), lineWidth: selected ? 2 : 1)
        case .free:
            var path = Path()
            for (i, p) in mask.points.enumerated() {
                let point = CGPoint(x: CGFloat(p.x) * size.width, y: CGFloat(p.y) * size.height)
                if i == 0 { path.move(to: point) } else { path.addLine(to: point) }
            }
            path.closeSubpath()
            context.stroke(path, with: .color(color), lineWidth: selected ? 2 : 1)
        }
        if selected {
            let arm: CGFloat = 14
            for (x, sx) in [(rect.minX, 1.0), (rect.maxX, -1.0)] {
                for (y, sy) in [(rect.minY, 1.0), (rect.maxY, -1.0)] {
                    context.stroke(Path { path in
                        path.move(to: CGPoint(x: x, y: y))
                        path.addLine(to: CGPoint(x: x + sx * arm, y: y))
                        path.move(to: CGPoint(x: x, y: y))
                        path.addLine(to: CGPoint(x: x, y: y + sy * arm))
                    }, with: .color(Palette.safelight), lineWidth: 3)
                }
            }
        }
    }

    private func drag(in size: CGSize) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { value in
                let point = value.location
                if dragStart == nil {
                    begin(at: point, size: size)
                }
                guard let start = dragStart else { return }
                let dist = hypot(point.x - start.x, point.y - start.y)
                if dist > 8 {
                    holdTask?.cancel()
                    if compare { compare = false }
                    if !moved {
                        moved = true
                        if mode == .crop || mode == .maskMove || mode == .maskResize || mode == .maskDraw || mode == .textMove {
                            model.checkpoint()
                        }
                    }
                }
                guard moved, !compare else { return }
                change(to: point, size: size)
                lastPoint = point
            }
            .onEnded { value in
                holdTask?.cancel()
                let wasCompare = compare
                compare = false
                defer {
                    dragStart = nil
                    lastPoint = nil
                    mode = .none
                    moved = false
                    stroke = []
                    draftMask = nil
                    cropCorner = nil
                }
                if wasCompare { return }
                if mode == .swipe, let start = dragStart {
                    let dx = value.location.x - start.x
                    if abs(dx) > 48 {
                        model.index = min(model.docs.count - 1, max(0, model.index + (dx < 0 ? 1 : -1)))
                        model.refreshRecommendations()
                    }
                    return
                }
                if mode == .maskDraw {
                    commitMask()
                    return
                }
                if moved { model.persist() }
            }
    }

    private func begin(at point: CGPoint, size: CGSize) {
        dragStart = point
        lastPoint = point
        moved = false
        compare = false
        holdTask?.cancel()
        holdTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 250_000_000)
            if !Task.isCancelled, !moved { compare = true }
        }
        let u = Float(point.x / max(size.width, 1))
        let v = Float(point.y / max(size.height, 1))
        guard let doc = model.current else { mode = .swipe; return }
        if model.tool == "Crop" {
            mode = .crop
            cropCorner = nearestCropCorner(doc.framing.crop, u: u, v: v)
            return
        }
        if model.tool == "Local" {
            let crop = doc.framing.crop
            let tu = crop.left + u * crop.width
            let tv = crop.top + v * crop.height
            if doc.masks.indices.contains(selectedMask) {
                let mask = doc.masks[selectedMask]
                if let corner = nearestMaskCorner(mask, u: tu, v: tv) {
                    mode = .maskResize
                    cropCorner = corner
                    return
                }
                if hitMask(mask, tu, tv, slack: 0) {
                    mode = .maskMove
                    return
                }
            }
            if let hit = doc.masks.lastIndex(where: { hitMask($0, tu, tv, slack: 0.03) }) {
                selectedMask = hit
                mode = .maskMove
                return
            }
            mode = .maskDraw
            stroke = [Pt(x: tu, y: tv)]
            return
        }
        if model.tool == "Text" {
            if let hit = doc.texts.lastIndex(where: { hypot($0.x - u, $0.y - v) < 0.08 }) {
                selectedText = hit
                mode = .textMove
                return
            }
            mode = .none
            return
        }
        mode = .swipe
    }

    private func change(to point: CGPoint, size: CGSize) {
        let u = Float(min(1, max(0, point.x / max(size.width, 1))))
        let v = Float(min(1, max(0, point.y / max(size.height, 1))))
        guard model.docs.indices.contains(model.index) else { return }
        switch mode {
        case .crop:
            model.updateCurrent({ doc in
                if let corner = cropCorner {
                    doc.framing.crop = resizedCrop(doc.framing.crop, onLeft: corner.0, onTop: corner.1, x: u, y: v, shape: cropShape)
                } else if let last = lastPoint {
                    let dx = Float((point.x - last.x) / max(size.width, 1))
                    let dy = Float((point.y - last.y) / max(size.height, 1))
                    doc.framing.crop = movedCrop(doc.framing.crop, dx: dx, dy: dy)
                }
            }, persistNow: false)
        case .maskMove:
            guard let last = lastPoint, model.docs[model.index].masks.indices.contains(selectedMask) else { return }
            let crop = model.docs[model.index].framing.crop
            let dx = Float((point.x - last.x) / max(size.width, 1)) * crop.width
            let dy = Float((point.y - last.y) / max(size.height, 1)) * crop.height
            model.updateCurrent({ doc in
                doc.masks[selectedMask] = movedMask(doc.masks[selectedMask], dx: dx, dy: dy)
            }, persistNow: false)
        case .maskResize:
            guard let corner = cropCorner, model.docs[model.index].masks.indices.contains(selectedMask) else { return }
            let crop = model.docs[model.index].framing.crop
            let tu = crop.left + u * crop.width
            let tv = crop.top + v * crop.height
            model.updateCurrent({ doc in
                doc.masks[selectedMask] = resizedMask(doc.masks[selectedMask], onLeft: corner.0, onTop: corner.1, x: tu, y: tv)
            }, persistNow: false)
        case .maskDraw:
            let crop = model.docs[model.index].framing.crop
            let tu = crop.left + u * crop.width
            let tv = crop.top + v * crop.height
            if maskKind == .free {
                stroke.append(Pt(x: tu, y: tv))
                draftMask = drawnFree(id: 0, path: stroke) ?? Mask(id: 0, kind: .free, left: tu, top: tv, right: tu, bottom: tv, points: stroke)
            } else if let start = dragStart {
                let su = crop.left + Float(start.x / max(size.width, 1)) * crop.width
                let sv = crop.top + Float(start.y / max(size.height, 1)) * crop.height
                draftMask = drawnMask(id: 0, kind: maskKind, x0: su, y0: sv, x1: tu, y1: tv)
                    ?? Mask(id: 0, kind: maskKind, left: min(su, tu), top: min(sv, tv), right: max(su, tu), bottom: max(sv, tv))
            }
        case .textMove:
            guard model.docs[model.index].texts.indices.contains(selectedText) else { return }
            model.updateCurrent({ doc in
                doc.texts[selectedText].x = u
                doc.texts[selectedText].y = v
            }, persistNow: false)
        default:
            break
        }
    }

    private func commitMask() {
        guard model.docs.indices.contains(model.index) else { return }
        if model.docs[model.index].masks.count >= maskLimit {
            model.showToast("This photo already has 8 masks.")
            return
        }
        let mask: Mask?
        if maskKind == .free {
            mask = drawnFree(id: model.freshId(), path: stroke)
        } else if let draftMask {
            mask = drawnMask(id: model.freshId(), kind: maskKind, x0: draftMask.left, y0: draftMask.top, x1: draftMask.right, y1: draftMask.bottom)
        } else {
            mask = nil
        }
        guard let mask else { return }
        model.updateCurrent { $0.masks.append(mask) }
        selectedMask = model.docs[model.index].masks.count - 1
    }

    private func nearestCropCorner(_ crop: Crop, u: Float, v: Float) -> (Bool, Bool)? {
        let corners: [(Bool, Bool, Float, Float)] = [
            (true, true, crop.left, crop.top), (false, true, crop.right, crop.top),
            (true, false, crop.left, crop.bottom), (false, false, crop.right, crop.bottom),
        ]
        let best = corners.min { hypot($0.2 - u, $0.3 - v) < hypot($1.2 - u, $1.3 - v) }
        guard let best, hypot(best.2 - u, best.3 - v) < 0.08 else { return nil }
        return (best.0, best.1)
    }

    private func nearestMaskCorner(_ mask: Mask, u: Float, v: Float) -> (Bool, Bool)? {
        nearestCropCorner(Crop(left: mask.left, top: mask.top, right: mask.right, bottom: mask.bottom), u: u, v: v)
    }
}

private enum StageMode {
    case none, swipe, crop, maskDraw, maskMove, maskResize, textMove
}
