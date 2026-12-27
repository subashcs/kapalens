import Foundation

enum SuperheroCartoon {
    static func apply(_ src: [UInt32], w: Int, h: Int) -> [UInt32] {
        let radius = max(1, min(w, h) / 180)
        var tmp = [UInt32](repeating: 0, count: w * h)
        var blurred = [UInt32](repeating: 0, count: w * h)
        for y in 0..<h {
            for x in 0..<w {
                var r = 0, g = 0, b = 0, n = 0
                for i in max(0, x - radius)...min(w - 1, x + radius) {
                    let p = src[y * w + i]
                    r += Int((p >> 16) & 255); g += Int((p >> 8) & 255); b += Int(p & 255); n += 1
                }
                tmp[y * w + x] = pack(r / n, g / n, b / n)
            }
        }
        for y in 0..<h {
            for x in 0..<w {
                var r = 0, g = 0, b = 0, n = 0
                for j in max(0, y - radius)...min(h - 1, y + radius) {
                    let p = tmp[j * w + x]
                    r += Int((p >> 16) & 255); g += Int((p >> 8) & 255); b += Int(p & 255); n += 1
                }
                blurred[y * w + x] = pack(r / n, g / n, b / n)
            }
        }
        var painted = [UInt32](repeating: 0, count: w * h)
        for i in painted.indices {
            let p = blurred[i]
            var r = Float((p >> 16) & 255) / 255
            var g = Float((p >> 8) & 255) / 255
            var b = Float(p & 255) / 255
            let l = 0.299 * r + 0.587 * g + 0.114 * b
            r = l + (r - l) * 1.28
            g = l + (g - l) * 1.28
            b = l + (b - l) * 1.28
            r = (r - 0.5) * 1.18 + 0.5
            g = (g - 0.5) * 1.18 + 0.5
            b = (b - 0.5) * 1.18 + 0.5
            r += l < 0.45 ? -0.04 : 0.05
            b += l < 0.45 ? 0.06 : -0.03
            painted[i] = pack(level(r), level(g), level(b))
        }
        var lum = [Float](repeating: 0, count: w * h)
        for i in lum.indices {
            let p = src[i]
            lum[i] = (Float((p >> 16) & 255) * 0.299 + Float((p >> 8) & 255) * 0.587 + Float(p & 255) * 0.114) / 255
        }
        var out = painted
        for y in 0..<h {
            for x in 0..<w {
                let gx = at(lum, w, h, x + 1, y) - at(lum, w, h, x - 1, y)
                let gy = at(lum, w, h, x, y + 1) - at(lum, w, h, x, y - 1)
                let edge = abs(gx) + abs(gy)
                if edge > 0.12 {
                    let p = out[y * w + x]
                    let k = 1 - min((edge - 0.12) * 3.2, 0.9)
                    out[y * w + x] = pack(Int(Float((p >> 16) & 255) * k), Int(Float((p >> 8) & 255) * k), Int(Float(p & 255) * k))
                }
            }
        }
        return out
    }

    private static func at(_ lum: [Float], _ w: Int, _ h: Int, _ x: Int, _ y: Int) -> Float {
        lum[min(h - 1, max(0, y)) * w + min(w - 1, max(0, x))]
    }
    private static func level(_ v: Float) -> Int {
        let x = min(1, max(0, v))
        return Int(Float(min(Int(x * 6), 5)) * (255 / 5) + 0.5)
    }
    private static func pack(_ r: Int, _ g: Int, _ b: Int) -> UInt32 {
        (255 << 24) | (UInt32(min(255, max(0, r))) << 16) | (UInt32(min(255, max(0, g))) << 8) | UInt32(min(255, max(0, b)))
    }
}
