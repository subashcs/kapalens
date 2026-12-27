import Foundation
import UIKit

struct SavedDraft: Codable {
    var docs: [SavedDoc]
    var photos: [SavedPhoto]
    var index: Int
}

struct SavedPhoto: Codable {
    var id: String
    var width: Int
    var height: Int
    var jpeg: Data
}

struct SavedDoc: Codable {
    var photo: String?
    var aspect: Float
    var turns: Int
    var flip: Bool
    var crop: [Float]
    var filter: String
    var strength: Float
    var adjust: [String: Float]
    var overlay: String?
}

enum DraftStore {
    static var url: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("draft.json")
    }

    static func save(docs: [EditDoc], photos: [String: Photo], index: Int) {
        let savedPhotos = photos.values.compactMap { photo -> SavedPhoto? in
            let image = PhotoRenderer.image(from: photo.pixels, width: photo.width, height: photo.height)
            guard let jpeg = image.jpegData(compressionQuality: 0.95) else { return nil }
            return SavedPhoto(id: photo.id, width: photo.width, height: photo.height, jpeg: jpeg)
        }
        let savedDocs = docs.map { doc in
            SavedDoc(
                photo: doc.photo, aspect: doc.aspect, turns: doc.framing.turns, flip: doc.framing.flip,
                crop: [doc.framing.crop.left, doc.framing.crop.top, doc.framing.crop.right, doc.framing.crop.bottom],
                filter: doc.look.filter, strength: doc.look.strength,
                adjust: Dictionary(uniqueKeysWithValues: Adj.allCases.map { ($0.rawValue, doc.look.adjust[$0]) }),
                overlay: doc.overlay
            )
        }
        let draft = SavedDraft(docs: savedDocs, photos: savedPhotos, index: index)
        if let data = try? JSONEncoder().encode(draft) {
            try? data.write(to: url, options: .atomic)
        }
    }

    static func load() -> (docs: [EditDoc], photos: [String: Photo], index: Int)? {
        guard let data = try? Data(contentsOf: url), let draft = try? JSONDecoder().decode(SavedDraft.self, from: data) else { return nil }
        var photos: [String: Photo] = [:]
        for saved in draft.photos {
            guard let image = UIImage(data: saved.jpeg), var photo = PhotoRenderer.photo(from: image) else { continue }
            photo.id = saved.id
            photos[saved.id] = photo
        }
        let docs = draft.docs.map { saved -> EditDoc in
            var doc = EditDoc()
            doc.photo = saved.photo
            doc.aspect = saved.aspect
            doc.framing.turns = saved.turns
            doc.framing.flip = saved.flip
            if saved.crop.count == 4 {
                doc.framing.crop = Crop(left: saved.crop[0], top: saved.crop[1], right: saved.crop[2], bottom: saved.crop[3])
            }
            doc.look.filter = saved.filter
            doc.look.strength = saved.strength
            for adj in Adj.allCases { doc.look.adjust[adj] = saved.adjust[adj.rawValue] ?? 0 }
            doc.overlay = saved.overlay
            return doc
        }
        return (docs, photos, draft.index)
    }

    static func clear() {
        try? FileManager.default.removeItem(at: url)
    }
}
