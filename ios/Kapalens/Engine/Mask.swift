import Foundation

enum MaskKind: String, CaseIterable {
    case oval, rect, free
    var label: String {
        switch self {
        case .oval: return "Oval"
        case .rect: return "Rectangle"
        case .free: return "Freehand"
        }
    }
}

struct Mask: Equatable, Identifiable {
    var id: Int
    var kind: MaskKind = .oval
    var left: Float = 0.3
    var top: Float = 0.3
    var right: Float = 0.7
    var bottom: Float = 0.7
    var feather: Float = 0.2
    var invert = false
    var look = Look()
    var points: [Pt] = []
    var width: Float { right - left }
    var height: Float { bottom - top }
}

let maskMin: Float = 0.04
let maskLimit = 8
private let tonal: Set<Adj> = [.exposure, .contrast, .highlights, .shadows, .warmth, .tint, .saturation, .fade]

func localLook(_ mask: Mask) -> Look {
    var look = Look()
    look.filter = mask.look.filter
    look.strength = mask.look.strength
    for adj in tonal { look.adjust[adj] = mask.look.adjust[adj] }
    return look
}

func hasLocalGrade(_ mask: Mask) -> Bool {
    let look = localLook(mask)
    return (look.filter != "none" && look.strength > 0) || Adj.allCases.contains { look.adjust[$0] != 0 }
}

private func clamp01(_ v: Float) -> Float { min(1, max(0, v)) }
private func smooth(_ t: Float) -> Float {
    let x = clamp01(t)
    return x * x * (3 - 2 * x)
}
private func featherWidth(_ mask: Mask) -> Float {
    clamp01(mask.feather) * min(mask.width, mask.height) * 0.5
}

private func inside(_ points: [Pt], _ u: Float, _ v: Float) -> Bool {
    var hit = false
    var j = points.count - 1
    for i in points.indices {
        let a = points[i]
        let b = points[j]
        if (a.y > v) != (b.y > v) && u < (b.x - a.x) * (v - a.y) / (b.y - a.y + 1e-12) + a.x { hit.toggle() }
        j = i
    }
    return hit
}

private func segmentDistance(_ u: Float, _ v: Float, _ a: Pt, _ b: Pt) -> Float {
    let dx = b.x - a.x
    let dy = b.y - a.y
    let len = dx * dx + dy * dy
    let t = len <= 1e-12 ? 0 : clamp01(((u - a.x) * dx + (v - a.y) * dy) / len)
    return hypot(u - (a.x + t * dx), v - (a.y + t * dy))
}

func coverage(_ mask: Mask, _ u: Float, _ v: Float) -> Float {
    var insideAmt: Float = 0
    switch mask.kind {
    case .rect:
        let d = min(min(u - mask.left, mask.right - u), min(v - mask.top, mask.bottom - v))
        if d > 0 {
            let f = featherWidth(mask)
            insideAmt = f <= 1e-5 ? 1 : smooth(d / f)
        }
    case .oval:
        let hw = max(mask.width / 2, 1e-4)
        let hh = max(mask.height / 2, 1e-4)
        let r = hypot((u - (mask.left + mask.right) / 2) / hw, (v - (mask.top + mask.bottom) / 2) / hh)
        if r < 1 {
            let f = clamp01(mask.feather)
            insideAmt = f <= 1e-5 || r <= 1 - f ? 1 : smooth((1 - r) / f)
        }
    case .free:
        if mask.points.count >= 3 && u >= mask.left && u <= mask.right && v >= mask.top && v <= mask.bottom && inside(mask.points, u, v) {
            let f = featherWidth(mask)
            if f <= 1e-5 { insideAmt = 1 }
            else {
                var best = Float.greatestFiniteMagnitude
                var j = mask.points.count - 1
                for i in mask.points.indices {
                    best = min(best, segmentDistance(u, v, mask.points[j], mask.points[i]))
                    j = i
                }
                insideAmt = smooth(best / f)
            }
        }
    }
    return mask.invert ? 1 - insideAmt : insideAmt
}

func drawnMask(id: Int, kind: MaskKind, x0: Float, y0: Float, x1: Float, y1: Float) -> Mask? {
    if kind == .free { return nil }
    let left = clamp01(min(x0, x1))
    let top = clamp01(min(y0, y1))
    let right = clamp01(max(x0, x1))
    let bottom = clamp01(max(y0, y1))
    if right - left < maskMin || bottom - top < maskMin { return nil }
    return Mask(id: id, kind: kind, left: left, top: top, right: right, bottom: bottom)
}

func drawnFree(id: Int, path: [Pt]) -> Mask? {
    guard path.count >= 3 else { return nil }
    let left = path.map(\.x).min() ?? 0
    let top = path.map(\.y).min() ?? 0
    let right = path.map(\.x).max() ?? 1
    let bottom = path.map(\.y).max() ?? 1
    if right - left < maskMin || bottom - top < maskMin { return nil }
    return Mask(id: id, kind: .free, left: left, top: top, right: right, bottom: bottom, points: path)
}

func hitMask(_ mask: Mask, _ u: Float, _ v: Float, slack: Float) -> Bool {
    u >= mask.left - slack && u <= mask.right + slack && v >= mask.top - slack && v <= mask.bottom + slack
}

func movedMask(_ mask: Mask, dx: Float, dy: Float) -> Mask {
    let x = min(max(mask.left + dx, 0), max(1 - mask.width, 0))
    let y = min(max(mask.top + dy, 0), max(1 - mask.height, 0))
    var next = mask
    next.left = x
    next.top = y
    next.right = min(x + mask.width, 1)
    next.bottom = min(y + mask.height, 1)
    if mask.kind == .free {
        next.points = mask.points.map { Pt(x: $0.x + (x - mask.left), y: $0.y + (y - mask.top)) }
    }
    return next
}

func resizedMask(_ mask: Mask, onLeft: Bool, onTop: Bool, x: Float, y: Float) -> Mask {
    let ax = onLeft ? mask.right : mask.left
    let ay = onTop ? mask.bottom : mask.top
    let roomX = onLeft ? ax : 1 - ax
    let roomY = onTop ? ay : 1 - ay
    let w = min(max(onLeft ? ax - x : x - ax, min(maskMin, roomX)), roomX)
    let h = min(max(onTop ? ay - y : y - ay, min(maskMin, roomY)), roomY)
    var next = mask
    next.left = onLeft ? ax - w : ax
    next.top = onTop ? ay - h : ay
    next.right = onLeft ? ax : ax + w
    next.bottom = onTop ? ay : ay + h
    if mask.kind == .free && !mask.points.isEmpty {
        let sx = mask.width > 1e-5 ? next.width / mask.width : 1
        let sy = mask.height > 1e-5 ? next.height / mask.height : 1
        next.points = mask.points.map { Pt(x: next.left + ($0.x - mask.left) * sx, y: next.top + ($0.y - mask.top) * sy) }
    }
    return next
}

func mapPoint(_ u: Float, _ v: Float, fromTurns: Int, fromFlip: Bool, toTurns: Int, toFlip: Bool) -> Pt {
    var x = u
    var y = v
    if fromFlip { x = 1 - x }
    for _ in 0..<((fromTurns % 4) + 4) % 4 {
        let nx = y
        y = 1 - x
        x = nx
    }
    for _ in 0..<((toTurns % 4) + 4) % 4 {
        let nx = 1 - y
        y = x
        x = nx
    }
    if toFlip { x = 1 - x }
    return Pt(x: x, y: y)
}

func mappedMask(_ mask: Mask, fromTurns: Int, fromFlip: Bool, toTurns: Int, toFlip: Bool) -> Mask {
    if ((fromTurns % 4) + 4) % 4 == ((toTurns % 4) + 4) % 4 && fromFlip == toFlip { return mask }
    var next = mask
    if mask.kind == .free && !mask.points.isEmpty {
        next.points = mask.points.map { mapPoint($0.x, $0.y, fromTurns: fromTurns, fromFlip: fromFlip, toTurns: toTurns, toFlip: toFlip) }
        next.left = next.points.map(\.x).min() ?? 0
        next.top = next.points.map(\.y).min() ?? 0
        next.right = next.points.map(\.x).max() ?? 1
        next.bottom = next.points.map(\.y).max() ?? 1
        return next
    }
    let corners = [
        mapPoint(mask.left, mask.top, fromTurns: fromTurns, fromFlip: fromFlip, toTurns: toTurns, toFlip: toFlip),
        mapPoint(mask.right, mask.top, fromTurns: fromTurns, fromFlip: fromFlip, toTurns: toTurns, toFlip: toFlip),
        mapPoint(mask.left, mask.bottom, fromTurns: fromTurns, fromFlip: fromFlip, toTurns: toTurns, toFlip: toFlip),
        mapPoint(mask.right, mask.bottom, fromTurns: fromTurns, fromFlip: fromFlip, toTurns: toTurns, toFlip: toFlip),
    ]
    next.left = corners.map(\.x).min() ?? 0
    next.top = corners.map(\.y).min() ?? 0
    next.right = corners.map(\.x).max() ?? 1
    next.bottom = corners.map(\.y).max() ?? 1
    return next
}

func inPicture(_ mask: Mask, cropLeft: Float, cropTop: Float, cropWidth: Float, cropHeight: Float) -> Mask {
    let w = max(cropWidth, 1e-4)
    let h = max(cropHeight, 1e-4)
    var next = mask
    next.left = (mask.left - cropLeft) / w
    next.top = (mask.top - cropTop) / h
    next.right = (mask.right - cropLeft) / w
    next.bottom = (mask.bottom - cropTop) / h
    if mask.kind == .free {
        next.points = mask.points.map { Pt(x: ($0.x - cropLeft) / w, y: ($0.y - cropTop) / h) }
    }
    return next
}
