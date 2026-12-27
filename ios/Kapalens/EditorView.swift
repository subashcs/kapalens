import SwiftUI

struct EditorView: View {
    @EnvironmentObject var model: EditorModel
    @State private var compare = false
    @State private var selectedMask = 0
    @State private var maskKind: MaskKind = .oval
    @State private var hslBand = 0
    let tools = ["Filters", "Adjust", "Local", "Crop", "Effects", "Text", "HSL", "Curves", "Double"]

    var body: some View {
        VStack(spacing: 0) {
            if !model.fullscreen {
                HStack {
                    Button("Home") { model.screen = .home }
                    Button("Undo") { model.undoEdit() }
                    Button("Redo") { model.redoEdit() }
                    Button("Auto") { model.auto() }
                    Spacer()
                    Button("Full") { model.fullscreen = true }
                    Button("Settings") { model.screen = .settings }
                    Button("Save") { model.saveCurrent() }
                        .foregroundStyle(Palette.safelight)
                }
                .padding(10)
                .background(Palette.tray)
                .foregroundStyle(Palette.chalk)
            }
            GeometryReader { geo in
                ZStack {
                    Palette.bench
                    if let image = model.preview(original: compare, maxSide: Int(max(geo.size.width, geo.size.height) * 2)) {
                        Image(uiImage: image)
                            .resizable()
                            .scaledToFit()
                            .gesture(DragGesture(minimumDistance: 40).onEnded { value in
                                if model.tool == "Crop" || model.tool == "Local" || model.tool == "Text" { return }
                                if value.translation.width < -40 { model.index = min(model.docs.count - 1, model.index + 1) }
                                if value.translation.width > 40 { model.index = max(0, model.index - 1) }
                            })
                            .onLongPressGesture(minimumDuration: 0.25, pressing: { compare = $0 }, perform: {})
                    }
                    if model.histogram, let image = model.preview(original: compare, maxSide: 320),
                       let photo = PhotoRenderer.photo(from: image) {
                        HistogramStrip(pixels: photo.pixels, width: photo.width, height: photo.height)
                            .frame(width: min(280, geo.size.width * 0.7), height: 56)
                            .frame(maxHeight: .infinity, alignment: .top)
                            .padding(.top, 10)
                    }
                    if model.fullscreen {
                        VStack {
                            HStack { Spacer(); Button("Close") { model.fullscreen = false }.padding() }
                            Spacer()
                        }
                        .foregroundStyle(Palette.chalk)
                    }
                }
            }
            if !model.fullscreen {
                film
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        ForEach(tools, id: \.self) { name in
                            Button(name) { model.tool = name }
                                .foregroundStyle(model.tool == name ? Palette.safelight : Palette.dim)
                        }
                    }
                    .padding(8)
                }
                .background(Palette.tray)
                panel
                    .frame(minHeight: 140, maxHeight: 220)
                    .background(Palette.tray)
            }
        }
        .background(Palette.bench)
    }

    private var film: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack {
                ForEach(Array(model.docs.enumerated()), id: \.offset) { i, doc in
                    Button {
                        model.index = i
                    } label: {
                        if let id = doc.photo, let photo = model.photos[id] {
                            let out = PhotoRenderer.finishPixels(photo: photo, overlay: nil, doc: doc, maxSide: 80)
                            Image(uiImage: PhotoRenderer.image(from: out.pixels, width: out.width, height: out.height))
                                .resizable().scaledToFill().frame(width: 56, height: 56).clipped()
                                .overlay(Rectangle().stroke(i == model.index ? Palette.safelight : .clear, lineWidth: 2))
                        }
                    }
                }
            }
            .padding(8)
        }
        .background(Palette.tray)
    }

    @ViewBuilder private var panel: some View {
        if model.docs.indices.contains(model.index) {
            switch model.tool {
            case "Filters":
                ScrollView {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            ForEach(filters) { filter in
                                Button(filter.label) {
                                    model.checkpoint()
                                    model.applyLook { $0.filter = filter.id }
                                }
                                .foregroundStyle(model.docs[model.index].look.filter == filter.id ? Palette.safelight : Palette.chalk)
                            }
                        }
                    }
                    slider("Strength", value: model.docs[model.index].look.strength, range: 0...1) { v in
                        model.applyLook { $0.strength = v }
                    }
                }
                .padding(10)
            case "Adjust":
                ScrollView {
                    ForEach(Adj.allCases, id: \.self) { adj in
                        slider(adj.label, value: model.docs[model.index].look.adjust[adj], range: adj.signed ? -1...1 : 0...1) { v in
                            model.applyLook { $0.adjust[adj] = v }
                        }
                    }
                    Button(model.isolate ? "This photo" : "Whole batch") { model.isolate.toggle() }
                        .foregroundStyle(Palette.safelight)
                }
                .padding(10)
            case "Local":
                ScrollView {
                    HStack {
                        ForEach(MaskKind.allCases, id: \.self) { kind in
                            Button(kind.label) { maskKind = kind }
                                .foregroundStyle(maskKind == kind ? Palette.safelight : Palette.chalk)
                        }
                        Button("Add") {
                            model.checkpoint()
                            if model.docs[model.index].masks.count < maskLimit {
                                model.docs[model.index].masks.append(Mask(id: Int(Date().timeIntervalSince1970), kind: maskKind))
                                selectedMask = model.docs[model.index].masks.count - 1
                                model.persist()
                            }
                        }
                    }
                    if model.docs[model.index].masks.indices.contains(selectedMask) {
                        slider("Feather", value: model.docs[model.index].masks[selectedMask].feather, range: 0...1) { v in
                            model.docs[model.index].masks[selectedMask].feather = v
                            model.persist()
                        }
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack {
                                ForEach(filters) { filter in
                                    Button(filter.label) {
                                        model.checkpoint()
                                        model.docs[model.index].masks[selectedMask].look.filter = filter.id
                                        model.persist()
                                    }
                                }
                            }
                        }
                    } else {
                        Text("Add a mask, then grade only that area.").foregroundStyle(Palette.dim)
                    }
                }
                .padding(10)
            case "Crop":
                HStack {
                    Button("Rotate") {
                        model.checkpoint()
                        model.docs[model.index] = withFraming(model.docs[model.index], turned(model.docs[model.index].framing))
                        model.persist()
                    }
                    Button("Flip") {
                        model.checkpoint()
                        model.docs[model.index] = withFraming(model.docs[model.index], flippedAcross(model.docs[model.index].framing))
                        model.persist()
                    }
                    Button("1:1") {
                        model.checkpoint()
                        model.docs[model.index].framing.crop = centredCrop(1 / model.docs[model.index].frameAspect)
                        model.persist()
                    }
                }
                .foregroundStyle(Palette.chalk)
                .padding(10)
            case "Effects":
                ScrollView {
                    HStack {
                        ForEach(Effect.allCases, id: \.self) { effect in
                            Button(effect.label) {
                                model.checkpoint()
                                model.applyLook { $0.effect = effect }
                            }
                        }
                    }
                    slider("Amount", value: model.docs[model.index].look.effectAmount, range: 0...1) { v in
                        model.applyLook { $0.effectAmount = v }
                    }
                }
                .padding(10)
            case "Text":
                VStack(alignment: .leading) {
                    Button("Add text") {
                        model.checkpoint()
                        model.docs[model.index].texts.append(TextItem(id: Int(Date().timeIntervalSince1970), text: "Kapalens"))
                        model.persist()
                    }
                    if let text = model.docs[model.index].texts.first {
                        TextField("Text", text: Binding(
                            get: { model.docs[model.index].texts[0].text },
                            set: { model.docs[model.index].texts[0].text = $0; model.persist() }
                        ))
                        .textFieldStyle(.roundedBorder)
                        Text(text.finish.rawValue).foregroundStyle(Palette.dim)
                    }
                }
                .padding(10)
            case "HSL":
                VStack {
                    HStack {
                        ForEach(Array(Band.allCases.enumerated()), id: \.offset) { i, band in
                            Button(band.label) { hslBand = i }
                                .foregroundStyle(hslBand == i ? Palette.safelight : Palette.chalk)
                        }
                    }
                    slider("Hue", value: model.docs[model.index].look.hsl[hslBand].hue, range: -1...1) { v in
                        model.docs[model.index].look.hsl[hslBand].hue = v
                        model.persist()
                    }
                    slider("Sat", value: model.docs[model.index].look.hsl[hslBand].sat, range: -1...1) { v in
                        model.docs[model.index].look.hsl[hslBand].sat = v
                        model.persist()
                    }
                    slider("Lum", value: model.docs[model.index].look.hsl[hslBand].lum, range: -1...1) { v in
                        model.docs[model.index].look.hsl[hslBand].lum = v
                        model.persist()
                    }
                }
                .padding(10)
            case "Curves":
                VStack {
                    slider("Shadows", value: model.docs[model.index].look.curves[0][0].y, range: 0...1) { v in
                        model.docs[model.index].look.curves[0][0].y = v
                        model.persist()
                    }
                    slider("Highlights", value: model.docs[model.index].look.curves[0][1].y, range: 0...1) { v in
                        model.docs[model.index].look.curves[0][1].y = v
                        model.persist()
                    }
                    Button("Reset curve") {
                        model.checkpoint()
                        model.docs[model.index].look.curves = Array(repeating: straight, count: 4)
                        model.persist()
                    }
                }
                .padding(10)
            default:
                VStack(alignment: .leading) {
                    Text("Double exposure uses the current blend amount on this photo. Overlay picking is still being finished on iOS.")
                        .foregroundStyle(Palette.dim)
                    slider("Amount", value: model.docs[model.index].look.blendAmount, range: 0...1) { v in
                        model.applyLook { $0.blendAmount = v }
                    }
                }
                .padding(10)
            }
        }
    }

    private func slider(_ label: String, value: Float, range: ClosedRange<Float>, set: @escaping (Float) -> Void) -> some View {
        HStack {
            Text(label).frame(width: 88, alignment: .leading).foregroundStyle(Palette.chalk)
            Slider(value: Binding(get: { Double(value) }, set: { set(Float($0)) }), in: Double(range.lowerBound)...Double(range.upperBound)) { editing in
                if editing { model.checkpoint() }
            }
            .tint(Palette.safelight)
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
            plot(reading.red, .red.opacity(0.8))
            plot(reading.green, .green.opacity(0.8))
            plot(reading.blue, .blue.opacity(0.8))
        }
        .background(.black.opacity(0.55))
    }
}

struct PrivacyView: View {
    @EnvironmentObject var model: EditorModel
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Button("Back") { model.screen = model.hasDraft ? .editor : .home }
                Text("Privacy").font(.custom("Palatino", size: 28))
                Text("Kapalens has no account, ads, or analytics. Photos you edit stay on this device. Location is never written into exports.")
                Text("Superhero cartoon is the only network feature. If you start it, Kapalens may send that one photo over HTTPS to free public cartoon models. If those models are busy, Kapalens draws the look on this device.")
                Text("Drafts stay in the app until you remove them.")
            }
            .foregroundStyle(Palette.chalk)
            .padding(20)
        }
        .background(Palette.bench)
    }
}

struct SettingsView: View {
    @EnvironmentObject var model: EditorModel
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Button("Back") { model.screen = .editor }
            Toggle("Histogram", isOn: $model.histogram).onChange(of: model.histogram) { _, _ in model.persist() }
            Toggle("Clipping marks", isOn: $model.clipping).onChange(of: model.clipping) { _, _ in model.persist() }
            Button("Privacy") { model.screen = .privacy }
            Spacer()
        }
        .padding(20)
        .foregroundStyle(Palette.chalk)
        .background(Palette.bench)
    }
}

struct CartoonView: View {
    @EnvironmentObject var model: EditorModel
    var body: some View {
        VStack(spacing: 16) {
            Text("Superhero cartoon").font(.custom("Palatino", size: 28)).foregroundStyle(Palette.chalk)
            if let image = model.cartoon {
                Image(uiImage: image).resizable().scaledToFit()
            }
            HStack {
                Button("Save") {
                    if let image = model.cartoon { UIImageWriteToSavedPhotosAlbum(image, nil, nil, nil) }
                }
                .buttonStyle(PrimaryButton())
                Button("Discard") {
                    model.cartoon = nil
                    model.screen = .home
                }
                .buttonStyle(QuietButton())
            }
        }
        .padding(20)
        .background(Palette.bench)
    }
}
