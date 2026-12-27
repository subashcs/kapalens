import Foundation
import Photos
import SwiftUI
import UIKit

enum Screen { case home, editor, privacy, settings, cartoon }

struct PreviewFrame {
    var image: UIImage
    var pixels: [UInt32]
    var width: Int
    var height: Int
}

@MainActor
final class EditorModel: ObservableObject {
    @Published var screen: Screen = .home
    @Published var docs: [EditDoc] = []
    @Published var photos: [String: Photo] = [:]
    @Published var index = 0
    @Published var busy: String?
    @Published var message: String?
    @Published var toast: String?
    @Published var histogram = UserDefaults.standard.bool(forKey: "histogram")
    @Published var clipping = UserDefaults.standard.bool(forKey: "clipping")
    @Published var cartoon: UIImage?
    @Published var isolate = false
    @Published var fullscreen = false
    @Published var tool = "Filters"
    @Published var previewFrame: PreviewFrame?
    @Published var recommended: [String] = []

    var undo: [[EditDoc]] = []
    var redo: [[EditDoc]] = []
    private var nextId = 1
    private var toastTask: Task<Void, Never>?

    var current: EditDoc? { docs.indices.contains(index) ? docs[index] : nil }
    var hasDraft: Bool { docs.contains { $0.photo != nil } }
    var canUndo: Bool { !undo.isEmpty }
    var canRedo: Bool { !redo.isEmpty }

    init() {
        if let saved = DraftStore.load() {
            docs = saved.docs
            photos = saved.photos
            index = min(saved.index, max(saved.docs.count - 1, 0))
            nextId = (docs.flatMap { $0.texts.map(\.id) + $0.masks.map(\.id) }.max() ?? 0) + 1
        }
        refreshRecommendations()
    }

    func persist() {
        DraftStore.save(docs: docs, photos: photos, index: index)
        UserDefaults.standard.set(histogram, forKey: "histogram")
        UserDefaults.standard.set(clipping, forKey: "clipping")
    }

    func checkpoint() {
        undo.append(docs)
        redo.removeAll()
        objectWillChange.send()
    }

    func freshId() -> Int {
        nextId += 1
        return nextId
    }

    func open(images: [UIImage], replace: Bool) {
        let chosen = Array(images.prefix(batchLimit))
        if images.count > batchLimit { showToast("Only the first 30 photos were opened.") }
        var nextDocs: [EditDoc] = replace ? [] : docs
        if replace { photos.removeAll() }
        for image in chosen {
            guard var photo = PhotoRenderer.photo(from: image) else { continue }
            photo.jpeg = image.jpegData(compressionQuality: 0.95)
            photos[photo.id] = photo
            var doc = EditDoc()
            doc.photo = photo.id
            doc.aspect = Float(photo.width) / Float(max(photo.height, 1))
            nextDocs.append(doc)
        }
        docs = Array(nextDocs.prefix(batchLimit))
        index = replace ? 0 : max(docs.count - chosen.count, 0)
        undo.removeAll(); redo.removeAll()
        fullscreen = false
        screen = .editor
        persist()
        refreshRecommendations()
    }

    func leaveEditor() {
        fullscreen = false
        screen = .home
    }

    func renderPreview(original: Bool = false, ignoreCrop: Bool = false, maxSide: Int = 1200) -> PreviewFrame? {
        guard let doc = current, let id = doc.photo, let photo = photos[id] else { return nil }
        var framing = doc.framing
        if ignoreCrop { framing.crop = Crop() }
        if original {
            let framed = PhotoRenderer.framePixels(photo, framing, maxSide: maxSide)
            let image = PhotoRenderer.image(from: framed.pixels, width: framed.width, height: framed.height)
            return PreviewFrame(image: image, pixels: framed.pixels, width: framed.width, height: framed.height)
        }
        var graded = doc
        graded.framing = framing
        let overlay = doc.overlay.flatMap { photos[$0] }
        let out = PhotoRenderer.finishPixels(photo: photo, overlay: overlay, doc: graded, maxSide: maxSide)
        let texts = ignoreCrop ? [] : doc.texts
        let image = PhotoRenderer.image(from: out.pixels, width: out.width, height: out.height, texts: texts)
        return PreviewFrame(image: image, pixels: out.pixels, width: out.width, height: out.height)
    }

    func preview(original: Bool = false, maxSide: Int = 1200) -> UIImage? {
        renderPreview(original: original, maxSide: maxSide)?.image
    }

    func refreshPreview(compare: Bool, cropTool: Bool, maxSide: Int = 1200) {
        previewFrame = renderPreview(original: compare, ignoreCrop: cropTool, maxSide: maxSide)
    }

    func applyLook(_ mutate: (inout Look) -> Void, persistNow: Bool = true) {
        if isolate, docs.indices.contains(index) {
            var doc = docs[index]
            mutate(&doc.look)
            docs[index] = doc
        } else {
            for i in docs.indices {
                var doc = docs[i]
                mutate(&doc.look)
                docs[i] = doc
            }
        }
        if persistNow { persist() }
    }

    func updateCurrent(_ mutate: (inout EditDoc) -> Void, persistNow: Bool = true) {
        guard docs.indices.contains(index) else { return }
        var doc = docs[index]
        mutate(&doc)
        docs[index] = doc
        if persistNow { persist() }
    }

    func auto() {
        guard let doc = current, let id = doc.photo, let photo = photos[id] else { return }
        checkpoint()
        let result = PhotoAnalyzer.analyze(photo.pixels)
        applyLook { look in
            look.adjust = result.autoAdjust
            if look.filter == "none" { look.filter = result.recommendedFilters[0] }
        }
        showToast("Auto applied")
    }

    func refreshRecommendations() {
        guard let doc = current, let id = doc.photo, let photo = photos[id] else {
            recommended = []
            return
        }
        recommended = PhotoAnalyzer.analyze(photo.pixels).recommendedFilters
    }

    func undoEdit() {
        guard let last = undo.popLast() else { return }
        redo.append(docs)
        docs = last
        index = min(index, max(docs.count - 1, 0))
        persist()
        refreshRecommendations()
        objectWillChange.send()
    }

    func redoEdit() {
        guard let next = redo.popLast() else { return }
        undo.append(docs)
        docs = next
        index = min(index, max(docs.count - 1, 0))
        persist()
        refreshRecommendations()
        objectWillChange.send()
    }

    func setOverlay(_ image: UIImage) {
        guard var photo = PhotoRenderer.photo(from: image), docs.indices.contains(index) else { return }
        photo.jpeg = image.jpegData(compressionQuality: 0.95)
        checkpoint()
        photos[photo.id] = photo
        updateCurrent { $0.overlay = photo.id }
    }

    func clearOverlay() {
        guard docs.indices.contains(index), docs[index].overlay != nil else { return }
        checkpoint()
        updateCurrent { $0.overlay = nil }
    }

    func saveCurrent() {
        guard let image = preview(maxSide: 0) else { return }
        write(image, success: "Saved to your library")
    }

    func saveCartoon() {
        guard let image = cartoon else { return }
        write(image, success: "Saved to your library")
    }

    private func write(_ image: UIImage, success: String) {
        busy = "Saving"
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
            Task { @MainActor in
                guard status == .authorized || status == .limited else {
                    self.busy = nil
                    self.message = "Photos permission is needed to save."
                    return
                }
                PHPhotoLibrary.shared().performChanges({
                    PHAssetChangeRequest.creationRequestForAsset(from: image)
                }) { ok, _ in
                    Task { @MainActor in
                        self.busy = nil
                        if ok { self.showToast(success) }
                        else { self.message = "Could not save that photo." }
                    }
                }
            }
        }
    }

    func runCartoon(_ image: UIImage) async {
        guard let photo = PhotoRenderer.photo(from: image) else { return }
        busy = "Making cartoon"
        let jpeg = PhotoRenderer.image(from: photo.pixels, width: photo.width, height: photo.height).jpegData(compressionQuality: 0.92) ?? Data()
        var result: Photo?
        if let remote = await CartoonClient.cartoonize(jpeg: jpeg, progress: { label in
            Task { @MainActor in self.busy = label }
        }), let decoded = UIImage(data: remote) {
            result = PhotoRenderer.photo(from: decoded)
        }
        if result == nil {
            busy = "Drawing on this device"
            let pixels = SuperheroCartoon.apply(photo.pixels, w: photo.width, h: photo.height)
            result = Photo(id: UUID().uuidString, width: photo.width, height: photo.height, pixels: pixels)
        }
        if let result {
            cartoon = PhotoRenderer.image(from: result.pixels, width: result.width, height: result.height)
            screen = .cartoon
        }
        busy = nil
    }

    func discardDraft() {
        docs = []
        photos = [:]
        previewFrame = nil
        recommended = []
        fullscreen = false
        DraftStore.clear()
        screen = .home
    }

    func showToast(_ text: String) {
        toast = text
        toastTask?.cancel()
        toastTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 2_200_000_000)
            if !Task.isCancelled, toast == text { toast = nil }
        }
    }
}
