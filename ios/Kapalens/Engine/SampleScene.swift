import Foundation

func sampleScene(w: Int, h: Int) -> [UInt32] {
    var out = [UInt32](repeating: 0, count: w * h)
    func mix(_ c0: UInt32, _ c1: UInt32, _ t: Float) -> UInt32 {
        let r = Float((c0 >> 16) & 255) + (Float((c1 >> 16) & 255) - Float((c0 >> 16) & 255)) * t
        let g = Float((c0 >> 8) & 255) + (Float((c1 >> 8) & 255) - Float((c0 >> 8) & 255)) * t
        let b = Float(c0 & 255) + (Float(c1 & 255) - Float(c0 & 255)) * t
        return (255 << 24) | (UInt32(r + 0.5) << 16) | (UInt32(g + 0.5) << 8) | UInt32(b + 0.5)
    }
    func wash(_ y: Int, _ y0: Float, _ y1: Float, _ colors: [UInt32]) -> UInt32 {
        let t = min(1, max(0, (Float(y) - y0) / max(1e-6, y1 - y0)))
        let span = Float(colors.count - 1)
        let i = min(colors.count - 2, Int(t * span))
        return mix(colors[i], colors[i + 1], t * span - Float(i))
    }
    let sky: [UInt32] = [0xFF3F7FB5, 0xFF9CC3D6, 0xFFF6CFA0]
    let water: [UInt32] = [0xFFE3BE98, 0xFF5D93AB, 0xFF1F4C68]
    for y in 0..<h {
        let color = Float(y) / Float(h) < 0.62 ? wash(y, 0, 0.6 * Float(h), sky) : wash(y, 0.62 * Float(h), Float(h), water)
        for x in 0..<w { out[y * w + x] = color }
    }
    let sunX = Float(w) * 0.66, sunY = Float(h) * 0.4, sunR = Float(w) * 0.085
    for y in 0..<h {
        for x in 0..<w where (Float(x) - sunX) * (Float(x) - sunX) + (Float(y) - sunY) * (Float(y) - sunY) <= sunR * sunR {
            out[y * w + x] = 0xFFFFF0C9
        }
    }
    func ridge(_ base: Float, _ tall: Float, _ a: Float, _ b: Float, _ colors: [UInt32]) {
        for x in 0..<w {
            let u = Float(x) / Float(w)
            let top = Float(h) * (base - tall * (0.55 * sin(u * a + b) + 0.3 * sin(u * a * 2.3 + b * 2) + 0.12 * sin(u * a * 6)))
            var y = max(0, Int(top))
            while Float(y) < Float(h) * 0.64 {
                out[y * w + x] = wash(y, (base - tall) * Float(h), 0.64 * Float(h), colors)
                y += 1
            }
        }
    }
    ridge(0.45, 0.12, 5, 0.4, [0xFF7B93AE, 0xFFB9B6B4])
    ridge(0.53, 0.08, 7, 2.2, [0xFF3E6A63, 0xFF6C8D74])
    func fill(_ pts: [(Float, Float)], _ color: UInt32) {
        let minX = max(0, Int(pts.map(\.0).min() ?? 0))
        let maxX = min(w - 1, Int(pts.map(\.0).max() ?? 0))
        let minY = max(0, Int(pts.map(\.1).min() ?? 0))
        let maxY = min(h - 1, Int(pts.map(\.1).max() ?? 0))
        for y in minY...maxY {
            for x in minX...maxX {
                var hit = false
                var j = pts.count - 1
                for i in pts.indices {
                    let (xi, yi) = pts[i]
                    let (xj, yj) = pts[j]
                    if (yi > Float(y)) != (yj > Float(y)) && Float(x) < (xj - xi) * (Float(y) - yi) / (yj - yi + 1e-12) + xi { hit.toggle() }
                    j = i
                }
                if hit { out[y * w + x] = color }
            }
        }
    }
    fill([(Float(w) * 0.16, Float(h) * 0.765), (Float(w) * 0.44, Float(h) * 0.765), (Float(w) * 0.39, Float(h) * 0.82), (Float(w) * 0.21, Float(h) * 0.82)], 0xFFC83A2C)
    fill([(Float(w) * 0.3, Float(h) * 0.5), (Float(w) * 0.3, Float(h) * 0.745), (Float(w) * 0.42, Float(h) * 0.745)], 0xFFF7F1E4)
    return out
}
