import SwiftUI

struct ActionLabel: View {
    var icon: KapalensIcon
    var title: String
    var bold = false

    var body: some View {
        HStack(spacing: 8) {
            icon
                .frame(width: 20, height: 20)
            Text(title)
                .font(.body.weight(bold ? .bold : .medium))
        }
    }
}

enum KapalensIcon: View {
    case library, camera, superhero, save, edit, fullscreen

    var body: some View {
        Canvas { context, size in
            let scale = min(size.width, size.height) / 24
            context.scaleBy(x: scale, y: scale)
            switch self {
            case .library: drawLibrary(&context)
            case .camera: drawCamera(&context)
            case .superhero: drawSuperhero(&context)
            case .save: drawSave(&context)
            case .edit: drawEdit(&context)
            case .fullscreen: drawFullscreen(&context)
            }
        }
        .accessibilityHidden(true)
    }
}

private func fill(_ context: inout GraphicsContext, _ path: Path) {
    context.fill(path, with: .foreground)
}

private func drawLibrary(_ context: inout GraphicsContext) {
    var path = Path()
    path.addRoundedRect(in: CGRect(x: 6, y: 2, width: 16, height: 16), cornerSize: CGSize(width: 2, height: 2))
    path.move(to: CGPoint(x: 11, y: 12))
    path.addLine(to: CGPoint(x: 13.03, y: 14.71))
    path.addLine(to: CGPoint(x: 16, y: 11))
    path.addLine(to: CGPoint(x: 20, y: 16))
    path.addLine(to: CGPoint(x: 8, y: 16))
    path.closeSubpath()
    path.move(to: CGPoint(x: 2, y: 6))
    path.addLine(to: CGPoint(x: 2, y: 20))
    path.addQuadCurve(to: CGPoint(x: 4, y: 22), control: CGPoint(x: 2, y: 22))
    path.addLine(to: CGPoint(x: 18, y: 22))
    path.addLine(to: CGPoint(x: 18, y: 20))
    path.addLine(to: CGPoint(x: 4, y: 20))
    path.addLine(to: CGPoint(x: 4, y: 6))
    path.closeSubpath()
    context.fill(path, with: .foreground, style: FillStyle(eoFill: true))
}

private func drawCamera(_ context: inout GraphicsContext) {
    var body = Path()
    body.move(to: CGPoint(x: 9, y: 2))
    body.addLine(to: CGPoint(x: 7.17, y: 4))
    body.addLine(to: CGPoint(x: 4, y: 4))
    body.addQuadCurve(to: CGPoint(x: 2, y: 6), control: CGPoint(x: 2, y: 4))
    body.addLine(to: CGPoint(x: 2, y: 18))
    body.addQuadCurve(to: CGPoint(x: 4, y: 20), control: CGPoint(x: 2, y: 20))
    body.addLine(to: CGPoint(x: 20, y: 20))
    body.addQuadCurve(to: CGPoint(x: 22, y: 18), control: CGPoint(x: 22, y: 20))
    body.addLine(to: CGPoint(x: 22, y: 6))
    body.addQuadCurve(to: CGPoint(x: 20, y: 4), control: CGPoint(x: 22, y: 4))
    body.addLine(to: CGPoint(x: 16.83, y: 4))
    body.addLine(to: CGPoint(x: 15, y: 2))
    body.closeSubpath()
    body.addEllipse(in: CGRect(x: 7, y: 7, width: 10, height: 10))
    context.fill(body, with: .foreground, style: FillStyle(eoFill: true))
    context.fill(Path(ellipseIn: CGRect(x: 8.8, y: 8.8, width: 6.4, height: 6.4)), with: .foreground)
}

private func drawSuperhero(_ context: inout GraphicsContext) {
    var shield = Path()
    shield.move(to: CGPoint(x: 12, y: 2))
    shield.addLine(to: CGPoint(x: 4, y: 6))
    shield.addLine(to: CGPoint(x: 4, y: 12.2))
    shield.addCurve(to: CGPoint(x: 12, y: 22), control1: CGPoint(x: 4, y: 16.8), control2: CGPoint(x: 7.1, y: 21))
    shield.addCurve(to: CGPoint(x: 20, y: 12.2), control1: CGPoint(x: 16.9, y: 21), control2: CGPoint(x: 20, y: 16.8))
    shield.addLine(to: CGPoint(x: 20, y: 6))
    shield.closeSubpath()
    shield.move(to: CGPoint(x: 12, y: 5.2))
    shield.addLine(to: CGPoint(x: 17.5, y: 7.9))
    shield.addLine(to: CGPoint(x: 17.5, y: 12.2))
    shield.addCurve(to: CGPoint(x: 12, y: 19.4), control1: CGPoint(x: 17.5, y: 15.4), control2: CGPoint(x: 15.4, y: 18.4))
    shield.addCurve(to: CGPoint(x: 6.5, y: 12.2), control1: CGPoint(x: 8.6, y: 18.4), control2: CGPoint(x: 6.5, y: 15.4))
    shield.addLine(to: CGPoint(x: 6.5, y: 7.9))
    shield.closeSubpath()
    context.fill(shield, with: .foreground, style: FillStyle(eoFill: true))
    var plus = Path()
    plus.addRect(CGRect(x: 11, y: 8, width: 2, height: 8))
    plus.addRect(CGRect(x: 8, y: 11, width: 8, height: 2))
    fill(&context, plus)
}

private func drawSave(_ context: inout GraphicsContext) {
    var path = Path()
    path.move(to: CGPoint(x: 17, y: 3))
    path.addLine(to: CGPoint(x: 5, y: 3))
    path.addQuadCurve(to: CGPoint(x: 3, y: 5), control: CGPoint(x: 3.9, y: 3))
    path.addLine(to: CGPoint(x: 3, y: 19))
    path.addQuadCurve(to: CGPoint(x: 5, y: 21), control: CGPoint(x: 3, y: 21))
    path.addLine(to: CGPoint(x: 19, y: 21))
    path.addQuadCurve(to: CGPoint(x: 21, y: 19), control: CGPoint(x: 21, y: 21))
    path.addLine(to: CGPoint(x: 21, y: 7))
    path.closeSubpath()
    path.addEllipse(in: CGRect(x: 9, y: 13, width: 6, height: 6))
    path.addRect(CGRect(x: 5, y: 5, width: 10, height: 4))
    context.fill(path, with: .foreground, style: FillStyle(eoFill: true))
}

private func drawEdit(_ context: inout GraphicsContext) {
    var path = Path()
    path.move(to: CGPoint(x: 3, y: 17.25))
    path.addLine(to: CGPoint(x: 3, y: 21))
    path.addLine(to: CGPoint(x: 6.75, y: 21))
    path.addLine(to: CGPoint(x: 17.81, y: 9.94))
    path.addLine(to: CGPoint(x: 14.06, y: 6.19))
    path.closeSubpath()
    path.move(to: CGPoint(x: 20.71, y: 7.04))
    path.addLine(to: CGPoint(x: 16.96, y: 3.29))
    path.addLine(to: CGPoint(x: 15.13, y: 5.12))
    path.addLine(to: CGPoint(x: 18.88, y: 8.87))
    path.closeSubpath()
    fill(&context, path)
}

private func drawFullscreen(_ context: inout GraphicsContext) {
    var path = Path()
    path.addRect(CGRect(x: 5, y: 14, width: 2, height: 5))
    path.addRect(CGRect(x: 5, y: 17, width: 5, height: 2))
    path.addRect(CGRect(x: 5, y: 5, width: 2, height: 5))
    path.addRect(CGRect(x: 5, y: 5, width: 5, height: 2))
    path.addRect(CGRect(x: 17, y: 14, width: 2, height: 5))
    path.addRect(CGRect(x: 14, y: 17, width: 5, height: 2))
    path.addRect(CGRect(x: 17, y: 5, width: 2, height: 5))
    path.addRect(CGRect(x: 14, y: 5, width: 5, height: 2))
    fill(&context, path)
}
