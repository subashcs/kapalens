import Foundation

let signMaxPages = 50
let signMaxPlacements = 40

struct NormalizedRect: Equatable {
    var x: Float
    var y: Float
    var w: Float
    var h: Float

    func clamped() -> NormalizedRect {
        let nx = min(1, max(0, x))
        let ny = min(1, max(0, y))
        let nw = min(1 - nx, max(0.02, w))
        let nh = min(1 - ny, max(0.02, h))
        return NormalizedRect(x: nx, y: ny, w: nw, h: nh)
    }
}

struct SignPlacement: Identifiable, Equatable {
    let id: UUID
    var pageIndex: Int
    var rect: NormalizedRect
    var assetPng: Data
    var printedName: String?
    var includeDate: Bool
}

struct SignSession {
    var pageCount: Int
    var selectedPage: Int = 0
    var placements: [SignPlacement] = []

    var canAddPlacement: Bool { placements.count < signMaxPlacements }

    mutating func add(_ placement: SignPlacement) -> Bool {
        guard canAddPlacement, pageCount > 0, (0..<pageCount).contains(placement.pageIndex) else { return false }
        var next = placement
        next.rect = placement.rect.clamped()
        placements.append(next)
        return true
    }

    mutating func update(_ placement: SignPlacement) {
        guard let idx = placements.firstIndex(where: { $0.id == placement.id }) else { return }
        var next = placement
        next.rect = placement.rect.clamped()
        placements[idx] = next
    }

    mutating func remove(id: UUID) {
        placements.removeAll { $0.id == id }
    }

    mutating func selectPage(_ index: Int) {
        guard pageCount > 0 else {
            selectedPage = 0
            return
        }
        selectedPage = min(pageCount - 1, max(0, index))
    }
}

enum SignEngine {
    static func caption(printedName: String?, includeDate: Bool, isoDate: String) -> String? {
        let name = printedName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !name.isEmpty && includeDate { return "\(name) · \(isoDate)" }
        if !name.isEmpty { return name }
        if includeDate { return isoDate }
        return nil
    }

    /// Returns `[left, top, right, bottom)` in page pixel space.
    static func pixelRect(_ rect: NormalizedRect, pageW: Int, pageH: Int) -> (Int, Int, Int, Int) {
        let r = rect.clamped()
        let left = min(pageW, max(0, Int((r.x * Float(pageW)).rounded())))
        let top = min(pageH, max(0, Int((r.y * Float(pageH)).rounded())))
        let right = min(pageW, max(left, Int(((r.x + r.w) * Float(pageW)).rounded())))
        let bottom = min(pageH, max(top, Int(((r.y + r.h) * Float(pageH)).rounded())))
        return (left, top, right, bottom)
    }

    static func compositeArgb(
        page: [UInt32],
        pageW: Int,
        pageH: Int,
        stamp: [UInt32],
        stampW: Int,
        stampH: Int,
        rect: NormalizedRect
    ) -> [UInt32] {
        precondition(page.count == pageW * pageH)
        precondition(stamp.count == stampW * stampH)
        precondition(stampW > 0 && stampH > 0)
        var out = page
        let (left, top, right, bottom) = pixelRect(rect, pageW: pageW, pageH: pageH)
        let dstW = right - left
        let dstH = bottom - top
        guard dstW > 0, dstH > 0 else { return out }

        for y in top..<bottom {
            let v = (Float(y - top) + 0.5) / Float(dstH)
            let sy = min(stampH - 1, max(0, Int(v * Float(stampH))))
            for x in left..<right {
                let u = (Float(x - left) + 0.5) / Float(dstW)
                let sx = min(stampW - 1, max(0, Int(u * Float(stampW))))
                let src = stamp[sy * stampW + sx]
                let sa = Int((src >> 24) & 255)
                if sa == 0 { continue }
                let di = y * pageW + x
                if sa == 255 {
                    out[di] = src | (0xFF << 24)
                    continue
                }
                let dst = out[di]
                let inv = 255 - sa
                let r = (Int((src >> 16) & 255) * sa + Int((dst >> 16) & 255) * inv + 127) / 255
                let g = (Int((src >> 8) & 255) * sa + Int((dst >> 8) & 255) * inv + 127) / 255
                let b = (Int(src & 255) * sa + Int(dst & 255) * inv + 127) / 255
                out[di] = (UInt32(0xFF) << 24) | (UInt32(r) << 16) | (UInt32(g) << 8) | UInt32(b)
            }
        }
        return out
    }
}
