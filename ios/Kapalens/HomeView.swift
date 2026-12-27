import PhotosUI
import SwiftUI

struct HomeView: View {
    @EnvironmentObject var model: EditorModel
    @State private var picker: [PhotosPickerItem] = []
    @State private var cartoonItem: PhotosPickerItem?
    @State private var confirmCartoon = false
    @State private var confirmNew = false
    @State private var pending: (() -> Void)?
    @State private var showCamera = false
    @State private var showLibrary = false
    @State private var showCartoonPick = false

    var body: some View {
        GeometryReader { geo in
            let wide = geo.size.width > geo.size.height
            Group {
                if wide {
                    HStack(spacing: 20) {
                        sheet.frame(maxWidth: .infinity, maxHeight: .infinity)
                        VStack(alignment: .leading) {
                            header
                            Spacer()
                            actions
                        }
                        .frame(width: 320)
                    }
                } else {
                    VStack(spacing: 16) {
                        header
                        sheet.frame(maxHeight: .infinity)
                        actions
                    }
                }
            }
            .padding(20)
        }
        .photosPicker(isPresented: $showLibrary, selection: $picker, maxSelectionCount: batchLimit, matching: .images)
        .photosPicker(isPresented: $showCartoonPick, selection: $cartoonItem, matching: .images)
        .onChange(of: picker) { _, items in
            Task { await load(items, replace: true) }
        }
        .onChange(of: cartoonItem) { _, item in
            Task { await loadCartoon(item) }
        }
        .sheet(isPresented: $showCamera) {
            CameraPicker { image in
                if let image { model.open(images: [image], replace: true) }
            }
        }
        .alert("Superhero cartoon", isPresented: $confirmCartoon) {
            Button("Choose one photo") { showCartoonPick = true }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Kapalens may send this one photo over HTTPS to free public cartoon models. If those models are busy, Kapalens draws the look on this device. Colour grading never leaves the device.")
        }
        .alert("Start with a new photo?", isPresented: $confirmNew) {
            Button("Start new") { pending?(); pending = nil }
            Button("Cancel", role: .cancel) { pending = nil }
        } message: {
            Text("It replaces the photos you're working on. Photos saved to your library are kept.")
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 12) {
                Mark()
                Text("Kapalens").font(.custom("Palatino", size: 34)).foregroundStyle(Palette.chalk)
            }
            Text("Colour grading that stays on this device.").foregroundStyle(Palette.dim)
        }
    }

    private var actions: some View {
        VStack(spacing: 10) {
            Button("Choose photos") { start { showLibrary = true } }
                .buttonStyle(PrimaryButton())
            Button("Take a photo") { start { showCamera = true } }
                .buttonStyle(QuietButton())
            Button("Superhero cartoon") { confirmCartoon = true }
                .buttonStyle(QuietButton())
            Button("Privacy") { model.screen = .privacy }
                .foregroundStyle(Palette.dim)
        }
    }

    @ViewBuilder private var sheet: some View {
        if model.hasDraft {
            ZStack(alignment: .bottom) {
                draftGrid
                Button("Continue editing") { model.screen = .editor }
                    .buttonStyle(PrimaryButton())
                    .padding(16)
                VStack {
                    HStack {
                        Spacer()
                        Button("×") { model.discardDraft() }
                            .padding(8)
                            .background(.black.opacity(0.7))
                            .foregroundStyle(Palette.chalk)
                    }
                    Spacer()
                }
            }
            .background(Palette.tray)
        } else {
            ContactSheet()
        }
    }

    private var draftGrid: some View {
        let columns = model.docs.count == 1 ? 1 : model.docs.count <= 4 ? 2 : 3
        return LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 4), count: columns), spacing: 4) {
            ForEach(Array(model.docs.enumerated()), id: \.offset) { _, doc in
                if let id = doc.photo, let photo = model.photos[id] {
                    let out = PhotoRenderer.finishPixels(photo: photo, overlay: nil, doc: doc, maxSide: 240)
                    Image(uiImage: PhotoRenderer.image(from: out.pixels, width: out.width, height: out.height, texts: doc.texts))
                        .resizable()
                        .scaledToFill()
                        .clipped()
                }
            }
        }
        .padding(6)
    }

    private func start(_ action: @escaping () -> Void) {
        if model.hasDraft { pending = action; confirmNew = true } else { action() }
    }

    private func load(_ items: [PhotosPickerItem], replace: Bool) async {
        var images: [UIImage] = []
        for item in items {
            if let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) {
                images.append(image)
            }
        }
        if !images.isEmpty { model.open(images: images, replace: replace) }
        picker = []
    }

    private func loadCartoon(_ item: PhotosPickerItem?) async {
        guard let item, let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) else { return }
        await model.runCartoon(image)
        cartoonItem = nil
    }
}

struct ContactSheet: View {
    @State private var prints: [String: UIImage] = [:]

    var body: some View {
        let columns = Array(repeating: GridItem(.flexible(), spacing: 4), count: 4)
        LazyVGrid(columns: columns, spacing: 4) {
            ForEach(contactFilters, id: \.self) { id in
                if let image = prints[id] {
                    Image(uiImage: image).resizable().scaledToFill().clipped()
                } else {
                    Palette.bench
                }
            }
        }
        .padding(6)
        .background(Palette.tray)
        .task {
            let scene = sampleScene(w: 120, h: 150)
            for id in contactFilters {
                var look = Look()
                look.filter = id
                let pixels = PhotoEngine.apply(scene, w: 120, h: 150, look: look)
                prints[id] = PhotoRenderer.image(from: pixels, width: 120, height: 150)
            }
        }
    }
}

struct PrimaryButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(Palette.safelight)
            .foregroundStyle(Palette.bench)
            .fontWeight(.semibold)
    }
}

struct QuietButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .frame(maxWidth: .infinity, minHeight: 48)
            .overlay(Rectangle().stroke(Palette.edge))
            .foregroundStyle(Palette.chalk)
    }
}

struct CameraPicker: UIViewControllerRepresentable {
    var onImage: (UIImage?) -> Void
    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = UIImagePickerController.isSourceTypeAvailable(.camera) ? .camera : .photoLibrary
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ uiViewController: UIImagePickerController, context: Context) {}
    func makeCoordinator() -> Coordinator { Coordinator(onImage: onImage) }
    final class Coordinator: NSObject, UINavigationControllerDelegate, UIImagePickerControllerDelegate {
        let onImage: (UIImage?) -> Void
        init(onImage: @escaping (UIImage?) -> Void) { self.onImage = onImage }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { onImage(nil); picker.dismiss(animated: true) }
        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            onImage(info[.originalImage] as? UIImage)
            picker.dismiss(animated: true)
        }
    }
}
