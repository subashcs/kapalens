import Foundation

enum ScanMode: String, CaseIterable, Identifiable {
    case original
    case color
    case grayscale
    case bw

    var id: String { rawValue }
    var label: String {
        switch self {
        case .original: return "Original"
        case .color: return "Colour"
        case .grayscale: return "Greyscale"
        case .bw: return "Black & white"
        }
    }
}

struct ScanPoint: Equatable {
    var x: Double
    var y: Double
}

struct ScanQuad: Equatable {
    var tl: ScanPoint
    var tr: ScanPoint
    var br: ScanPoint
    var bl: ScanPoint

    static let defaultInset = ScanQuad(
        tl: ScanPoint(x: 0.05, y: 0.05),
        tr: ScanPoint(x: 0.95, y: 0.05),
        br: ScanPoint(x: 0.95, y: 0.95),
        bl: ScanPoint(x: 0.05, y: 0.95)
    )

    var array: [ScanPoint] { [tl, tr, br, bl] }
}

/// Pure document scanner clean-up, rotation, and perspective warp engine.
enum ScanEngine {

    private static func clampByte(_ v: Float) -> UInt32 {
        if v <= 0 { return 0 }
        if v >= 255 { return 255 }
        return UInt32(v.rounded())
    }

    private static func clamp01(_ v: Float) -> Float {
        min(1, max(0, v))
    }

    static func rotateArgb(_ pixels: [UInt32], width: Int, height: Int, turns: Int) -> (pixels: [UInt32], width: Int, height: Int) {
        let t = ((turns % 4) + 4) % 4
        if t == 0 { return (pixels, width, height) }
        let outW = t % 2 == 1 ? height : width
        let outH = t % 2 == 1 ? width : height
        var out = [UInt32](repeating: 0, count: outW * outH)
        for y in 0..<height {
            for x in 0..<width {
                let nx: Int
                let ny: Int
                switch t {
                case 1: nx = height - 1 - y; ny = x
                case 2: nx = width - 1 - x; ny = height - 1 - y
                default: nx = y; ny = width - 1 - x
                }
                out[ny * outW + nx] = pixels[y * width + x]
            }
        }
        return (out, outW, outH)
    }

    private static func buildIntegral(_ src: [Float], w: Int, h: Int) -> [Double] {
        let stride = w + 1
        var integral = [Double](repeating: 0, count: stride * (h + 1))
        for y in 0..<h {
            var rowSum = 0.0
            for x in 0..<w {
                rowSum += Double(src[y * w + x])
                integral[(y + 1) * stride + (x + 1)] = integral[y * stride + (x + 1)] + rowSum
            }
        }
        return integral
    }

    private static func boxMean(_ integral: [Double], w: Int, h: Int, x: Int, y: Int, r: Int) -> Float {
        let stride = w + 1
        let x0 = max(0, x - r)
        let y0 = max(0, y - r)
        let x1 = min(w - 1, x + r)
        let y1 = min(h - 1, y + r)
        let area = Double((x1 - x0 + 1) * (y1 - y0 + 1))
        let sum = integral[(y1 + 1) * stride + (x1 + 1)]
            - integral[y0 * stride + (x1 + 1)]
            - integral[(y1 + 1) * stride + x0]
            + integral[y0 * stride + x0]
        return Float(sum / area)
    }

    static func applyScanMode(_ pixels: [UInt32], width: Int, height: Int, mode: ScanMode) -> [UInt32] {
        if mode == .original { return pixels }
        let n = width * height
        var luma = [Float](repeating: 0, count: n)
        for i in 0..<n {
            let p = pixels[i]
            let r = Float((p >> 16) & 255)
            let g = Float((p >> 8) & 255)
            let b = Float(p & 255)
            luma[i] = 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        let integral = buildIntegral(luma, w: width, h: height)
        let bgRadius = max(8, Int((Float(min(width, height)) / 14.0).rounded()))
        var out = [UInt32](repeating: 0, count: n)

        switch mode {
        case .color:
            for y in 0..<height {
                for x in 0..<width {
                    let i = y * width + x
                    let bg = max(32.0, boxMean(integral, w: width, h: height, x: x, y: y, r: bgRadius))
                    let gain = min(2.4, 245.0 / bg)
                    let p = pixels[i]
                    var r = Float((p >> 16) & 255) * gain
                    var g = Float((p >> 8) & 255) * gain
                    var b = Float(p & 255) * gain

                    let l = 0.2126 * r + 0.7152 * g + 0.0722 * b
                    let c = (l - 128.0) * 1.18 + 132.0
                    let ratio = l > 1.0 ? c / l : 1.0
                    r *= ratio
                    g *= ratio
                    b *= ratio

                    let avg = (r + g + b) / 3.0
                    r = avg + (r - avg) * 1.15
                    g = avg + (g - avg) * 1.15
                    b = avg + (b - avg) * 1.15

                    out[i] = (0xFF << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b)
                }
            }
        case .grayscale:
            for y in 0..<height {
                for x in 0..<width {
                    let i = y * width + x
                    let bg = max(32.0, boxMean(integral, w: width, h: height, x: x, y: y, r: bgRadius))
                    let norm = (luma[i] / bg) * 245.0
                    let v = clampByte((norm - 128.0) * 1.32 + 136.0)
                    out[i] = (0xFF << 24) | (v << 16) | (v << 8) | v
                }
            }
        case .bw:
            let bwRadius = max(6, Int((Float(min(width, height)) / 24.0).rounded()))
            for y in 0..<height {
                for x in 0..<width {
                    let i = y * width + x
                    let localMean = boxMean(integral, w: width, h: height, x: x, y: y, r: bwRadius)
                    let threshold = localMean * 0.88
                    let t = clamp01((luma[i] - threshold + 7.0) / 14.0)
                    let v = clampByte(t * 255.0)
                    out[i] = (0xFF << 24) | (v << 16) | (v << 8) | v
                }
            }
        case .original:
            break
        }
        return out
    }

    private static func solve8x8(_ a: [[Double]], _ b: [Double]) -> [Double]? {
        let n = 8
        var m = (0..<n).map { a[$0] + [b[$0]] }
        for col in 0..<n {
            var pivot = col
            for row in (col + 1)..<n {
                if abs(m[row][col]) > abs(m[pivot][col]) { pivot = row }
            }
            if abs(m[pivot][col]) < 1e-10 { return nil }
            m.swapAt(col, pivot)
            let div = m[col][col]
            for j in col...n { m[col][j] /= div }
            for row in 0..<n where row != col {
                let factor = m[row][col]
                for j in col...n { m[row][j] -= factor * m[col][j] }
            }
        }
        return m.map { $0[n] }
    }

    static func warpPerspective(_ pixels: [UInt32], width: Int, height: Int, quad: ScanQuad) -> (pixels: [UInt32], width: Int, height: Int) {
        let src = quad.array.map { ScanPoint(x: $0.x * Double(width - 1), y: $0.y * Double(height - 1)) }
        let topW = hypot(src[1].x - src[0].x, src[1].y - src[0].y)
        let botW = hypot(src[2].x - src[3].x, src[2].y - src[3].y)
        let leftH = hypot(src[3].x - src[0].x, src[3].y - src[0].y)
        let rightH = hypot(src[2].x - src[1].x, src[2].y - src[1].y)

        let outW = max(2, Int(((topW + botW) * 0.5).rounded()))
        let outH = max(2, Int(((leftH + rightH) * 0.5).rounded()))

        let dst = [
            ScanPoint(x: 0, y: 0),
            ScanPoint(x: Double(outW - 1), y: 0),
            ScanPoint(x: Double(outW - 1), y: Double(outH - 1)),
            ScanPoint(x: 0, y: Double(outH - 1)),
        ]
        var a: [[Double]] = []
        var b: [Double] = []
        for i in 0..<4 {
            let u = dst[i].x, v = dst[i].y
            let x = src[i].x, y = src[i].y
            a.append([u, v, 1, 0, 0, 0, -x * u, -x * v])
            b.append(x)
            a.append([0, 0, 0, u, v, 1, -y * u, -y * v])
            b.append(y)
        }
        guard let h = solve8x8(a, b) else { return (pixels, width, height) }
        let H = h + [1.0]

        var out = [UInt32](repeating: 0, count: outW * outH)
        for y in 0..<outH {
            let yd = Double(y)
            for x in 0..<outW {
                let xd = Double(x)
                let denom = H[6] * xd + H[7] * yd + H[8]
                let sx = min(Double(width - 1), max(0, (H[0] * xd + H[1] * yd + H[2]) / denom))
                let sy = min(Double(height - 1), max(0, (H[3] * xd + H[4] * yd + H[5]) / denom))

                let x0 = Int(floor(sx))
                let y0 = Int(floor(sy))
                let x1 = min(width - 1, x0 + 1)
                let y1 = min(height - 1, y0 + 1)
                let fx = Float(sx - Double(x0))
                let fy = Float(sy - Double(y0))

                let p00 = pixels[y0 * width + x0]
                let p10 = pixels[y0 * width + x1]
                let p01 = pixels[y1 * width + x0]
                let p11 = pixels[y1 * width + x1]

                let w00 = (1 - fx) * (1 - fy)
                let w10 = fx * (1 - fy)
                let w01 = (1 - fx) * fy
                let w11 = fx * fy

                let r = Float((p00 >> 16) & 255) * w00 + Float((p10 >> 16) & 255) * w10 + Float((p01 >> 16) & 255) * w01 + Float((p11 >> 16) & 255) * w11
                let g = Float((p00 >> 8) & 255) * w00 + Float((p10 >> 8) & 255) * w10 + Float((p01 >> 8) & 255) * w01 + Float((p11 >> 8) & 255) * w11
                let bl = Float(p00 & 255) * w00 + Float(p10 & 255) * w10 + Float(p01 & 255) * w01 + Float(p11 & 255) * w11

                out[y * outW + x] = (0xFF << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(bl)
            }
        }
        return (out, outW, outH)
    }
}
