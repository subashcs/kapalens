import SwiftUI

@main
struct KapalensApp: App {
    @StateObject private var model = EditorModel()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .preferredColorScheme(.dark)
        }
    }
}

struct RootView: View {
    @EnvironmentObject var model: EditorModel

    var body: some View {
        ZStack {
            Palette.bench.ignoresSafeArea()
            switch model.screen {
            case .home: HomeView()
            case .editor: EditorView()
            case .privacy: PrivacyView()
            case .settings: SettingsView()
            case .cartoon: CartoonView()
            }
            if let busy = model.busy {
                Color.black.opacity(0.7).ignoresSafeArea()
                VStack(spacing: 12) {
                    ProgressView().tint(Palette.safelight)
                    Text(busy).foregroundStyle(Palette.chalk).font(.body.weight(.medium))
                }
                .accessibilityElement(children: .combine)
            }
            if let toast = model.toast {
                VStack {
                    Spacer()
                    Text(toast)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(Palette.bench)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(Palette.chalk)
                        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                        .padding(.bottom, 18)
                }
                .transition(.opacity)
                .allowsHitTesting(false)
            }
        }
        .alert(model.message ?? "", isPresented: Binding(get: { model.message != nil }, set: { if !$0 { model.message = nil } })) {
            Button("OK", role: .cancel) { model.message = nil }
        }
    }
}
