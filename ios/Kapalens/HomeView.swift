import PhotosUI
import SwiftUI

struct HomeView: View {
    @EnvironmentObject var model: EditorModel
    @State private var picker: [PhotosPickerItem] = []
    @State private var cartoonItem: PhotosPickerItem?
    @State private var confirmCartoon = false
    @State private var confirmNew = false
    @State private var confirmRemove = false
    @State private var pending: (() -> Void)?
    @State private var showCamera = false
    @State private var showScanner = false
    @State private var showSigner = false
    @State private var showLibrary = false
    @State private var showCartoonPick = false

    var body: some View {
        GeometryReader { geo in
            let wide = geo.size.width > geo.size.height
            Group {
                if wide {
                    HStack(alignment: .top, spacing: 20) {
                        sheet.frame(maxWidth: .infinity, maxHeight: .infinity)
                        VStack(alignment: .leading, spacing: 0) {
                            header
                            Spacer(minLength: 16)
                            actions
                        }
                        .frame(width: min(320, geo.size.width * 0.42))
                    }
                } else {
                    VStack(spacing: 16) {
                        header
                        sheet.frame(maxWidth: .infinity, maxHeight: .infinity)
                        actions
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
        }
        .photosPicker(isPresented: $showLibrary, selection: $picker, maxSelectionCount: batchLimit, matching: .images)
        .photosPicker(isPresented: $showCartoonPick, selection: $cartoonItem, matching: .images)
        .onChange(of: picker) { _, items in
            Task { await load(items) }
        }
        .onChange(of: cartoonItem) { _, item in
            Task { await loadCartoon(item) }
        }
        .sheet(isPresented: $showCamera) {
            CameraPicker { image in
                if let image { model.open(images: [image], replace: true) }
            }
        }
        .fullScreenCover(isPresented: $showScanner) {
            ScanView { showScanner = false }
        }
        .fullScreenCover(isPresented: $showSigner) {
            SignView { showSigner = false }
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
        .alert(model.docs.count == 1 ? "Remove this photo?" : "Remove these photos?", isPresented: $confirmRemove) {
            Button("Remove", role: .destructive) { model.discardDraft() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("This clears the photos you're working on. Photos saved to your library are kept.")
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 12) {
                Mark()
                Text("Kapalens")
                    .font(.custom("Palatino", size: 34))
                    .foregroundStyle(Palette.chalk)
            }
            Rectangle().fill(Palette.safelight).frame(width: 36, height: 3)
            Text("Photo Filter, Document Scanner, Superhero Cartoon and more.")
                .font(.body)
                .foregroundStyle(Palette.dim)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    private var actions: some View {
        VStack(spacing: 10) {
            if model.hasDraft {
                Button { start { showLibrary = true } } label: {
                    ActionLabel(icon: .library, title: "Edit other photos")
                }
                .buttonStyle(QuietButton())
            } else {
                Button { start { showLibrary = true } } label: {
                    ActionLabel(icon: .library, title: "Edit photos", bold: true)
                }
                .buttonStyle(PrimaryButton())
            }
            Button { start { showCamera = true } } label: {
                ActionLabel(icon: .camera, title: "Take a photo")
            }
            .buttonStyle(QuietButton())
            Button { showScanner = true } label: {
                ActionLabel(icon: .library, title: "Scan document")
            }
            .buttonStyle(QuietButton())
            Button { showSigner = true } label: {
                ActionLabel(icon: .library, title: "Sign PDF")
            }
            .buttonStyle(QuietButton())
            Button { confirmCartoon = true } label: {
                ActionLabel(icon: .superhero, title: "Superhero cartoon")
            }
            .buttonStyle(QuietButton(tint: Palette.safelight, stroke: Palette.safelight))
            Button("Privacy") { model.screen = .privacy }
                .font(.subheadline)
                .foregroundStyle(Palette.dim)
                .frame(minHeight: 36)
        }
    }

    @ViewBuilder private var sheet: some View {
        if model.hasDraft {
            ZStack(alignment: .bottom) {
                draftSheet
                    .contentShape(Rectangle())
                    .onTapGesture { model.screen = .editor }
                Button { model.screen = .editor } label: {
                    ActionLabel(icon: .edit, title: "Continue editing", bold: true)
                }
                .buttonStyle(PrimaryButton())
                    .padding(16)
                    .accessibilityHint("Opens the editor")
                VStack {
                    HStack {
                        Spacer()
                        Button {
                            confirmRemove = true
                        } label: {
                            Image(systemName: "xmark")
                                .font(.body.weight(.semibold))
                                .foregroundStyle(Palette.chalk)
                                .frame(width: 44, height: 44)
                                .background(Color.black.opacity(0.7))
                                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                        }
                        .accessibilityLabel("Remove photos")
                        .padding(8)
                    }
                    Spacer()
                }
            }
            .background(Palette.tray)
            .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
        } else {
            ContactSheet()
        }
    }

    @ViewBuilder private var draftSheet: some View {
        if model.docs.count == 1, let doc = model.docs.first, let id = doc.photo, let photo = model.photos[id] {
            GeometryReader { geo in
                let aspect = CGFloat(max(doc.frameAspect, 0.2))
                let width = min(geo.size.width - 12, (geo.size.height - 12) * aspect)
                let height = width / aspect
                GradedThumb(photo: photo, doc: doc, side: 720)
                    .frame(width: width, height: height)
                    .clipped()
                    .padding(6)
                    .background(Palette.tray)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        } else {
            let columns = model.docs.count <= 4 ? 2 : 3
            let rows = Int(ceil(Double(model.docs.count) / Double(columns)))
            VStack(spacing: 4) {
                ForEach(0..<rows, id: \.self) { row in
                    HStack(spacing: 4) {
                        ForEach(0..<columns, id: \.self) { col in
                            let i = row * columns + col
                            if model.docs.indices.contains(i), let id = model.docs[i].photo, let photo = model.photos[id] {
                                GradedThumb(photo: photo, doc: model.docs[i], side: 360)
                                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                                    .clipped()
                            } else {
                                Color.clear.frame(maxWidth: .infinity, maxHeight: .infinity)
                            }
                        }
                    }
                    .frame(maxHeight: .infinity)
                }
            }
            .padding(6)
        }
    }

    private func start(_ action: @escaping () -> Void) {
        if model.hasDraft { pending = action; confirmNew = true } else { action() }
    }

    private func load(_ items: [PhotosPickerItem]) async {
        var images: [UIImage] = []
        for item in items {
            if let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) {
                images.append(image)
            }
        }
        if !images.isEmpty { model.open(images: images, replace: true) }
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
        VStack(spacing: 4) {
            ForEach(0..<3, id: \.self) { row in
                HStack(spacing: 4) {
                    ForEach(0..<4, id: \.self) { col in
                        let id = contactFilters[row * 4 + col]
                        Group {
                            if let image = prints[id] {
                                Image(uiImage: image).resizable().scaledToFill()
                            } else {
                                Palette.bench
                            }
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .clipped()
                        .accessibilityHidden(true)
                    }
                }
                .frame(maxHeight: .infinity)
            }
        }
        .padding(6)
        .background(Palette.tray)
        .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
        .accessibilityLabel("Sample contact sheet")
        .task {
            let scene = sampleScene(w: 160, h: 200)
            for id in contactFilters {
                var look = Look()
                look.filter = id
                let pixels = PhotoEngine.apply(scene, w: 160, h: 200, look: look)
                prints[id] = PhotoRenderer.image(from: pixels, width: 160, height: 200)
            }
        }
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
