import PhotosUI
import SwiftUI
import UIKit

struct EditorView: View {
    @EnvironmentObject var model: EditorModel
    @State private var compare = false
    @State private var selectedMask = 0
    @State private var selectedText = 0
    @State private var maskKind: MaskKind = .oval
    @State private var hslBand = 0
    @State private var curveChannel = 0
    @State private var chosenAdj: Adj = .exposure
    @State private var localAdj: Adj = .exposure
    @State private var cropRatio: CropRatio = .free
    @State private var overlayItem: PhotosPickerItem?
    @State private var addItems: [PhotosPickerItem] = []
    @State private var showAdd = false
    @State private var showOverlay = false
    @State private var shareImage: ShareItem?
    @State private var showSettings = false
    let tools = ["Filters", "Adjust", "Local", "Crop", "Effects", "Text", "HSL", "Curves", "Double exposure"]

    var body: some View {
        GeometryReader { geo in
            let wide = geo.size.width > geo.size.height * 1.15 && geo.size.width > 560
            Group {
                if model.fullscreen {
                    PhotoStage(compare: $compare, cropShape: cropRatio.shape(aspect: model.current?.frameAspect ?? 1), maskKind: maskKind, selectedMask: $selectedMask, selectedText: $selectedText)
                        .ignoresSafeArea()
                } else if wide {
                    VStack(spacing: 0) {
                        topBar
                        HStack(spacing: 0) {
                            VStack(spacing: 0) {
                                stage
                                film
                            }
                            toolsColumn.frame(width: 360)
                        }
                    }
                } else {
                    VStack(spacing: 0) {
                        topBar
                        stage
                        film
                        toolsColumn
                    }
                }
            }
        }
        .background(Palette.bench)
        .onAppear { refresh() }
        .onChange(of: previewKey) { _, _ in refresh() }
        .onChange(of: model.tool) { _, tool in
            if tool == "Local", let masks = model.current?.masks, !masks.isEmpty {
                selectedMask = min(selectedMask, masks.count - 1)
            }
            if tool == "Text", let texts = model.current?.texts, !texts.isEmpty {
                selectedText = min(selectedText, texts.count - 1)
            }
        }
        .onChange(of: model.index) { _, _ in
            selectedMask = 0
            selectedText = 0
            model.refreshRecommendations()
        }
        .photosPicker(isPresented: $showAdd, selection: $addItems, maxSelectionCount: max(1, batchLimit - model.docs.count), matching: .images)
        .photosPicker(isPresented: $showOverlay, selection: $overlayItem, matching: .images)
        .onChange(of: addItems) { _, items in
            Task { await addPhotos(items) }
        }
        .onChange(of: overlayItem) { _, item in
            Task { await loadOverlay(item) }
        }
        .sheet(isPresented: $showSettings) { SettingsSheet() }
        .sheet(item: $shareImage) { item in
            ShareSheet(image: item.image)
        }
        .persistentSystemOverlays(model.fullscreen ? .hidden : .automatic)
    }

    private var previewKey: String {
        "\(model.index)|\(compare)|\(model.tool)|\(String(describing: model.docs))"
    }

    private func refresh() {
        model.refreshPreview(compare: compare, cropTool: model.tool == "Crop")
    }

    private var topBar: some View {
        HStack(spacing: 2) {
            iconButton("chevron.left", "Back") { model.leaveEditor() }
            Spacer(minLength: 4)
            textButton("Undo", enabled: model.canUndo) { model.undoEdit() }
            textButton("Redo", enabled: model.canRedo) { model.redoEdit() }
            iconButton("gearshape", "Settings") { showSettings = true }
            iconButton("square.and.arrow.up", "Share") {
                if let image = model.preview(maxSide: 0) { shareImage = ShareItem(image: image) }
            }
            Button { model.saveCurrent() } label: {
                HStack(spacing: 6) {
                    KapalensIcon.save.frame(width: 16, height: 16)
                    Text(model.docs.count > 1 ? "Save \(model.docs.count)" : "Save")
                        .font(.subheadline.weight(.bold))
                        .lineLimit(1)
                }
                .foregroundStyle(Palette.bench)
                .padding(.horizontal, 10)
                .frame(minHeight: 36)
                .background(Palette.safelight)
                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            }
            .buttonStyle(.plain)
            .fixedSize()
        }
        .padding(.horizontal, 6)
        .frame(height: 52)
        .background(Palette.tray)
    }

    private var stage: some View {
        PhotoStage(
            compare: $compare,
            cropShape: cropRatio.shape(aspect: model.current?.frameAspect ?? 1),
            maskKind: maskKind,
            selectedMask: $selectedMask,
            selectedText: $selectedText
        )
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var film: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                if model.docs.count < batchLimit {
                    Button { showAdd = true } label: {
                        Image(systemName: "plus")
                            .foregroundStyle(Palette.safelight)
                            .frame(width: 56, height: 56)
                            .overlay(RoundedRectangle(cornerRadius: 4).stroke(Palette.edge))
                    }
                    .accessibilityLabel("Add photos")
                }
                ForEach(Array(model.docs.enumerated()), id: \.offset) { i, doc in
                    Button { model.index = i } label: {
                        if let id = doc.photo, let photo = model.photos[id] {
                            GradedThumb(photo: photo, doc: doc, side: 120)
                                .frame(width: 56, height: 56)
                                .clipped()
                                .overlay(RoundedRectangle(cornerRadius: 4).stroke(i == model.index ? Palette.safelight : Palette.edge, lineWidth: i == model.index ? 2 : 1))
                        }
                    }
                    .accessibilityLabel("Photo \(i + 1)")
                    .accessibilityAddTraits(i == model.index ? .isSelected : [])
                }
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
        }
        .background(Palette.tray)
    }

    private var toolsColumn: some View {
        VStack(spacing: 0) {
            panel
                .frame(maxWidth: .infinity)
                .frame(height: 212)
                .background(Palette.tray)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 2) {
                    ForEach(tools, id: \.self) { name in
                        Button(name) { model.tool = name }
                            .font(.subheadline.weight(model.tool == name ? .bold : .medium))
                            .foregroundStyle(model.tool == name ? Palette.safelight : Palette.dim)
                            .padding(.horizontal, 12)
                            .frame(minHeight: 48)
                    }
                }
                .padding(.horizontal, 4)
            }
            .background(Palette.bench)
        }
    }

    @ViewBuilder private var panel: some View {
        if model.docs.indices.contains(model.index) {
            switch model.tool {
            case "Filters": filtersPanel
            case "Adjust": adjustPanel
            case "Local": localPanel
            case "Crop": cropPanel
            case "Effects": effectsPanel
            case "Text": textPanel
            case "HSL": hslPanel
            case "Curves": curvesPanel
            default: blendPanel
            }
        }
    }

    private var filtersPanel: some View {
        VStack(alignment: .leading, spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(filters) { filter in
                        Chip(label: filter.label, on: model.docs[model.index].look.filter == filter.id, mark: model.recommended.contains(filter.id)) {
                            model.checkpoint()
                            model.applyLook { $0.filter = filter.id; $0.strength = 1 }
                        }
                    }
                }
                .padding(.horizontal, 12)
            }
            if model.docs[model.index].look.filter != "none" {
                Dial(label: "Strength", value: model.docs[model.index].look.strength, range: 0...1) { v in
                    model.applyLook({ $0.strength = v }, persistNow: false)
                }
                .padding(.horizontal, 12)
            } else {
                hint("Touch and hold the photo to see the original.")
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 10)
    }

    private var adjustPanel: some View {
        VStack(spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Adj.allCases, id: \.self) { adj in
                        Chip(label: adj.label, on: chosenAdj == adj, mark: model.docs[model.index].look.adjust[adj] != 0) {
                            chosenAdj = adj
                        }
                    }
                }
                .padding(.horizontal, 12)
            }
            Dial(label: chosenAdj.label, value: model.docs[model.index].look.adjust[chosenAdj], range: chosenAdj.signed ? -1...1 : 0...1, signed: chosenAdj.signed) { v in
                model.applyLook({ $0.adjust[chosenAdj] = v }, persistNow: false)
            }
            .padding(.horizontal, 12)
            HStack {
                Button("Auto") { model.auto() }
                Button("Reset all") {
                    model.checkpoint()
                    model.applyLook { $0.adjust = Adjust() }
                }
                if model.docs.count > 1 {
                    Button(model.isolate ? "This photo" : "Whole batch") { model.isolate.toggle() }
                }
            }
            .font(.subheadline.weight(.medium))
            .foregroundStyle(Palette.safelight)
            Spacer(minLength: 0)
        }
        .padding(.vertical, 10)
    }

    private var localPanel: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 8) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(MaskKind.allCases, id: \.self) { kind in
                            Chip(label: kind.label, on: maskKind == kind) { maskKind = kind }
                        }
                        ForEach(Array(model.docs[model.index].masks.enumerated()), id: \.offset) { i, mask in
                            Chip(label: "\(i + 1)", on: selectedMask == i, mark: hasLocalGrade(mask)) { selectedMask = i }
                        }
                        if model.docs[model.index].masks.indices.contains(selectedMask) {
                            Chip(label: "Invert", on: model.docs[model.index].masks[selectedMask].invert) {
                                model.checkpoint()
                                model.updateCurrent { $0.masks[selectedMask].invert.toggle() }
                            }
                            Button("Delete") {
                                model.checkpoint()
                                model.updateCurrent { $0.masks.remove(at: selectedMask) }
                                selectedMask = max(0, selectedMask - 1)
                            }
                            .foregroundStyle(Palette.safelight)
                        }
                    }
                    .padding(.horizontal, 12)
                }
                if model.docs[model.index].masks.indices.contains(selectedMask) {
                    Dial(label: "Feather", value: model.docs[model.index].masks[selectedMask].feather, range: 0...1) { v in
                        model.updateCurrent({ $0.masks[selectedMask].feather = v }, persistNow: false)
                    }
                    .padding(.horizontal, 12)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(filters) { filter in
                                Chip(label: filter.label, on: model.docs[model.index].masks[selectedMask].look.filter == filter.id) {
                                    model.checkpoint()
                                    model.updateCurrent { $0.masks[selectedMask].look.filter = filter.id; $0.masks[selectedMask].look.strength = 1 }
                                }
                            }
                        }
                        .padding(.horizontal, 12)
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(Adj.allCases.filter { [.exposure, .contrast, .highlights, .shadows, .warmth, .tint, .saturation, .fade].contains($0) }, id: \.self) { adj in
                                Chip(label: adj.label, on: localAdj == adj, mark: model.docs[model.index].masks[selectedMask].look.adjust[adj] != 0) {
                                    localAdj = adj
                                }
                            }
                        }
                        .padding(.horizontal, 12)
                    }
                    Dial(label: localAdj.label, value: model.docs[model.index].masks[selectedMask].look.adjust[localAdj], range: localAdj.signed ? -1...1 : 0...1, signed: localAdj.signed) { v in
                        model.updateCurrent({ $0.masks[selectedMask].look.adjust[localAdj] = v }, persistNow: false)
                    }
                    .padding(.horizontal, 12)
                } else {
                    hint(model.docs[model.index].masks.isEmpty ? "Drag on the photo to draw a shape." : "Tap a shape on the photo to change it.")
                }
            }
            .padding(.vertical, 10)
        }
    }

    private var cropPanel: some View {
        VStack(spacing: 10) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(CropRatio.allCases) { ratio in
                        Chip(label: ratio.label, on: cropRatio == ratio) {
                            cropRatio = ratio
                            if let shape = ratio.shape(aspect: model.docs[model.index].frameAspect) {
                                model.checkpoint()
                                model.updateCurrent { $0.framing.crop = centredCrop(shape) }
                            }
                        }
                    }
                }
                .padding(.horizontal, 12)
            }
            HStack(spacing: 16) {
                Button("Rotate") {
                    cropRatio = .free
                    model.checkpoint()
                    model.updateCurrent { $0 = withFraming($0, turned($0.framing)) }
                }
                Button("Flip across") {
                    model.checkpoint()
                    model.updateCurrent { $0 = withFraming($0, flippedAcross($0.framing)) }
                }
                Button("Flip down") {
                    model.checkpoint()
                    model.updateCurrent { $0 = withFraming($0, flippedDown($0.framing)) }
                }
                Button("Reset") {
                    cropRatio = .free
                    model.checkpoint()
                    model.updateCurrent { $0 = withFraming($0, Framing()) }
                }
            }
            .font(.subheadline.weight(.medium))
            .foregroundStyle(Palette.chalk)
            hint("Drag the corners to crop. Drag inside to move the frame.")
            Spacer(minLength: 0)
        }
        .padding(.vertical, 10)
    }

    private var effectsPanel: some View {
        VStack(spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Effect.allCases, id: \.self) { effect in
                        Chip(label: effect.label, on: model.docs[model.index].look.effect == effect) {
                            model.checkpoint()
                            model.applyLook { $0.effect = effect }
                        }
                    }
                }
                .padding(.horizontal, 12)
            }
            if model.docs[model.index].look.effect != .none {
                Dial(label: "Amount", value: model.docs[model.index].look.effectAmount, range: 0...1) { v in
                    model.applyLook({ $0.effectAmount = v }, persistNow: false)
                }
                .padding(.horizontal, 12)
            } else {
                hint("Choose an effect, then set how strong it is.")
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 10)
    }

    private var textPanel: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Button("Add text") {
                    model.checkpoint()
                    model.updateCurrent { $0.texts.append(TextItem(id: model.freshId(), text: "Kapalens")) }
                    selectedText = max(model.docs[model.index].texts.count - 1, 0)
                }
                if model.docs[model.index].texts.indices.contains(selectedText) {
                    Button("Delete") {
                        model.checkpoint()
                        model.updateCurrent { $0.texts.remove(at: selectedText) }
                        selectedText = max(0, selectedText - 1)
                    }
                }
            }
            .font(.subheadline.weight(.medium))
            .foregroundStyle(Palette.safelight)
            .padding(.horizontal, 12)
            if model.docs[model.index].texts.indices.contains(selectedText) {
                TextField("Your words", text: Binding(
                    get: { model.docs[model.index].texts[selectedText].text },
                    set: { value in model.updateCurrent({ $0.texts[selectedText].text = String(value.prefix(200)) }, persistNow: false) }
                ))
                .textFieldStyle(.roundedBorder)
                .padding(.horizontal, 12)
                .onSubmit { model.persist() }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(TextFont.allCases, id: \.self) { font in
                            Chip(label: font.label, on: model.docs[model.index].texts[selectedText].font == font) {
                                model.checkpoint()
                                model.updateCurrent { $0.texts[selectedText].font = font }
                            }
                        }
                        ForEach(TextFinish.allCases, id: \.self) { finish in
                            Chip(label: finish.label, on: model.docs[model.index].texts[selectedText].finish == finish) {
                                model.checkpoint()
                                model.updateCurrent { $0.texts[selectedText].finish = finish }
                            }
                        }
                    }
                    .padding(.horizontal, 12)
                }
                Dial(label: "Size", value: model.docs[model.index].texts[selectedText].size, range: 0.03...0.3) { v in
                    model.updateCurrent({ $0.texts[selectedText].size = v }, persistNow: false)
                }
                .padding(.horizontal, 12)
            } else {
                hint("Add words, then drag them into place.")
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 10)
    }

    private var hslPanel: some View {
        VStack(spacing: 8) {
            HStack(spacing: 0) {
                ForEach(Array(Band.allCases.enumerated()), id: \.offset) { i, band in
                    Button { hslBand = i } label: {
                        Circle()
                            .fill(bandColor(band))
                            .frame(width: 22, height: 22)
                            .overlay(Circle().stroke(hslBand == i ? Palette.chalk : Color.clear, lineWidth: 2).padding(-4))
                            .frame(maxWidth: .infinity, minHeight: 40)
                    }
                    .accessibilityLabel(band.label)
                    .accessibilityAddTraits(hslBand == i ? .isSelected : [])
                }
            }
            .padding(.horizontal, 8)
            Dial(label: "Hue", value: model.docs[model.index].look.hsl[hslBand].hue, range: -1...1, signed: true) { v in
                model.updateCurrent({ $0.look.hsl[hslBand].hue = v }, persistNow: false)
            }
            .padding(.horizontal, 12)
            Dial(label: "Saturation", value: model.docs[model.index].look.hsl[hslBand].sat, range: -1...1, signed: true) { v in
                model.updateCurrent({ $0.look.hsl[hslBand].sat = v }, persistNow: false)
            }
            .padding(.horizontal, 12)
            Dial(label: "Luminance", value: model.docs[model.index].look.hsl[hslBand].lum, range: -1...1, signed: true) { v in
                model.updateCurrent({ $0.look.hsl[hslBand].lum = v }, persistNow: false)
            }
            .padding(.horizontal, 12)
        }
        .padding(.vertical, 8)
    }

    private var curvesPanel: some View {
        HStack(alignment: .center, spacing: 12) {
            CurvePad(channel: curveChannel)
                .frame(width: 168, height: 168)
            VStack(alignment: .leading, spacing: 4) {
                ForEach(Array(Channel.allCases.enumerated()), id: \.offset) { i, channel in
                    Button(channel.label) { curveChannel = i }
                        .font(.subheadline.weight(curveChannel == i ? .bold : .regular))
                        .foregroundStyle(curveChannel == i ? Palette.safelight : Palette.chalk)
                        .frame(minHeight: 32, alignment: .leading)
                }
                Button("Reset") {
                    model.checkpoint()
                    model.updateCurrent { $0.look.curves[curveChannel] = straight }
                }
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Palette.safelight)
            }
            Spacer(minLength: 0)
        }
        .padding(12)
    }

    private var blendPanel: some View {
        VStack(alignment: .leading, spacing: 8) {
            if model.docs[model.index].overlay == nil {
                hint("Lay a second photo over this one.")
                Button("Choose second photo") { showOverlay = true }
                    .buttonStyle(PrimaryButton())
                    .padding(.horizontal, 12)
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Blend.allCases, id: \.self) { blend in
                            Chip(label: blend.label, on: model.docs[model.index].look.blend == blend) {
                                model.checkpoint()
                                model.applyLook { $0.blend = blend }
                            }
                        }
                    }
                    .padding(.horizontal, 12)
                }
                Dial(label: "Amount", value: model.docs[model.index].look.blendAmount, range: 0...1) { v in
                    model.applyLook({ $0.blendAmount = v }, persistNow: false)
                }
                .padding(.horizontal, 12)
                HStack {
                    Button("Change photo") { showOverlay = true }
                    Button("Remove") { model.clearOverlay() }
                }
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Palette.safelight)
                .padding(.horizontal, 12)
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 10)
    }

    private func hint(_ text: String) -> some View {
        Text(text)
            .font(.subheadline)
            .foregroundStyle(Palette.dim)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 12)
    }

    private func iconButton(_ system: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: system)
                .font(.body.weight(.semibold))
                .foregroundStyle(Palette.chalk)
                .frame(width: 36, height: 36)
        }
        .accessibilityLabel(label)
    }

    private func textButton(_ title: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(title, action: action)
            .font(.subheadline.weight(.medium))
            .foregroundStyle(enabled ? Palette.chalk : Palette.dim.opacity(0.5))
            .disabled(!enabled)
            .frame(minHeight: 40)
            .padding(.horizontal, 4)
    }

    private func bandColor(_ band: Band) -> Color {
        Color(hue: Double(band.hue) / 360, saturation: 0.72, brightness: 0.78)
    }

    private func addPhotos(_ items: [PhotosPickerItem]) async {
        var images: [UIImage] = []
        for item in items {
            if let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) {
                images.append(image)
            }
        }
        if !images.isEmpty { model.open(images: images, replace: false) }
        addItems = []
    }

    private func loadOverlay(_ item: PhotosPickerItem?) async {
        guard let item, let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) else { return }
        model.setOverlay(image)
        overlayItem = nil
    }
}

private extension Array {
    subscript(safe index: Int) -> Element? { indices.contains(index) ? self[index] : nil }
}

struct CurvePad: View {
    @EnvironmentObject var model: EditorModel
    var channel: Int
    @State private var grabbed: Int?

    var body: some View {
        GeometryReader { geo in
            let points = model.current?.look.curves[safe: channel] ?? straight
            Canvas { context, size in
                for i in 1..<4 {
                    let v = size.width * CGFloat(i) / 4
                    var grid = Path()
                    grid.move(to: CGPoint(x: v, y: 0)); grid.addLine(to: CGPoint(x: v, y: size.height))
                    grid.move(to: CGPoint(x: 0, y: v)); grid.addLine(to: CGPoint(x: size.width, y: v))
                    context.stroke(grid, with: .color(Palette.tray), lineWidth: 1)
                }
                var path = Path()
                for (i, p) in points.enumerated() {
                    let point = CGPoint(x: CGFloat(p.x) * size.width, y: (1 - CGFloat(p.y)) * size.height)
                    if i == 0 { path.move(to: point) } else { path.addLine(to: point) }
                }
                context.stroke(path, with: .color(Palette.safelight), lineWidth: 2)
                for p in points {
                    let point = CGPoint(x: CGFloat(p.x) * size.width, y: (1 - CGFloat(p.y)) * size.height)
                    context.fill(Path(ellipseIn: CGRect(x: point.x - 5, y: point.y - 5, width: 10, height: 10)), with: .color(Palette.safelight))
                }
            }
            .background(Palette.bench)
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        let x = Float(min(1, max(0, value.location.x / max(geo.size.width, 1))))
                        let y = Float(min(1, max(0, 1 - value.location.y / max(geo.size.height, 1))))
                        var points = model.current?.look.curves[safe: channel] ?? straight
                        if grabbed == nil {
                            model.checkpoint()
                            if let near = points.indices.min(by: { hypot(points[$0].x - x, points[$0].y - y) < hypot(points[$1].x - x, points[$1].y - y) }),
                               hypot(points[near].x - x, points[near].y - y) < 0.12 {
                                grabbed = near
                            } else if points.count < 8 {
                                points.append(Pt(x: x, y: y))
                                points.sort { $0.x < $1.x }
                                grabbed = points.firstIndex(of: Pt(x: x, y: y))
                            }
                        }
                        guard let i = grabbed, points.indices.contains(i) else { return }
                        let end = i == 0 || i == points.count - 1
                        let left = i == 0 ? 0 : points[i - 1].x + 0.02
                        let right = i == points.count - 1 ? 1 : points[i + 1].x - 0.02
                        points[i] = Pt(x: end ? points[i].x : min(max(x, left), right), y: y)
                        model.updateCurrent({ $0.look.curves[channel] = points }, persistNow: false)
                    }
                    .onEnded { _ in
                        grabbed = nil
                        model.persist()
                    }
            )
            .accessibilityLabel("Tone curve")
        }
    }
}

struct HistogramStrip: View {
    var pixels: [UInt32]
    var width: Int
    var height: Int
    var body: some View {
        let reading = Histogram.read(pixels, width: width, height: height)
        Canvas { context, size in
            let peak = CGFloat(max(1, reading.red.max() ?? 1, reading.green.max() ?? 1, reading.blue.max() ?? 1))
            func plot(_ bins: [Int], _ color: Color) {
                var path = Path()
                for i in 0..<256 {
                    let x = CGFloat(i) / 255 * size.width
                    let y = size.height - CGFloat(bins[i]) / peak * size.height
                    if i == 0 { path.move(to: CGPoint(x: x, y: y)) } else { path.addLine(to: CGPoint(x: x, y: y)) }
                }
                context.stroke(path, with: .color(color), lineWidth: 1)
            }
            plot(reading.red, Color(red: 0.88, green: 0.44, blue: 0.44).opacity(0.9))
            plot(reading.green, Color(red: 0.44, green: 0.75, blue: 0.44).opacity(0.9))
            plot(reading.blue, Color(red: 0.44, green: 0.56, blue: 0.88).opacity(0.9))
        }
        .background(.black.opacity(0.55))
    }
}

struct PrivacyView: View {
    @EnvironmentObject var model: EditorModel
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Button {
                    model.screen = model.hasDraft ? .editor : .home
                } label: {
                    Label("Back", systemImage: "chevron.left")
                }
                .foregroundStyle(Palette.chalk)
                Text("Privacy").font(.custom("Palatino", size: 28))
                Text("Kapalens has no account, ads, or analytics. Photos you edit stay on this device. Location is never written into exports.")
                    .foregroundStyle(Palette.dim)
                Text("Superhero cartoon is the only network feature. If you start it, Kapalens may send that one photo over HTTPS to free public cartoon models. If those models are busy, Kapalens draws the look on this device.")
                    .foregroundStyle(Palette.dim)
                Text("Document scanning uses Apple's on-device VisionKit and Vision frameworks. Scanned pages stay on this device until you save or share an export.")
                    .foregroundStyle(Palette.dim)
                Text("Drafts stay in the app until you remove them.")
                    .foregroundStyle(Palette.dim)
            }
            .foregroundStyle(Palette.chalk)
            .padding(20)
        }
        .background(Palette.bench)
    }
}

struct SettingsView: View {
    var body: some View { SettingsSheet() }
}

struct SettingsSheet: View {
    @EnvironmentObject var model: EditorModel
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle("Histogram", isOn: $model.histogram)
                    Text("Show the RGB graph over the photo.").font(.footnote).foregroundStyle(Palette.dim)
                    Toggle("Clipping marks", isOn: $model.clipping)
                    Text("Mark lost shadows in blue and lost highlights in red.").font(.footnote).foregroundStyle(Palette.dim)
                }
                Section {
                    Button("Privacy") {
                        dismiss()
                        model.screen = .privacy
                    }
                    .foregroundStyle(Palette.safelight)
                }
            }
            .scrollContentBackground(.hidden)
            .background(Palette.bench)
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        model.persist()
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .onChange(of: model.histogram) { _, _ in model.persist() }
        .onChange(of: model.clipping) { _, _ in model.persist() }
    }
}

struct CartoonView: View {
    @EnvironmentObject var model: EditorModel
    var body: some View {
        VStack(spacing: 16) {
            Text("Superhero cartoon").font(.custom("Palatino", size: 28)).foregroundStyle(Palette.chalk)
            if let image = model.cartoon {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .accessibilityLabel("Cartoon result")
            }
            HStack(spacing: 10) {
                Button("Discard") {
                    model.cartoon = nil
                    model.screen = .home
                }
                .buttonStyle(QuietButton())
                Button("Save") { model.saveCartoon() }
                    .buttonStyle(PrimaryButton())
            }
        }
        .padding(20)
        .background(Palette.bench)
    }
}

struct ShareItem: Identifiable {
    let id = UUID()
    let image: UIImage
}

struct ShareSheet: UIViewControllerRepresentable {
    var image: UIImage
    func makeUIViewController(context: Context) -> UIActivityViewController {
        let controller = UIActivityViewController(activityItems: [image], applicationActivities: nil)
        controller.popoverPresentationController?.sourceView = controller.view
        return controller
    }
    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
