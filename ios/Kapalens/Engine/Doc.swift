import Foundation

struct Crop: Equatable {
    var left: Float = 0
    var top: Float = 0
    var right: Float = 1
    var bottom: Float = 1
    var width: Float { right - left }
    var height: Float { bottom - top }
}

func centredCrop(_ shape: Float) -> Crop {
    let w = min(1, shape)
    let h = min(1, 1 / shape)
    return Crop(left: (1 - w) / 2, top: (1 - h) / 2, right: (1 + w) / 2, bottom: (1 + h) / 2)
}

func movedCrop(_ crop: Crop, dx: Float, dy: Float) -> Crop {
    let x = min(max(crop.left + dx, 0), max(1 - crop.width, 0))
    let y = min(max(crop.top + dy, 0), max(1 - crop.height, 0))
    return Crop(left: x, top: y, right: min(x + crop.width, 1), bottom: min(y + crop.height, 1))
}

func resizedCrop(_ crop: Crop, onLeft: Bool, onTop: Bool, x: Float, y: Float, shape: Float?) -> Crop {
    let ax = onLeft ? crop.right : crop.left
    let ay = onTop ? crop.bottom : crop.top
    let roomX = onLeft ? ax : 1 - ax
    let roomY = onTop ? ay : 1 - ay
    var w = min(max(onLeft ? ax - x : x - ax, min(0.1, roomX)), roomX)
    var h = min(max(onTop ? ay - y : y - ay, min(0.1, roomY)), roomY)
    if let shape, shape > 0 {
        w = max(w, h * shape)
        h = w / shape
        let fit = min(1, roomX / max(w, 1e-4), roomY / max(h, 1e-4))
        w *= fit
        h *= fit
    }
    return Crop(
        left: onLeft ? ax - w : ax,
        top: onTop ? ay - h : ay,
        right: onLeft ? ax : ax + w,
        bottom: onTop ? ay : ay + h
    )
}

enum CropRatio: String, CaseIterable, Identifiable {
    case free, original, square, portrait, classic, story, wide, photo
    var id: String { rawValue }
    var label: String {
        switch self {
        case .free: return "Free"
        case .original: return "Original"
        case .square: return "1:1"
        case .portrait: return "4:5"
        case .classic: return "3:4"
        case .story: return "9:16"
        case .wide: return "16:9"
        case .photo: return "3:2"
        }
    }
    /// Width / height as fractions of the photo, or nil for any shape.
    func shape(aspect: Float) -> Float? {
        let value: Float?
        switch self {
        case .free: value = nil
        case .original: value = 0
        case .square: value = 1
        case .portrait: value = 0.8
        case .classic: value = 0.75
        case .story: value = 0.5625
        case .wide: value = 16 / 9
        case .photo: value = 1.5
        }
        return value.map { $0 == 0 ? 1 : $0 / max(aspect, 0.2) }
    }
}

struct Framing: Equatable {
    var turns = 0
    var flip = false
    var crop = Crop()
}

func turned(_ f: Framing) -> Framing {
    let c = f.crop
    return Framing(turns: (f.turns + (f.flip ? 3 : 1)) % 4, flip: f.flip, crop: Crop(left: 1 - c.bottom, top: c.left, right: 1 - c.top, bottom: c.right))
}
func flippedAcross(_ f: Framing) -> Framing {
    let c = f.crop
    return Framing(turns: f.turns, flip: !f.flip, crop: Crop(left: 1 - c.right, top: c.top, right: 1 - c.left, bottom: c.bottom))
}
func flippedDown(_ f: Framing) -> Framing {
    let c = f.crop
    return Framing(turns: (f.turns + 2) % 4, flip: !f.flip, crop: Crop(left: c.left, top: 1 - c.bottom, right: c.right, bottom: 1 - c.top))
}

enum TextFont: String, CaseIterable {
    case sans, serif, heavy, narrow, script, typed
    var label: String {
        switch self {
        case .sans: return "Sans"
        case .serif: return "Serif"
        case .heavy: return "Heavy"
        case .narrow: return "Narrow"
        case .script: return "Script"
        case .typed: return "Typed"
        }
    }
}
enum TextFinish: String, CaseIterable {
    case plain, shadow, outline, label
    var label: String {
        switch self {
        case .plain: return "Plain"
        case .shadow: return "Shadow"
        case .outline: return "Outline"
        case .label: return "Label"
        }
    }
}

struct TextItem: Equatable, Identifiable {
    var id: Int
    var text: String
    var x: Float = 0.5
    var y: Float = 0.5
    var size: Float = 0.09
    var angle: Float = 0
    var color: String = "#F1F2F2"
    var font: TextFont = .sans
    var finish: TextFinish = .shadow
}

struct Photo: Equatable {
    var id: String
    var width: Int
    var height: Int
    var pixels: [UInt32]
    var jpeg: Data? = nil
}

struct EditDoc: Equatable {
    var photo: String?
    var aspect: Float = 1
    var framing = Framing()
    var look = Look()
    var overlay: String?
    var texts: [TextItem] = []
    var masks: [Mask] = []
    var frameAspect: Float { framing.turns % 2 == 0 ? aspect : 1 / aspect }
}

func withFraming(_ doc: EditDoc, _ next: Framing) -> EditDoc {
    var copy = doc
    copy.framing = next
    copy.masks = doc.masks.map { mappedMask($0, fromTurns: doc.framing.turns, fromFlip: doc.framing.flip, toTurns: next.turns, toFlip: next.flip) }
    return copy
}

let batchLimit = 30
