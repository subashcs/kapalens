import Foundation

enum CartoonClient {
    struct GradioSource {
        var root: String
        var api: String
        var endpoint: String
        var payload: (Any) -> [Any]
    }

    enum Source {
        case gradio(GradioSource)
        case predict(String)
    }

    static let sources: [Source] = [
        .gradio(GradioSource(root: "https://tandrima16-anime-style-converter.hf.space", api: "/gradio_api", endpoint: "animegan_convert") { file in [file, "🎭 Paprika (Satoshi Kon)"] }),
        .gradio(GradioSource(root: "https://yangyyyy-cartoonize.hf.space", api: "", endpoint: "transfer") { file in [file, "Kon Satoshi"] }),
        .gradio(GradioSource(root: "https://tandrima16-anime-style-converter.hf.space", api: "/gradio_api", endpoint: "animegan_convert") { file in [file, "🌸 Shinkai (Your Name)"] }),
        .gradio(GradioSource(root: "https://tandrima16-anime-style-converter.hf.space", api: "/gradio_api", endpoint: "animegan_convert") { file in [file, "🍃 Hayao (Ghibli)"] }),
        .gradio(GradioSource(root: "https://yangyyyy-cartoonize.hf.space", api: "", endpoint: "transfer") { file in [file, "Hayao"] }),
        .predict("https://thankgod-anime-gan.hf.space"),
        .gradio(GradioSource(root: "https://sfxuchk-cartoonizer.hf.space", api: "/gradio_api", endpoint: "cartoonize_process") { file in [file, 8] }),
    ]

    static func cartoonize(jpeg: Data, progress: @escaping (String) -> Void) async -> Data? {
        for (i, source) in sources.enumerated() {
            progress("Trying cartoon model \(i + 1) of \(sources.count)")
            if let data = await run(source, jpeg: jpeg), looksLikeImage(data) { return data }
        }
        return nil
    }

    private static func run(_ source: Source, jpeg: Data) async -> Data? {
        switch source {
        case .gradio(let gradio):
            return await runGradio(gradio, jpeg: jpeg)
        case .predict(let root):
            return await runPredict(root, jpeg: jpeg)
        }
    }

    private static func runGradio(_ source: GradioSource, jpeg: Data) async -> Data? {
        guard let path = await upload(source.root, api: source.api, jpeg: jpeg) else { return nil }
        let file: [String: Any] = ["path": path, "orig_name": "photo.jpg", "meta": ["_type": "gradio.FileData"]]
        guard let started = await postJSON("\(source.root)\(source.api)/call/\(source.endpoint)", ["data": source.payload(file)]),
              let event = (try? JSONSerialization.jsonObject(with: started) as? [String: Any])?["event_id"] as? String
        else { return nil }
        guard let sse = await get("\(source.root)\(source.api)/call/\(source.endpoint)/\(event)"),
              let text = String(data: sse, encoding: .utf8),
              let line = text.split(separator: "\n").first(where: { $0.hasPrefix("data:") && text.contains("event: complete") })
        else { return nil }
        let payload = line.dropFirst(5).trimmingCharacters(in: .whitespaces)
        guard let json = try? JSONSerialization.jsonObject(with: Data(payload.utf8)) else { return nil }
        return await firstImage(json, root: source.root, api: source.api)
    }

    private static func runPredict(_ root: String, jpeg: Data) async -> Data? {
        let dataUrl = "data:image/jpeg;base64," + jpeg.base64EncodedString()
        guard let response = await postJSON("\(root)/api/predict", ["data": [dataUrl], "fn_index": 0]),
              let json = try? JSONSerialization.jsonObject(with: response) as? [String: Any],
              let image = (json["data"] as? [Any])?.first as? String,
              image.hasPrefix("data:image"),
              let comma = image.firstIndex(of: ",")
        else { return nil }
        let encoded = String(image[image.index(after: comma)...])
        return Data(base64Encoded: encoded).flatMap { looksLikeImage($0) ? $0 : nil }
    }

    private static func upload(_ root: String, api: String, jpeg: Data) async -> String? {
        let boundary = "Kapalens\(UUID().uuidString)"
        var body = Data()
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"files\"; filename=\"photo.jpg\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: image/jpeg\r\n\r\n".data(using: .utf8)!)
        body.append(jpeg)
        body.append("\r\n--\(boundary)--\r\n".data(using: .utf8)!)
        var request = URLRequest(url: URL(string: "\(root)\(api)/upload")!)
        request.httpMethod = "POST"
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        request.httpBody = body
        request.timeoutInterval = 40
        guard let (data, response) = try? await URLSession.shared.data(for: request),
              (response as? HTTPURLResponse)?.statusCode ?? 0 < 300,
              let path = (try? JSONSerialization.jsonObject(with: data) as? [String])?.first
        else { return nil }
        return path
    }

    private static func postJSON(_ url: String, _ object: Any) async -> Data? {
        var request = URLRequest(url: URL(string: url)!)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try? JSONSerialization.data(withJSONObject: object)
        request.timeoutInterval = 90
        guard let (data, response) = try? await URLSession.shared.data(for: request),
              (response as? HTTPURLResponse)?.statusCode ?? 0 < 300 else { return nil }
        return data
    }

    private static func get(_ url: String) async -> Data? {
        var request = URLRequest(url: URL(string: url)!)
        request.timeoutInterval = 120
        guard let (data, response) = try? await URLSession.shared.data(for: request),
              (response as? HTTPURLResponse)?.statusCode ?? 0 < 300 else { return nil }
        return data
    }

    private static func firstImage(_ node: Any, root: String, api: String) async -> Data? {
        if let text = node as? String {
            if text.hasPrefix("data:image"), let comma = text.firstIndex(of: ",") {
                return Data(base64Encoded: String(text[text.index(after: comma)...])).flatMap { looksLikeImage($0) ? $0 : nil }
            }
            if text.hasPrefix("https://"), let data = await get(text), looksLikeImage(data) { return data }
            if text.hasPrefix("/") { return await fileBytes(root: root, api: api, path: text) }
            return nil
        }
        if let array = node as? [Any] {
            for item in array { if let found = await firstImage(item, root: root, api: api) { return found } }
        }
        if let dict = node as? [String: Any] {
            if let url = dict["url"] as? String, url.hasPrefix("https://"), let data = await get(url), looksLikeImage(data) { return data }
            if let path = dict["path"] as? String, path.hasPrefix("/") { if let data = await fileBytes(root: root, api: api, path: path) { return data } }
            for value in dict.values { if let found = await firstImage(value, root: root, api: api) { return found } }
        }
        return nil
    }

    private static func fileBytes(root: String, api: String, path: String) async -> Data? {
        for prefix in ["\(root)/gradio_api/file=", "\(root)/file=", "\(root)/ca/file=", "\(root)\(api)/file="] {
            if let data = await get(prefix + path), looksLikeImage(data) { return data }
        }
        return nil
    }

    private static func looksLikeImage(_ bytes: Data) -> Bool {
        guard bytes.count >= 32 else { return false }
        let b = [UInt8](bytes.prefix(4))
        let jpeg = b[0] == 0xFF && b[1] == 0xD8
        let png = b[0] == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
        let webp = b[0] == 0x52 && b[1] == 0x49 && b[2] == 0x46 && b[3] == 0x46
        let gif = b[0] == 0x47 && b[1] == 0x49 && b[2] == 0x46
        return jpeg || png || webp || gif
    }
}
