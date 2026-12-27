import Foundation

enum PhotoEngine {
    static func apply(_ src: [UInt32], w: Int, h: Int, look: Look, overlay: [UInt32]? = nil, masks: [Mask] = []) -> [UInt32] {
        strip(src, w: w, h: h, first: 0, from: 0, to: h, look: look, overlay: overlay, masks: masks)
    }

    static func reach(w: Int, h: Int, look: Look) -> Int {
        let unit = Float(min(w, h)) / 1080
        let sharp = look.adjust[.sharpness] > 0 ? sharpenReach(unit) : 0
        return sharp + (look.effect == .split ? splitRows(look.effectAmount, h) : 0)
    }

    static func strip(_ src: [UInt32], w: Int, h: Int, first: Int, from: Int, to: Int, look: Look, overlay: [UInt32]?, masks: [Mask]) -> [UInt32] {
        let held = min(src.count / w, h - first)
        let unit = Float(min(w, h)) / 1080
        var now = [UInt32](repeating: 0, count: w * held)
        grade(src, out: &now, w: w, h: held, look: look, overlay: overlay)
        mixMasks(&now, w: w, h: h, first: first, held: held, masks: masks)
        let sharp = look.adjust[.sharpness]
        let effectOn = look.effect != .none && look.effectAmount > 0
        if sharp > 0 || effectOn {
            var spare = [UInt32](repeating: 0, count: w * held)
            if sharp > 0 {
                sharpen(now, out: &spare, w: w, h: held, amount: sharp * 1.6, unit: unit)
                swap(&now, &spare)
            }
            if effectOn {
                effect(now, out: &spare, w: w, h: h, first: first, held: held, kind: look.effect, amount: look.effectAmount, unit: unit)
                now = spare
            }
        }
        if from != first || to != first + held {
            now = Array(now[((from - first) * w)..<((to - first) * w)])
        }
        finish(&now, w: w, h: h, first: from, count: to - from, vignette: look.adjust[.vignette], grain: look.adjust[.grain], unit: unit)
        return now
    }
}

private let pi: Float = 3.1415927

private func clamp(_ v: Float) -> Float { v < 0 ? 0 : v > 1 ? 1 : v }
private func luma(_ r: Float, _ g: Float, _ b: Float) -> Float { 0.299 * r + 0.587 * g + 0.114 * b }
private func lumaP(_ p: UInt32) -> Float {
    (Float((p >> 16) & 255) * 0.299 + Float((p >> 8) & 255) * 0.587 + Float(p & 255) * 0.114) / 255
}
private func pack(_ r: Float, _ g: Float, _ b: Float) -> UInt32 {
    (255 << 24) | (UInt32(clamp(r) * 255 + 0.5) << 16) | (UInt32(clamp(g) * 255 + 0.5) << 8) | UInt32(clamp(b) * 255 + 0.5)
}
private func join(_ r: UInt32, _ g: UInt32, _ b: UInt32) -> UInt32 {
    (255 << 24) | (r & 0xFF0000) | (g & 0xFF00) | (b & 0xFF)
}
private func read(_ lut: [Float], _ v: Float) -> Float {
    let p = clamp(v) * 255
    let i = min(Int(p), 254)
    return lut[i] + (lut[i + 1] - lut[i]) * (p - Float(i))
}
private func smoothstep(_ a: Float, _ b: Float, _ v: Float) -> Float {
    let t = clamp((v - a) / (b - a))
    return t * t * (3 - 2 * t)
}
private func noise(_ x: Int, _ y: Int) -> Float {
    var n = x &* 374761393 &+ y &* 668265263
    n = (n ^ (n >> 13)) &* 1274126177
    return Float((n ^ (n >> 16)) & 0xFFFF) / 65535
}
private func smoothNoise(_ x: Float, _ y: Float) -> Float {
    let i = Int(floor(x))
    let j = Int(floor(y))
    let u = x - Float(i)
    let v = y - Float(j)
    let a = noise(i, j) + (noise(i + 1, j) - noise(i, j)) * u
    let b = noise(i, j + 1) + (noise(i + 1, j + 1) - noise(i, j + 1)) * u
    return a + (b - a) * v
}
private func glow(_ x: Float, _ y: Float, _ sx: Float, _ sy: Float) -> Float {
    exp(-(x * x / (sx * sx) + y * y / (sy * sy)))
}
private func screen(_ a: Float, _ b: Float) -> Float { 1 - (1 - a) * (1 - clamp(b)) }

private func channelLut(low: Float, high: Float, mid: Float, contrast: Float) -> [Float] {
    (0..<256).map { i in
        let x = Float(i) / 255
        let s = x * x * (3 - 2 * x)
        let v = x + (s - x) * (contrast - 1) * 2 + mid * 4 * x * (1 - x)
        return low + clamp(v) * (high - low)
    }
}

func curveLut(_ points: [Pt]) -> [Float] {
    let p = points.sorted { $0.x < $1.x }
    let n = p.count
    if n == 1 { return Array(repeating: p[0].y, count: 256) }
    var d = [Float](repeating: 0, count: n - 1)
    for i in 0..<(n - 1) { d[i] = (p[i + 1].y - p[i].y) / max(p[i + 1].x - p[i].x, 1e-4) }
    var m = [Float](repeating: 0, count: n)
    for i in 0..<n {
        if i == 0 { m[i] = d[0] }
        else if i == n - 1 { m[i] = d[n - 2] }
        else { m[i] = d[i - 1] * d[i] <= 0 ? 0 : (d[i - 1] + d[i]) / 2 }
    }
    for i in 0..<(n - 1) {
        if d[i] == 0 { m[i] = 0; m[i + 1] = 0; continue }
        let a = m[i] / d[i]
        let b = m[i + 1] / d[i]
        let s = a * a + b * b
        if s > 9 {
            let t = 3 / sqrt(s)
            m[i] = t * a * d[i]
            m[i + 1] = t * b * d[i]
        }
    }
    return (0..<256).map { k in
        let x = Float(k) / 255
        if x <= p[0].x { return p[0].y }
        if x >= p[n - 1].x { return p[n - 1].y }
        var i = 0
        for t in 0..<(n - 1) where p[t].x <= x { i = t }
        let step = max(p[i + 1].x - p[i].x, 1e-4)
        let t = (x - p[i].x) / step
        let t2 = t * t
        let t3 = t2 * t
        return clamp((2 * t3 - 3 * t2 + 1) * p[i].y + (t3 - 2 * t2 + t) * step * m[i] + (3 * t2 - 2 * t3) * p[i + 1].y + (t3 - t2) * step * m[i + 1])
    }
}

private func blend(_ a: Float, _ b: Float, _ mode: Blend) -> Float {
    switch mode {
    case .screen: return 1 - (1 - a) * (1 - b)
    case .lighten: return max(a, b)
    case .multiply: return a * b
    case .overlay: return a < 0.5 ? 2 * a * b : 1 - 2 * (1 - a) * (1 - b)
    }
}

private func shiftBands(_ c: inout [Float], _ hsl: [Hsl]) {
    let hi = max(c[0], c[1], c[2])
    let lo = min(c[0], c[1], c[2])
    let chroma = hi - lo
    if chroma < 0.004 { return }
    var hue: Float = hi == c[0] ? 60 * ((c[1] - c[2]) / chroma) : hi == c[1] ? 60 * ((c[2] - c[0]) / chroma + 2) : 60 * ((c[0] - c[1]) / chroma + 4)
    if hue < 0 { hue += 360 }
    let bands: [Float] = [0, 30, 58, 115, 178, 222, 272, 318]
    var i = bands.count - 1
    while bands[i] > hue { i -= 1 }
    let j = (i + 1) % bands.count
    let end: Float = j == 0 ? 360 : bands[j]
    let t = (hue - bands[i]) / (end - bands[i])
    let a = hsl[i]
    let b = hsl[j]
    let dh = a.hue + (b.hue - a.hue) * t
    let ds = a.sat + (b.sat - a.sat) * t
    let dl = a.lum + (b.lum - a.lum) * t
    if dh == 0 && ds == 0 && dl == 0 { return }
    var l = (hi + lo) / 2
    let room = 1 - abs(2 * l - 1)
    let s0: Float = room < 0.001 ? 0 : min(chroma / room, 1)
    let s = clamp(s0 * (1 + ds))
    l = clamp(l + dl * 0.3 * min(1, chroma * 2))
    let h = ((hue + dh * 30 + 360).truncatingRemainder(dividingBy: 360)) / 60
    let ch = (1 - abs(2 * l - 1)) * s
    let x = ch * (1 - abs(h.truncatingRemainder(dividingBy: 2) - 1))
    let m = l - ch / 2
    var r: Float = 0, g: Float = 0, bl: Float = 0
    switch Int(h) {
    case 0: r = ch; g = x
    case 1: r = x; g = ch
    case 2: g = ch; bl = x
    case 3: g = x; bl = ch
    case 4: r = x; bl = ch
    default: r = ch; bl = x
    }
    c[0] = r + m; c[1] = g + m; c[2] = bl + m
}

private func sameCurve(_ points: [Pt]) -> Bool {
    points.count == 2 && points[0] == straight[0] && points[1] == straight[1]
}

private func grade(_ src: [UInt32], out: inout [UInt32], w: Int, h: Int, look: Look, overlay: [UInt32]?) {
    let f = filterById[look.filter] ?? filterById["none"]!
    let filterOn = f.id != "none" && look.strength > 0
    let fr = channelLut(low: f.low.r, high: f.high.r, mid: f.mid.r, contrast: f.contrast)
    let fg = channelLut(low: f.low.g, high: f.high.g, mid: f.mid.g, contrast: f.contrast)
    let fb = channelLut(low: f.low.b, high: f.high.b, mid: f.mid.b, contrast: f.contrast)
    let a = look.adjust
    let adjustOn = Adj.allCases.contains { a[$0] != 0 }
    let gain = pow(2, a[.exposure] * 1.5)
    let con = 1 + a[.contrast] * (a[.contrast] > 0 ? 0.8 : 0.6)
    let hi = a[.highlights] * (a[.highlights] > 0 ? 0.14 : 0.3)
    let sh = a[.shadows] * (a[.shadows] > 0 ? 0.3 : 0.14)
    let warm = a[.warmth] * 0.18
    let tint = a[.tint]
    let sat = 1 + a[.saturation]
    let fade = a[.fade]
    let hslOn = look.hsl.contains { $0 != Hsl() }
    let curvesOn = look.curves.contains { !sameCurve($0) }
    let all = curveLut(look.curves[0])
    let cr = curveLut(look.curves[1])
    let cg = curveLut(look.curves[2])
    let cb = curveLut(look.curves[3])
    let mix = overlay == nil ? 0 : look.blendAmount
    var c: [Float] = [0, 0, 0]
    for i in 0..<(w * h) {
        let p = src[i]
        var r = Float((p >> 16) & 255) / 255
        var g = Float((p >> 8) & 255) / 255
        var b = Float(p & 255) / 255
        if filterOn {
            let l = luma(r, g, b)
            let dark = (1 - l) * (1 - l)
            let lit = l * l
            let nr = read(fr, l + (r - l) * f.sat) + f.shade.r * dark + f.light.r * lit
            let ng = read(fg, l + (g - l) * f.sat) + f.shade.g * dark + f.light.g * lit
            let nb = read(fb, l + (b - l) * f.sat) + f.shade.b * dark + f.light.b * lit
            r = clamp(r + (nr - r) * look.strength)
            g = clamp(g + (ng - g) * look.strength)
            b = clamp(b + (nb - b) * look.strength)
        }
        if adjustOn {
            r *= gain * (1 + warm + tint * 0.05)
            g *= gain * (1 - tint * 0.12)
            b *= gain * (1 - warm + tint * 0.05)
            let l0 = clamp(luma(r, g, b))
            if l0 > 0.001 && (hi != 0 || sh != 0) {
                let d = sh * 6.75 * l0 * (1 - l0) * (1 - l0) + hi * 6.75 * l0 * l0 * (1 - l0)
                let k = (l0 + d) / l0
                r *= k; g *= k; b *= k
            }
            r = (r - 0.5) * con + 0.5
            g = (g - 0.5) * con + 0.5
            b = (b - 0.5) * con + 0.5
            let l = luma(r, g, b)
            r = l + (r - l) * sat
            g = l + (g - l) * sat
            b = l + (b - l) * sat
            let scale = 1 - 0.28 * fade
            let lift = 0.16 * fade
            r = clamp(r * scale + lift)
            g = clamp(g * scale + lift)
            b = clamp(b * scale + lift)
        }
        if hslOn {
            c[0] = r; c[1] = g; c[2] = b
            shiftBands(&c, look.hsl)
            r = c[0]; g = c[1]; b = c[2]
        }
        if curvesOn {
            r = read(cr, read(all, r))
            g = read(cg, read(all, g))
            b = read(cb, read(all, b))
        }
        if let overlay, mix > 0 {
            let o = overlay[i]
            r += (blend(r, Float((o >> 16) & 255) / 255, look.blend) - r) * mix
            g += (blend(g, Float((o >> 8) & 255) / 255, look.blend) - g) * mix
            b += (blend(b, Float(o & 255) / 255, look.blend) - b) * mix
        }
        out[i] = pack(r, g, b)
    }
}

private func mixPx(_ from: UInt32, _ to: UInt32, _ a: Float) -> UInt32 {
    if a >= 1 { return to }
    let r = Float((from >> 16) & 255) + (Float((to >> 16) & 255) - Float((from >> 16) & 255)) * a
    let g = Float((from >> 8) & 255) + (Float((to >> 8) & 255) - Float((from >> 8) & 255)) * a
    let b = Float(from & 255) + (Float(to & 255) - Float(from & 255)) * a
    return pack(r / 255, g / 255, b / 255)
}

private func mixMasks(_ px: inout [UInt32], w: Int, h: Int, first: Int, held: Int, masks: [Mask]) {
    let live = masks.filter(hasLocalGrade)
    if live.isEmpty { return }
    var local = [UInt32](repeating: 0, count: px.count)
    for mask in live {
        grade(px, out: &local, w: w, h: held, look: localLook(mask), overlay: nil)
        for row in 0..<held {
            let v = (Float(first + row) + 0.5) / Float(h)
            for x in 0..<w {
                let a = coverage(mask, (Float(x) + 0.5) / Float(w), v)
                if a <= 0 { continue }
                let i = row * w + x
                px[i] = mixPx(px[i], local[i], a)
            }
        }
    }
}

private func sharpenReach(_ unit: Float) -> Int { max(1, Int((unit * 1.2).rounded())) }
private func splitRows(_ amount: Float, _ h: Int) -> Int { Int((0.005 * amount * Float(h)).rounded()) }

private func sharpen(_ src: [UInt32], out: inout [UInt32], w: Int, h: Int, amount: Float, unit: Float) {
    let d = sharpenReach(unit)
    for row in 0..<h {
        let up = max(row - d, 0) * w
        let down = min(row + d, h - 1) * w
        let o = row * w
        for x in 0..<w {
            let p = src[o + x]
            let near = lumaP(src[up + x]) + lumaP(src[down + x]) + lumaP(src[o + max(x - d, 0)]) + lumaP(src[o + min(x + d, w - 1)])
            let add = (lumaP(p) - near / 4) * amount
            out[o + x] = pack(Float((p >> 16) & 255) / 255 + add, Float((p >> 8) & 255) / 255 + add, Float(p & 255) / 255 + add)
        }
    }
}

private func effect(_ src: [UInt32], out: inout [UInt32], w: Int, h: Int, first: Int, held: Int, kind: Effect, amount: Float, unit: Float) {
    for row in 0..<held {
        let o = row * w
        let v = (Float(first + row) + 0.5) / Float(h)
        func at(_ x: Int) -> UInt32 { src[o + min(max(x, 0), w - 1)] }
        switch kind {
        case .none:
            for x in 0..<w { out[o + x] = src[o + x] }
        case .glitch:
            let big = Int(floor(v * 13))
            let small = Int(floor(v * 61))
            var shift: Float = 0
            if noise(big, 3) > 0.6 { shift += (noise(big, 7) - 0.5) * 0.16 }
            if noise(small, 11) > 0.8 { shift += (noise(small, 17) - 0.5) * 0.12 }
            let s = Int((shift * amount * Float(w)).rounded())
            let split = Int(((0.004 + abs(shift) * 0.12) * 2 * amount * Float(w)).rounded())
            for x in 0..<w { out[o + x] = join(at(x + s - split), at(x + s), at(x + s + split)) }
        case .split:
            let dx = Int((0.018 * amount * Float(w)).rounded())
            let dy = splitRows(amount, h)
            let up = max(row - dy, 0) * w
            let down = min(row + dy, held - 1) * w
            for x in 0..<w { out[o + x] = join(src[up + max(x - dx, 0)], src[o + x], src[down + min(x + dx, w - 1)]) }
        case .vhs:
            let line = Int(floor(v * 240))
            let tear: Float = v > 0.93 ? (v - 0.93) * 1.1 : 0
            let shift = Int(((sin(v * 46) * 0.0022 + (noise(line, 5) - 0.5) * 0.004 + tear) * amount * Float(w)).rounded())
            let smear = max(Int((0.006 * amount * Float(w)).rounded()), 1)
            let scan = 1 - 0.2 * amount * (0.5 + 0.5 * sin(v * 240 * 2 * pi))
            let snow: Float = noise(line, 23) > 0.985 ? 0.3 * amount : 0.05 * amount
            for x in 0..<w {
                let l = lumaP(at(x + shift))
                var r: Float = 0, g: Float = 0, b: Float = 0
                for k in 1...4 {
                    let q = at(x + shift - k * smear)
                    r += Float((q >> 16) & 255); g += Float((q >> 8) & 255); b += Float(q & 255)
                }
                r /= 1020; g /= 1020; b /= 1020
                let soft = luma(r, g, b)
                let n = (noise(Int(Float(x) / (3 * max(unit, 0.34))), line) - 0.5) * 2 * snow
                let lift = 0.05 * amount
                let k = 1 + 0.25 * amount
                let p = at(x + shift)
                func mix(_ sharp: UInt32, _ blurred: Float) -> Float {
                    Float(sharp) / 255 * (1 - amount) + (l + (blurred - soft) * k) * amount
                }
                out[o + x] = pack((mix((p >> 16) & 255, r) + n) * scan + lift, (mix((p >> 8) & 255, g) + n) * scan + lift * 0.7, (mix(p & 255, b) + n) * scan + lift * 1.4)
            }
        case .leakWarm, .leakRose:
            let warm = kind == .leakWarm
            for x in 0..<w {
                let u = (Float(x) + 0.5) / Float(w)
                let p = src[o + x]
                let a: Float
                let b: Float
                if warm {
                    a = glow(u - 1.02, v - 0.3, 0.3, 0.55)
                    b = glow(u - 0.96, v - 0.85, 0.5, 0.28) * 0.7
                } else {
                    a = glow(u + 0.02, v - 0.15, 0.42, 0.4)
                    b = glow(u - 0.3, v - 1.04, 0.6, 0.22) * 0.8
                }
                let lr = (a + b) * amount
                let lg = (warm ? a * 0.5 + b * 0.22 : a * 0.22 + b * 0.3) * amount
                let lb = (warm ? a * 0.1 + b * 0.12 : a * 0.5 + b * 0.85) * amount
                out[o + x] = pack(screen(Float((p >> 16) & 255) / 255, lr), screen(Float((p >> 8) & 255) / 255, lg), screen(Float(p & 255) / 255, lb))
            }
        }
    }
}

private func finish(_ px: inout [UInt32], w: Int, h: Int, first: Int, count: Int, vignette: Float, grain: Float, unit: Float) {
    if vignette <= 0 && grain <= 0 { return }
    let cell = max(1.5 * unit, 0.5)
    for row in 0..<count {
        let y = first + row
        let dy = (Float(y) + 0.5) / Float(h) * 2 - 1
        for x in 0..<w {
            let p = px[row * w + x]
            let dx = (Float(x) + 0.5) / Float(w) * 2 - 1
            let edge = smoothstep(0.25, 1.9, dx * dx + dy * dy)
            let k = 1 - vignette * 0.85 * edge
            let r = Float((p >> 16) & 255) / 255 * k
            let g = Float((p >> 8) & 255) / 255 * k
            let b = Float(p & 255) / 255 * k
            let l = luma(r, g, b)
            let n: Float = grain > 0 ? (smoothNoise(Float(x) / cell, Float(y) / cell) - 0.5) * grain * 0.5 * (0.35 + 2.6 * l * (1 - l)) : 0
            px[row * w + x] = pack(r + n, g + n, b + n)
        }
    }
}
