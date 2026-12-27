import Foundation

struct Rgb: Equatable {
    var r: Float
    var g: Float
    var b: Float
    static let zero = Rgb(r: 0, g: 0, b: 0)
    static let white = Rgb(r: 1, g: 1, b: 1)
}

struct Pt: Equatable {
    var x: Float
    var y: Float
}

struct Hsl: Equatable {
    var hue: Float = 0
    var sat: Float = 0
    var lum: Float = 0
}

enum Adj: String, CaseIterable {
    case exposure, contrast, highlights, shadows, warmth, tint, saturation, fade, sharpness, grain, vignette
    var label: String {
        switch self {
        case .exposure: return "Exposure"
        case .contrast: return "Contrast"
        case .highlights: return "Highlights"
        case .shadows: return "Shadows"
        case .warmth: return "Warmth"
        case .tint: return "Tint"
        case .saturation: return "Saturation"
        case .fade: return "Fade"
        case .sharpness: return "Sharpness"
        case .grain: return "Grain"
        case .vignette: return "Vignette"
        }
    }
    var signed: Bool {
        switch self {
        case .fade, .sharpness, .grain, .vignette: return false
        default: return true
        }
    }
}

struct Adjust: Equatable {
    var values: [Adj: Float] = Dictionary(uniqueKeysWithValues: Adj.allCases.map { ($0, Float(0)) })
    subscript(_ a: Adj) -> Float {
        get { values[a] ?? 0 }
        set { values[a] = newValue }
    }
}

enum Band: Int, CaseIterable {
    case red, orange, yellow, green, aqua, blue, purple, magenta
    var label: String { ["Red", "Orange", "Yellow", "Green", "Aqua", "Blue", "Purple", "Magenta"][rawValue] }
    var hue: Float { [0, 30, 58, 115, 178, 222, 272, 318][rawValue] }
}

enum Channel: Int, CaseIterable {
    case all, red, green, blue
    var label: String { ["RGB", "Red", "Green", "Blue"][rawValue] }
}

let straight: [Pt] = [Pt(x: 0, y: 0), Pt(x: 1, y: 1)]

enum Effect: String, CaseIterable {
    case none, glitch, split, vhs, leakWarm, leakRose
    var label: String {
        switch self {
        case .none: return "None"
        case .glitch: return "Glitch"
        case .split: return "RGB shift"
        case .vhs: return "VHS"
        case .leakWarm: return "Warm leak"
        case .leakRose: return "Rose leak"
        }
    }
}

enum Blend: String, CaseIterable {
    case screen, lighten, multiply, overlay
    var label: String { rawValue.capitalized }
}

struct PhotoFilter: Equatable, Identifiable {
    var id: String
    var label: String
    var sat: Float = 1
    var contrast: Float = 1
    var low: Rgb = .zero
    var high: Rgb = .white
    var mid: Rgb = .zero
    var shade: Rgb = .zero
    var light: Rgb = .zero
}

let filters: [PhotoFilter] = [
    PhotoFilter(id: "none", label: "Original"),
    PhotoFilter(id: "daylight", label: "Daylight", sat: 1.08, contrast: 1.05, mid: Rgb(r: 0.05, g: 0.045, b: 0.04)),
    PhotoFilter(id: "crisp", label: "Crisp", sat: 1.15, contrast: 1.18, mid: Rgb(r: -0.01, g: 0.01, b: 0.03)),
    PhotoFilter(id: "honey", label: "Honey", sat: 1.1, contrast: 1.05, mid: Rgb(r: 0.06, g: 0.025, b: -0.05), light: Rgb(r: 0.04, g: 0.02, b: -0.05)),
    PhotoFilter(id: "peach", label: "Peach", sat: 0.95, contrast: 0.96, low: Rgb(r: 0.05, g: 0.03, b: 0.03), mid: Rgb(r: 0.07, g: 0.02, b: 0.01), light: Rgb(r: 0.03, g: 0, b: -0.02)),
    PhotoFilter(id: "petal", label: "Petal", sat: 0.92, contrast: 0.95, low: Rgb(r: 0.06, g: 0.03, b: 0.06), mid: Rgb(r: 0.06, g: 0, b: 0.05), light: Rgb(r: 0.02, g: -0.02, b: 0.02)),
    PhotoFilter(id: "vivid", label: "Vivid", sat: 1.28, contrast: 1.22, mid: Rgb(r: -0.01, g: 0, b: 0.01)),
    PhotoFilter(id: "airy", label: "Airy", sat: 0.88, contrast: 0.9, low: Rgb(r: 0.04, g: 0.05, b: 0.06), mid: Rgb(r: 0.08, g: 0.08, b: 0.09), light: Rgb(r: -0.02, g: 0, b: 0.03)),
    PhotoFilter(id: "golden", label: "Golden", sat: 1.12, contrast: 1.08, mid: Rgb(r: 0.08, g: 0.04, b: -0.07), shade: Rgb(r: 0.03, g: 0.01, b: -0.02), light: Rgb(r: 0.06, g: 0.03, b: -0.06)),
    PhotoFilter(id: "reel100", label: "Reel 100", sat: 1.05, contrast: 1.1, low: Rgb(r: 0.03, g: 0.035, b: 0.045), high: Rgb(r: 1, g: 0.985, b: 0.95), shade: Rgb(r: -0.01, g: 0.01, b: 0.03)),
    PhotoFilter(id: "reel400", label: "Reel 400", sat: 0.9, contrast: 1.12, low: Rgb(r: 0.05, g: 0.06, b: 0.05), high: Rgb(r: 0.98, g: 0.97, b: 0.9), mid: Rgb(r: 0.02, g: 0.03, b: -0.02)),
    PhotoFilter(id: "matinee", label: "Matinee", contrast: 1.12, shade: Rgb(r: -0.05, g: 0.015, b: 0.06), light: Rgb(r: 0.07, g: 0.02, b: -0.06)),
    PhotoFilter(id: "faded", label: "Faded", sat: 0.72, contrast: 0.85, low: Rgb(r: 0.12, g: 0.12, b: 0.13), high: Rgb(r: 0.95, g: 0.94, b: 0.91)),
    PhotoFilter(id: "dusk", label: "Dusk", sat: 0.9, contrast: 1.02, low: Rgb(r: 0.06, g: 0.04, b: 0.1), mid: Rgb(r: 0.03, g: -0.02, b: 0.04), light: Rgb(r: 0.06, g: 0.01, b: -0.04)),
    PhotoFilter(id: "slide", label: "Slide", sat: 1.22, contrast: 1.16, low: Rgb(r: 0.02, g: 0.025, b: 0.03), high: Rgb(r: 0.98, g: 1, b: 1.02), shade: Rgb(r: -0.02, g: 0, b: 0.02), light: Rgb(r: 0.02, g: 0.01, b: -0.01)),
    PhotoFilter(id: "portrait", label: "Portrait", sat: 0.98, contrast: 0.94, low: Rgb(r: 0.04, g: 0.03, b: 0.03), mid: Rgb(r: 0.05, g: 0.03, b: 0.01), light: Rgb(r: 0.03, g: 0.015, b: -0.01)),
    PhotoFilter(id: "instant", label: "Instant", sat: 0.95, contrast: 0.92, low: Rgb(r: 0.1, g: 0.09, b: 0.08), high: Rgb(r: 1, g: 0.98, b: 0.92), mid: Rgb(r: 0.04, g: 0.02, b: -0.02), shade: Rgb(r: 0.02, g: 0.03, b: 0.04), light: Rgb(r: 0.03, g: 0.01, b: -0.03)),
    PhotoFilter(id: "harbor", label: "Harbor", sat: 0.78, contrast: 1.12, mid: Rgb(r: -0.06, g: -0.01, b: 0.04), shade: Rgb(r: -0.03, g: 0.01, b: 0.05)),
    PhotoFilter(id: "forest", label: "Forest", sat: 0.75, contrast: 1.08, low: Rgb(r: 0.02, g: 0.04, b: 0.03), mid: Rgb(r: -0.04, g: 0.01, b: -0.03), shade: Rgb(r: -0.02, g: 0.03, b: 0.01)),
    PhotoFilter(id: "ember", label: "Ember", sat: 1.05, contrast: 1.2, mid: Rgb(r: 0.03, g: -0.04, b: -0.09), shade: Rgb(r: 0.04, g: 0, b: -0.01), light: Rgb(r: 0.05, g: 0.02, b: -0.05)),
    PhotoFilter(id: "midnight", label: "Midnight", sat: 0.55, contrast: 1.2, low: Rgb(r: 0.01, g: 0.02, b: 0.06), mid: Rgb(r: -0.12, g: -0.08, b: -0.01), shade: Rgb(r: -0.01, g: 0, b: 0.06)),
    PhotoFilter(id: "fog", label: "Fog", sat: 0.7, contrast: 0.88, low: Rgb(r: 0.08, g: 0.09, b: 0.1), high: Rgb(r: 0.94, g: 0.95, b: 0.96), mid: Rgb(r: 0.02, g: 0.02, b: 0.03), shade: Rgb(r: -0.01, g: 0, b: 0.03)),
    PhotoFilter(id: "storm", label: "Storm", sat: 0.82, contrast: 1.18, mid: Rgb(r: -0.05, g: -0.03, b: 0.02), shade: Rgb(r: -0.02, g: 0, b: 0.04)),
    PhotoFilter(id: "attic", label: "Attic", sat: 0.7, contrast: 0.92, low: Rgb(r: 0.1, g: 0.07, b: 0.05), high: Rgb(r: 1, g: 0.95, b: 0.82), mid: Rgb(r: 0.05, g: 0.02, b: -0.03)),
    PhotoFilter(id: "cassette", label: "Cassette", sat: 1.2, contrast: 0.98, low: Rgb(r: 0.1, g: 0.03, b: 0.12), high: Rgb(r: 1, g: 0.96, b: 0.92), mid: Rgb(r: 0.03, g: -0.02, b: 0.04), light: Rgb(r: 0.04, g: 0, b: -0.03)),
    PhotoFilter(id: "sepia", label: "Sepia", sat: 0, low: Rgb(r: 0.09, g: 0.06, b: 0.03), high: Rgb(r: 1, g: 0.94, b: 0.8), mid: Rgb(r: 0.09, g: 0.01, b: -0.09)),
    PhotoFilter(id: "booth", label: "Booth", sat: 1.15, contrast: 1.05, low: Rgb(r: 0.08, g: 0.04, b: 0.02), high: Rgb(r: 1, g: 0.97, b: 0.88), shade: Rgb(r: 0.04, g: -0.01, b: -0.03), light: Rgb(r: 0.05, g: 0.02, b: -0.04)),
    PhotoFilter(id: "mono", label: "Mono", sat: 0, contrast: 1.05),
    PhotoFilter(id: "coal", label: "Coal", sat: 0, contrast: 1.5, mid: Rgb(r: -0.05, g: -0.05, b: -0.05)),
    PhotoFilter(id: "silver", label: "Silver", sat: 0, contrast: 0.88, low: Rgb(r: 0.09, g: 0.095, b: 0.105), high: Rgb(r: 0.96, g: 0.965, b: 0.97), mid: Rgb(r: 0.04, g: 0.04, b: 0.045)),
    PhotoFilter(id: "news", label: "News", sat: 0, contrast: 1.28, mid: Rgb(r: -0.02, g: -0.02, b: -0.02)),
    PhotoFilter(id: "paper", label: "Paper", sat: 0, contrast: 0.95, low: Rgb(r: 0.06, g: 0.055, b: 0.045), high: Rgb(r: 0.98, g: 0.96, b: 0.92), mid: Rgb(r: 0.03, g: 0.02, b: 0)),
]

let filterById = Dictionary(uniqueKeysWithValues: filters.map { ($0.id, $0) })
let contactFilters = ["none", "golden", "news", "cassette", "slide", "portrait", "instant", "harbor", "fog", "midnight", "ember", "paper"]

struct Look: Equatable {
    var filter: String = "none"
    var strength: Float = 1
    var adjust = Adjust()
    var hsl: [Hsl] = Array(repeating: Hsl(), count: Band.allCases.count)
    var curves: [[Pt]] = Array(repeating: straight, count: Channel.allCases.count)
    var effect: Effect = .none
    var effectAmount: Float = 0.6
    var blend: Blend = .screen
    var blendAmount: Float = 0.6
}
