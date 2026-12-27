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

enum TextFont: String, CaseIterable { case sans, serif, heavy, narrow, script, typed }
enum TextFinish: String, CaseIterable { case plain, shadow, outline, label }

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
