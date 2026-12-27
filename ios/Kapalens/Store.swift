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

struct SavedText: Codable {
    var id: Int
    var text: String
    var x: Float
    var y: Float
    var size: Float
    var angle: Float
    var color: String
    var font: String
    var finish: String
}

struct SavedMask: Codable {
    var id: Int
    var kind: String
    var left: Float
    var top: Float
    var right: Float
    var bottom: Float
    var feather: Float
    var invert: Bool
    var filter: String
    var strength: Float
    var adjust: [String: Float]
    var points: [[Float]]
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
    var hsl: [[Float]]?
    var curves: [[[Float]]]?
    var effect: String?
    var effectAmount: Float?
    var blend: String?
    var blendAmount: Float?
    var texts: [SavedText]?
    var masks: [SavedMask]?
}

enum DraftStore {
    static var url: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("draft.json")
    }

    static func save(docs: [EditDoc], photos: [String: Photo], index: Int) {
        let savedPhotos = photos.values.compactMap { photo -> SavedPhoto? in
            if let jpeg = photo.jpeg {
                return SavedPhoto(id: photo.id, width: photo.width, height: photo.height, jpeg: jpeg)
            }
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
                overlay: doc.overlay,
                hsl: doc.look.hsl.map { [$0.hue, $0.sat, $0.lum] },
                curves: doc.look.curves.map { $0.map { [$0.x, $0.y] } },
                effect: doc.look.effect.rawValue,
                effectAmount: doc.look.effectAmount,
                blend: doc.look.blend.rawValue,
                blendAmount: doc.look.blendAmount,
                texts: doc.texts.map {
                    SavedText(id: $0.id, text: $0.text, x: $0.x, y: $0.y, size: $0.size, angle: $0.angle, color: $0.color, font: $0.font.rawValue, finish: $0.finish.rawValue)
                },
                masks: doc.masks.map { mask in
                    SavedMask(
                        id: mask.id, kind: mask.kind.rawValue, left: mask.left, top: mask.top, right: mask.right, bottom: mask.bottom,
                        feather: mask.feather, invert: mask.invert, filter: mask.look.filter, strength: mask.look.strength,
                        adjust: Dictionary(uniqueKeysWithValues: Adj.allCases.map { adj in (adj.rawValue, mask.look.adjust[adj]) }),
                        points: mask.points.map { [$0.x, $0.y] }
                    )
                }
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
            photo.jpeg = saved.jpeg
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
            if let hsl = saved.hsl {
                for i in doc.look.hsl.indices where i < hsl.count && hsl[i].count == 3 {
                    doc.look.hsl[i] = Hsl(hue: hsl[i][0], sat: hsl[i][1], lum: hsl[i][2])
                }
            }
            if let curves = saved.curves {
                for i in doc.look.curves.indices where i < curves.count {
                    let points = curves[i].compactMap { pair -> Pt? in
                        pair.count == 2 ? Pt(x: pair[0], y: pair[1]) : nil
                    }
                    if points.count >= 2 { doc.look.curves[i] = points }
                }
            }
            if let effect = saved.effect, let value = Effect(rawValue: effect) { doc.look.effect = value }
            if let amount = saved.effectAmount { doc.look.effectAmount = amount }
            if let blend = saved.blend, let value = Blend(rawValue: blend) { doc.look.blend = value }
            if let amount = saved.blendAmount { doc.look.blendAmount = amount }
            doc.texts = (saved.texts ?? []).map {
                TextItem(
                    id: $0.id, text: $0.text, x: $0.x, y: $0.y, size: $0.size, angle: $0.angle, color: $0.color,
                    font: TextFont(rawValue: $0.font) ?? .sans, finish: TextFinish(rawValue: $0.finish) ?? .shadow
                )
            }
            doc.masks = (saved.masks ?? []).map { savedMask in
                var mask = Mask(
                    id: savedMask.id, kind: MaskKind(rawValue: savedMask.kind) ?? .oval,
                    left: savedMask.left, top: savedMask.top, right: savedMask.right, bottom: savedMask.bottom,
                    feather: savedMask.feather, invert: savedMask.invert
                )
                mask.look.filter = savedMask.filter
                mask.look.strength = savedMask.strength
                for adj in Adj.allCases { mask.look.adjust[adj] = savedMask.adjust[adj.rawValue] ?? 0 }
                mask.points = savedMask.points.compactMap { $0.count == 2 ? Pt(x: $0[0], y: $0[1]) : nil }
                return mask
            }
            return doc
        }
        return (docs, photos, draft.index)
    }

    static func clear() {
        try? FileManager.default.removeItem(at: url)
    }
}
