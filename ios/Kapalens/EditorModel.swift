import Foundation
import Photos
import SwiftUI
import UIKit

enum Screen { case home, editor, privacy, settings, cartoon }

@MainActor
final class EditorModel: ObservableObject {
    @Published var screen: Screen = .home
    @Published var docs: [EditDoc] = []
    @Published var photos: [String: Photo] = [:]
    @Published var index = 0
    @Published var busy: String?
    @Published var message: String?
    @Published var histogram = UserDefaults.standard.bool(forKey: "histogram")
    @Published var clipping = UserDefaults.standard.bool(forKey: "clipping")
    @Published var cartoon: UIImage?
    @Published var isolate = false
    @Published var fullscreen = false
    @Published var tool = "Filters"

    var undo: [[EditDoc]] = []
    var redo: [[EditDoc]] = []

    var current: EditDoc? { docs.indices.contains(index) ? docs[index] : nil }
    var hasDraft: Bool { docs.contains { $0.photo != nil } }

    init() {
        if let saved = DraftStore.load() {
            docs = saved.docs
            photos = saved.photos
            index = min(saved.index, max(saved.docs.count - 1, 0))
        }
    }

    func persist() {
        DraftStore.save(docs: docs, photos: photos, index: index)
        UserDefaults.standard.set(histogram, forKey: "histogram")
        UserDefaults.standard.set(clipping, forKey: "clipping")
    }

    func checkpoint() {
        undo.append(docs)
        redo.removeAll()
    }

    func open(images: [UIImage], replace: Bool) {
        let chosen = Array(images.prefix(batchLimit))
        if images.count > batchLimit { message = "Only the first 30 photos were opened." }
        var nextDocs: [EditDoc] = replace ? [] : docs
        if replace { photos.removeAll() }
        for image in chosen {
            guard let photo = PhotoRenderer.photo(from: image) else { continue }
            photos[photo.id] = photo
            var doc = EditDoc()
            doc.photo = photo.id
            doc.aspect = Float(photo.width) / Float(max(photo.height, 1))
            nextDocs.append(doc)
        }
        docs = Array(nextDocs.prefix(batchLimit))
        index = replace ? 0 : max(docs.count - chosen.count, 0)
        undo.removeAll(); redo.removeAll()
        screen = .editor
        persist()
    }

    func preview(original: Bool = false, maxSide: Int = 1200) -> UIImage? {
        guard let doc = current, let id = doc.photo, let photo = photos[id] else { return nil }
        if original {
            let framed = PhotoRenderer.framePixels(photo, doc.framing, maxSide: maxSide)
            return PhotoRenderer.image(from: framed.pixels, width: framed.width, height: framed.height)
        }
        let overlay = doc.overlay.flatMap { photos[$0] }
        let out = PhotoRenderer.finishPixels(photo: photo, overlay: overlay, doc: doc, maxSide: maxSide)
        return PhotoRenderer.image(from: out.pixels, width: out.width, height: out.height, texts: doc.texts)
    }

    func applyLook(_ mutate: (inout Look) -> Void) {
        if isolate, docs.indices.contains(index) {
            mutate(&docs[index].look)
        } else {
            for i in docs.indices { mutate(&docs[i].look) }
        }
        persist()
    }

    func auto() {
        guard let doc = current, let id = doc.photo, let photo = photos[id] else { return }
        checkpoint()
        let result = PhotoAnalyzer.analyze(photo.pixels)
        applyLook { look in
            look.adjust = result.autoAdjust
            if look.filter == "none" { look.filter = result.recommendedFilters[0] }
        }
    }

    func undoEdit() {
        guard let last = undo.popLast() else { return }
        redo.append(docs)
        docs = last
        persist()
    }

    func redoEdit() {
        guard let next = redo.popLast() else { return }
        undo.append(docs)
        docs = next
        persist()
    }

    func saveCurrent() {
        guard let image = preview(maxSide: 0) else { return }
        busy = "Saving"
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
            Task { @MainActor in
                defer { self.busy = nil }
                guard status == .authorized || status == .limited else {
                    self.message = "Photos permission is needed to save."
                    return
                }
                UIImageWriteToSavedPhotosAlbum(image, nil, nil, nil)
                self.message = "Saved"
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
        DraftStore.clear()
        screen = .home
    }
}
