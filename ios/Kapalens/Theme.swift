import SwiftUI

enum Palette {
    static let bench = Color(red: 0x24 / 255, green: 0x26 / 255, blue: 0x28 / 255)
    static let tray = Color(red: 0x31 / 255, green: 0x34 / 255, blue: 0x37 / 255)
    static let edge = Color(red: 0x52 / 255, green: 0x57 / 255, blue: 0x5B / 255)
    static let chalk = Color(red: 0xF1 / 255, green: 0xF2 / 255, blue: 0xF2 / 255)
    static let dim = Color(red: 0xB4 / 255, green: 0xBA / 255, blue: 0xBE / 255)
    static let safelight = Color(red: 0xE0 / 255, green: 0x9A / 255, blue: 0x4F / 255)
    static let ink = Color(red: 0x1A / 255, green: 0x1C / 255, blue: 0x1D / 255)
}

struct Mark: View {
    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height)
            let scale = s / 108
            context.scaleBy(x: scale, y: scale)
            context.fill(Path(CGRect(x: 0, y: 0, width: 108, height: 108)), with: .color(Palette.bench))
            context.fill(Path(ellipseIn: CGRect(x: 24, y: 24, width: 60, height: 60)), with: .color(Palette.safelight))
            context.fill(Path(ellipseIn: CGRect(x: 33, y: 33, width: 42, height: 42)), with: .color(Palette.bench))
            var curve = Path()
            curve.move(to: CGPoint(x: 39.4, y: 65.4))
            curve.addCurve(to: CGPoint(x: 68.8, y: 42.2), control1: CGPoint(x: 47.2, y: 67.2), control2: CGPoint(x: 47.6, y: 43.4))
            context.stroke(curve, with: .color(Palette.safelight), style: StrokeStyle(lineWidth: 4.4, lineCap: .round))
        }
        .frame(width: 44, height: 44)
        .clipShape(Circle())
        .accessibilityHidden(true)
    }
}

struct PrimaryButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.semibold))
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(Palette.safelight.opacity(configuration.isPressed ? 0.82 : 1))
            .foregroundStyle(Palette.bench)
            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
    }
}

struct QuietButton: ButtonStyle {
    var tint: Color = Palette.chalk
    var stroke: Color = Palette.edge
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.medium))
            .frame(maxWidth: .infinity, minHeight: 52)
            .foregroundStyle(tint)
            .overlay(RoundedRectangle(cornerRadius: 6, style: .continuous).stroke(stroke))
            .opacity(configuration.isPressed ? 0.7 : 1)
    }
}

struct Chip: View {
    var label: String
    var on: Bool
    var mark = false
    var action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Text(label)
                    .font(.subheadline.weight(.medium))
                    .lineLimit(1)
                if mark {
                    Circle().fill(on ? Palette.bench : Palette.safelight).frame(width: 6, height: 6)
                }
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 40)
            .foregroundStyle(on ? Palette.bench : Palette.chalk)
            .background(on ? Palette.chalk : Color.clear)
            .overlay(RoundedRectangle(cornerRadius: 6, style: .continuous).stroke(on ? Palette.chalk : Palette.edge))
            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

struct Dial: View {
    @EnvironmentObject var model: EditorModel
    var label: String
    var value: Float
    var range: ClosedRange<Float>
    var signed = false
    var set: (Float) -> Void

    @State private var dragging = false

    var body: some View {
        HStack(spacing: 10) {
            Text(label)
                .font(.subheadline)
                .foregroundStyle(Palette.chalk)
                .frame(width: 88, alignment: .leading)
                .lineLimit(1)
            Slider(
                value: Binding(
                    get: { Double(value) },
                    set: { next in
                        if !dragging {
                            dragging = true
                            model.checkpoint()
                        }
                        var v = Float(next)
                        if signed && abs(v) < 0.03 { v = 0 }
                        set(v)
                    }
                ),
                in: Double(range.lowerBound)...Double(range.upperBound)
            ) { editing in
                if editing {
                    if !dragging {
                        dragging = true
                        model.checkpoint()
                    }
                } else {
                    dragging = false
                    model.persist()
                }
            }
            .tint(Palette.safelight)
            .accessibilityLabel(label)
            Text(readout)
                .font(.subheadline.monospacedDigit())
                .foregroundStyle(Palette.dim)
                .frame(width: 40, alignment: .trailing)
        }
        .frame(minHeight: 44)
    }

    private var readout: String {
        let shown = signed ? value * 100 : (value - range.lowerBound) / max(range.upperBound - range.lowerBound, 0.0001) * 100
        return "\(Int(shown.rounded()))"
    }
}

struct GradedThumb: View {
    var photo: Photo
    var doc: EditDoc
    var side: Int
    @State private var image: UIImage?

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image).resizable().scaledToFill()
            } else {
                Palette.bench
            }
        }
        .task(id: key) {
            let out = PhotoRenderer.finishPixels(photo: photo, overlay: nil, doc: doc, maxSide: side)
            image = PhotoRenderer.image(from: out.pixels, width: out.width, height: out.height, texts: doc.texts)
        }
    }

    private var key: String {
        "\(photo.id)-\(side)-\(doc.framing.turns)-\(doc.framing.flip)-\(doc.framing.crop.left)-\(doc.framing.crop.top)-\(doc.framing.crop.right)-\(doc.framing.crop.bottom)-\(doc.look.filter)-\(doc.look.strength)-\(doc.texts.count)-\(doc.masks.count)"
    }
}
