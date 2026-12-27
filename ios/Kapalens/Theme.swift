import SwiftUI

enum Palette {
    static let bench = Color(red: 0x24 / 255, green: 0x26 / 255, blue: 0x28 / 255)
    static let tray = Color(red: 0x31 / 255, green: 0x34 / 255, blue: 0x37 / 255)
    static let edge = Color(red: 0x52 / 255, green: 0x57 / 255, blue: 0x5B / 255)
    static let chalk = Color(red: 0xF1 / 255, green: 0xF2 / 255, blue: 0xF2 / 255)
    static let dim = Color(red: 0xB4 / 255, green: 0xBA / 255, blue: 0xBE / 255)
    static let safelight = Color(red: 0xE0 / 255, green: 0x9A / 255, blue: 0x4F / 255)
}

struct Mark: View {
    var body: some View {
        ZStack {
            Circle().stroke(Palette.safelight, lineWidth: 3).frame(width: 28, height: 28)
            Path { path in
                path.move(to: CGPoint(x: 4, y: 28))
                path.addCurve(to: CGPoint(x: 36, y: 8), control1: CGPoint(x: 16, y: 28), control2: CGPoint(x: 18, y: 8))
            }
            .stroke(Palette.chalk, lineWidth: 2)
            .frame(width: 40, height: 36)
        }
        .frame(width: 42, height: 42)
    }
}
