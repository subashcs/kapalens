import Foundation
import UIKit

enum PhotoRenderer {
    static func framedSize(_ photo: Photo, _ framing: Framing) -> (left: Int, top: Int, width: Int, height: Int, turnedW: Int, turnedH: Int) {
        let turnedW = framing.turns % 2 == 0 ? photo.width : photo.height
        let turnedH = framing.turns % 2 == 0 ? photo.height : photo.width
        let left = min(turnedW - 1, max(0, Int((framing.crop.left * Float(turnedW)).rounded())))
        let top = min(turnedH - 1, max(0, Int((framing.crop.top * Float(turnedH)).rounded())))
        let width = min(turnedW - left, max(1, Int((framing.crop.width * Float(turnedW)).rounded())))
        let height = min(turnedH - top, max(1, Int((framing.crop.height * Float(turnedH)).rounded())))
        return (left, top, width, height, turnedW, turnedH)
    }

    static func source(_ photo: Photo, _ framing: Framing, left: Int, top: Int, turnedW: Int, x: Int, y: Int) -> (Int, Int) {
        let tx = framing.flip ? turnedW - 1 - (left + x) : left + x
        let ty = top + y
        switch framing.turns % 4 {
        case 0: return (tx, ty)
        case 1: return (ty, photo.height - 1 - tx)
        case 2: return (photo.width - 1 - tx, photo.height - 1 - ty)
        default: return (photo.width - 1 - ty, tx)
        }
    }

    static func framePixels(_ photo: Photo, _ framing: Framing, maxSide: Int = 0) -> (pixels: [UInt32], width: Int, height: Int) {
        let size = framedSize(photo, framing)
        var width = size.width
        var height = size.height
        if maxSide > 0 && max(width, height) > maxSide {
            let k = Float(maxSide) / Float(max(width, height))
            width = max(1, Int((Float(width) * k).rounded()))
            height = max(1, Int((Float(height) * k).rounded()))
        }
        var pixels = [UInt32](repeating: 0, count: width * height)
        for y in 0..<height {
            let sy = height == size.height ? y : min(size.height - 1, Int(((Float(y) + 0.5) * Float(size.height) / Float(height) - 0.5).rounded()))
            for x in 0..<width {
                let sx = width == size.width ? x : min(size.width - 1, Int(((Float(x) + 0.5) * Float(size.width) / Float(width) - 0.5).rounded()))
                let (px, py) = source(photo, framing, left: size.left, top: size.top, turnedW: size.turnedW, x: sx, y: sy)
                pixels[y * width + x] = photo.pixels[py * photo.width + px]
            }
        }
        return (pixels, width, height)
    }

    static func coverPixels(_ photo: Photo, w: Int, h: Int) -> [UInt32] {
        let k = max(Float(w) / Float(photo.width), Float(h) / Float(photo.height))
        let dw = Float(photo.width) * k
        let dh = Float(photo.height) * k
        let ox = (Float(w) - dw) / 2
        let oy = (Float(h) - dh) / 2
        var out = [UInt32](repeating: 0, count: w * h)
        for y in 0..<h {
            let sy = min(photo.height - 1, max(0, Int(floor((Float(y) + 0.5 - oy) / k))))
            for x in 0..<w {
                let sx = min(photo.width - 1, max(0, Int(floor((Float(x) + 0.5 - ox) / k))))
                out[y * w + x] = photo.pixels[sy * photo.width + sx]
            }
        }
        return out
    }

    static func finishPixels(photo: Photo, overlay: Photo?, doc: EditDoc, maxSide: Int = 0) -> (pixels: [UInt32], width: Int, height: Int) {
        let framed = framePixels(photo, doc.framing, maxSide: maxSide)
        let over = overlay.map { coverPixels($0, w: framed.width, h: framed.height) }
        let masks = doc.masks.map { inPicture($0, cropLeft: doc.framing.crop.left, cropTop: doc.framing.crop.top, cropWidth: doc.framing.crop.width, cropHeight: doc.framing.crop.height) }
        return (PhotoEngine.apply(framed.pixels, w: framed.width, h: framed.height, look: doc.look, overlay: over, masks: masks), framed.width, framed.height)
    }

    static func image(from pixels: [UInt32], width: Int, height: Int, texts: [TextItem] = []) -> UIImage {
        var rgba = [UInt8](repeating: 255, count: width * height * 4)
        for i in pixels.indices {
            let p = pixels[i]
            rgba[i * 4] = UInt8((p >> 16) & 255)
            rgba[i * 4 + 1] = UInt8((p >> 8) & 255)
            rgba[i * 4 + 2] = UInt8(p & 255)
        }
        let data = Data(rgba)
        let provider = CGDataProvider(data: data as CFData)!
        let cg = CGImage(
            width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: width * 4,
            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
            provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent
        )!
        let image = UIImage(cgImage: cg)
        if texts.isEmpty { return image }
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: height))
        return renderer.image { ctx in
            image.draw(in: CGRect(x: 0, y: 0, width: width, height: height))
            for t in texts {
                let em = max(CGFloat(t.size) * CGFloat(width), 1)
                let font: UIFont
                switch t.font {
                case .serif: font = UIFont(name: "Palatino", size: em) ?? .systemFont(ofSize: em)
                case .heavy: font = .systemFont(ofSize: em, weight: .black)
                case .narrow: font = .systemFont(ofSize: em, weight: .medium)
                case .script: font = UIFont(name: "Snell Roundhand", size: em) ?? .italicSystemFont(ofSize: em)
                case .typed: font = .monospacedSystemFont(ofSize: em, weight: .regular)
                case .sans: font = .systemFont(ofSize: em, weight: .medium)
                }
                let color = UIColor(hex: t.color)
                let para = NSMutableParagraphStyle()
                para.alignment = .center
                let attrs: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color, .paragraphStyle: para]
                let size = (t.text as NSString).size(withAttributes: attrs)
                ctx.cgContext.saveGState()
                ctx.cgContext.translateBy(x: CGFloat(t.x) * CGFloat(width), y: CGFloat(t.y) * CGFloat(height))
                ctx.cgContext.rotate(by: CGFloat(t.angle) * .pi / 180)
                let rect = CGRect(x: -size.width / 2, y: -size.height / 2, width: size.width, height: size.height)
                if t.finish == .label {
                    UIColor.black.setFill()
                    UIRectFill(rect.insetBy(dx: -em * 0.3, dy: -em * 0.18))
                }
                (t.text as NSString).draw(in: rect, withAttributes: attrs)
                ctx.cgContext.restoreGState()
            }
        }
    }

    static func photo(from image: UIImage) -> Photo? {
        guard let cg = image.cgImage else { return nil }
        let w = cg.width
        let h = cg.height
        var rgba = [UInt8](repeating: 0, count: w * h * 4)
        let ctx = CGContext(
            data: &rgba, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        )
        ctx?.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        var pixels = [UInt32](repeating: 0, count: w * h)
        for i in pixels.indices {
            pixels[i] = (255 << 24) | (UInt32(rgba[i * 4]) << 16) | (UInt32(rgba[i * 4 + 1]) << 8) | UInt32(rgba[i * 4 + 2])
        }
        return Photo(id: UUID().uuidString, width: w, height: h, pixels: pixels)
    }

    static func clipOverlay(_ reading: HistogramReading) -> UIImage {
        var rgba = [UInt8](repeating: 0, count: reading.clips.count * 4)
        for i in reading.clips.indices {
            if reading.clips[i] == Clip.shadow.rawValue {
                rgba[i * 4 + 2] = 128
                rgba[i * 4 + 3] = 128
            } else if reading.clips[i] == Clip.highlight.rawValue {
                rgba[i * 4] = 128
                rgba[i * 4 + 3] = 128
            }
        }
        let data = Data(rgba)
        let provider = CGDataProvider(data: data as CFData)!
        let cg = CGImage(
            width: reading.width, height: reading.height, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: reading.width * 4,
            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
            provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent
        )!
        return UIImage(cgImage: cg)
    }
}

extension UIColor {
    convenience init(hex: String) {
        let n = hex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        var value: UInt64 = 0
        Scanner(string: n).scanHexInt64(&value)
        self.init(red: CGFloat((value >> 16) & 255) / 255, green: CGFloat((value >> 8) & 255) / 255, blue: CGFloat(value & 255) / 255, alpha: 1)
    }
}
