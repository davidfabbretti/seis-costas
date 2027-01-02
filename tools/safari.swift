// Prueba con el motor de Safari (solo en macOS): entrar a una sala después de pasar por «Cómo se juega».
// Al volver atrás, Safari repone los campos del formulario y vaciaba el código de la sala.
// Uso: swift tools/safari.swift <url> <códigoTV>   (crea una sala: usarlo contra un servidor de prueba)
import AppKit
import WebKit

let base = CommandLine.arguments[1], pairing = CommandLine.arguments[2]
func post(_ path: String, _ body: [String: String], _ token: String = "") async throws -> [String: Any] {
    var r = URLRequest(url: URL(string: base + path)!)
    r.httpMethod = "POST"; r.httpBody = try JSONSerialization.data(withJSONObject: body)
    r.setValue("application/json", forHTTPHeaderField: "content-type"); r.setValue("Bearer " + token, forHTTPHeaderField: "authorization")
    return try JSONSerialization.jsonObject(with: try await URLSession.shared.data(for: r).0) as! [String: Any]
}
func finish(_ error: String?) -> Never { print(error.map { "FALLA: " + $0 } ?? "OK"); exit(error == nil ? 0 : 1) }

@MainActor func run() async throws {
    let config = WKWebViewConfiguration(); config.websiteDataStore = .nonPersistent()
    let web = WKWebView(frame: NSRect(x: 0, y: 0, width: 390, height: 844), configuration: config)
    func ev(_ js: String) async -> Any? { try? await web.evaluateJavaScript("(()=>{\(js)})()") }
    func until(_ js: String, _ what: String) async throws {
        for _ in 0..<100 { if await ev("return !!(\(js))") as? Bool == true { return }; try await Task.sleep(nanoseconds: 80_000_000) }
        finish("no apareció \(what): \(await ev("return document.body.innerText") ?? "")")
    }
    let help = "document.querySelector('a.button').click();return 1", form = "document.querySelector('#name')", rules = "document.querySelector('.rules')"
    let tv = try await post("/api/tv/pair", ["code": pairing])["tvToken"] as! String
    let room = try await post("/api/games", [:], tv)["joinCode"] as! String

    // Con el enlace del QR.
    web.load(URLRequest(url: URL(string: base + "/j/" + room)!)); try await until(form, "la entrada")
    _ = await ev(help); try await until(rules, "las instrucciones"); _ = await ev(help); try await until(form, "la entrada al volver")
    _ = await ev("document.querySelector('#name').value='Safari';document.querySelector('#guest').click();return 1")
    try await until("document.querySelector('.hand')", "la mano")

    // Sin enlace, con el código y el nombre ya escritos: cada campo conserva lo suyo o queda vacío.
    _ = await ev("localStorage.clear();return 1")
    web.load(URLRequest(url: URL(string: base + "/")!)); try await until("document.querySelector('#code')", "el campo del código")
    _ = await ev("document.querySelector('#code').value='\(room)';document.querySelector('#name').value='Otro';return 1")
    _ = await ev(help); try await until(rules, "las instrucciones"); _ = await ev(help); try await until("document.querySelector('#code')", "el campo del código al volver")
    let got = await ev("return document.querySelector('#code').value+'|'+document.querySelector('#name').value") as? String ?? ""
    print("Campos al volver:", got)
    let parts = got.components(separatedBy: "|")
    if !["", room].contains(parts[0]) || !["", "Otro"].contains(parts[1]) { finish("los campos se mezclaron") }
    finish(nil)
}
NSApplication.shared.setActivationPolicy(.prohibited)
Task { @MainActor in do { try await run() } catch { finish("\(error)") } }
NSApplication.shared.run()
