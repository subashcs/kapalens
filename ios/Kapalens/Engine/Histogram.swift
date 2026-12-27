import Foundation

enum Clip: UInt8 { case none = 0, shadow = 1, highlight = 2 }

struct HistogramReading {
    var red: [Int]
    var green: [Int]
    var blue: [Int]
    var clips: [UInt8]
    var width: Int
    var height: Int
}

enum Histogram {
    static func read(_ pixels: [UInt32], width: Int, height: Int) -> HistogramReading {
        var red = [Int](repeating: 0, count: 256)
        var green = [Int](repeating: 0, count: 256)
        var blue = [Int](repeating: 0, count: 256)
        var clips = [UInt8](repeating: 0, count: pixels.count)
        for i in pixels.indices {
            let p = pixels[i]
            let r = Int((p >> 16) & 255)
            let g = Int((p >> 8) & 255)
            let b = Int(p & 255)
            red[r] += 1; green[g] += 1; blue[b] += 1
            clips[i] = (r == 255 || g == 255 || b == 255) ? Clip.highlight.rawValue : (r == 0 || g == 0 || b == 0) ? Clip.shadow.rawValue : Clip.none.rawValue
        }
        return HistogramReading(red: red, green: green, blue: blue, clips: clips, width: width, height: height)
    }
}
