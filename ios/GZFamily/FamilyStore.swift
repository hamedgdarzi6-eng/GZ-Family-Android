import Foundation
import SwiftUI
import Security

struct FamilyFile: Identifiable, Decodable {
    let id: String
    let storage_path: String
    let original_name: String?
    let title: String?
    let mime_type: String?
    let size_bytes: Int64?
    let uploaded_by: String?
    var displayName: String { original_name ?? title ?? "فایل خانوادگی" }
}

@MainActor
final class FamilyStore: ObservableObject {
    private let base = URL(string: "https://ctnlddlyjtlcpkqvfxxx.supabase.co")!
    private let key = "sb_publishable_Ku1Pq9-2y_h0_nNnH_hvtg_LGDxrqfC"
    @Published var accessToken = ""
    @Published var userId = ""
    @Published var displayName = ""
    @Published var familyId = ""
    @Published var role = "member"
    @Published var files: [FamilyFile] = []
    @Published var tracks: [FamilyFile] = []
    @Published var isLight = false
    @Published var busy = false
    @Published var error = ""
    @Published var info = ""
    @Published var loggedIn = false

    init() {
        if let token = Keychain.read("access_token"), !token.isEmpty {
            accessToken = token
            userId = Keychain.read("user_id") ?? ""
            displayName = Keychain.read("display_name") ?? ""
            Task { await loadFamily() }
        }
    }

    func authenticate(name: String, password: String, register: Bool) async {
        busy = true; error = ""
        defer { busy = false }
        do {
            let username = Keychain.read("username") ?? "gz_" + UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
            var body: [String: Any] = ["action": register ? "register" : "login", "username": username, "password": password]
            if register { body["display_name"] = name }
            let data = try await request("/functions/v1/gz-family-auth", method: "POST", body: body, authenticated: false)
            let session = try JSONSerialization.jsonObject(with: data) as? [String: Any] ?? [:]
            guard let token = session["access_token"] as? String,
                  let user = session["user"] as? [String: Any],
                  let id = user["id"] as? String else { throw APIError.message("پاسخ ورود معتبر نبود.") }
            accessToken = token; userId = id; displayName = name
            Keychain.save(username, key: "username"); Keychain.save(token, key: "access_token")
            Keychain.save(id, key: "user_id"); Keychain.save(name, key: "display_name")
            loggedIn = true
            await loadFamily()
        } catch { self.error = error.localizedDescription }
    }

    func loadFamily() async {
        guard !accessToken.isEmpty else { return }
        do {
            let data = try await request("/rest/v1/family_members?select=family_id,role,member_status,display_name&user_id=eq.\(userId)&limit=1", method: "GET")
            let rows = try JSONSerialization.jsonObject(with: data) as? [[String: Any]] ?? []
            guard let row = rows.first, let fid = row["family_id"] as? String else {
                loggedIn = true; info = "حساب فعال است؛ هنوز عضویت خانواده‌ای برای آن ثبت نشده."; return
            }
            familyId = fid; role = row["role"] as? String ?? "member"
            Keychain.save(fid, key: "family_id")
            await refreshContent()
            loggedIn = true
        } catch { error = error.localizedDescription; loggedIn = true }
    }

    func refreshContent() async {
        guard !familyId.isEmpty else { return }
        do {
            async let f: [FamilyFile] = getRows("/rest/v1/family_files?select=id,storage_path,original_name,mime_type,size_bytes,uploaded_by&family_id=eq.\(familyId)&order=created_at.desc")
            async let m: [FamilyFile] = getRows("/rest/v1/family_music_tracks?select=id,storage_path,title,mime_type,size_bytes,uploaded_by&family_id=eq.\(familyId)&order=created_at.desc")
            files = try await f; tracks = try await m
        } catch { error = error.localizedDescription }
    }

    func signedURL(for file: FamilyFile) async throws -> URL {
        let path = file.storage_path.split(separator: "/").map { String($0).addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? String($0) }.joined(separator: "/")
        let data = try await request("/storage/v1/object/sign/family-media/\(path)", method: "POST", body: ["expiresIn": 3600])
        let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any] ?? [:]
        guard let signed = obj["signedURL"] as? String else { throw APIError.message("لینک دریافت فایل ساخته نشد.") }
        return URL(string: signed.hasPrefix("http") ? signed : base.absoluteString + signed)!
    }

    private func getRows(_ path: String) async throws -> [FamilyFile] {
        let data = try await request(path, method: "GET")
        return try JSONDecoder().decode([FamilyFile].self, from: data)
    }

    private func request(_ path: String, method: String, body: [String: Any]? = nil, authenticated: Bool = true) async throws -> Data {
        var req = URLRequest(url: base.appendingPathComponent(path))
        req.httpMethod = method; req.timeoutInterval = 60
        req.setValue(key, forHTTPHeaderField: "apikey")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        if authenticated && !accessToken.isEmpty { req.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization") }
        if let body {
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let (data, response) = try await URLSession.shared.data(for: req)
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else {
            let detail = String(data: data, encoding: .utf8) ?? "خطای سرور"
            throw APIError.message("خطای سرور (\(status)): \(detail.prefix(180))")
        }
        return data
    }

    func logout() {
        ["access_token","user_id","display_name","family_id","username"].forEach { Keychain.delete($0) }
        accessToken = ""; userId = ""; displayName = ""; familyId = ""; files = []; tracks = []; loggedIn = false
    }
}

enum APIError: LocalizedError {
    case message(String)
    var errorDescription: String? { if case .message(let s) = self { return s }; return nil }
}

enum Keychain {
    static func save(_ value: String, key: String) {
        let data = Data(value.utf8); delete(key)
        let query: [String: Any] = [kSecClass as String:kSecClassGenericPassword,kSecAttrAccount as String:key,kSecValueData as String:data]
        SecItemAdd(query as CFDictionary, nil)
    }
    static func read(_ key: String) -> String? {
        let q: [String: Any] = [kSecClass as String:kSecClassGenericPassword,kSecAttrAccount as String:key,kSecReturnData as String:true,kSecMatchLimit as String:kSecMatchLimitOne]
        var result: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary, &result) == errSecSuccess, let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }
    static func delete(_ key: String) {
        SecItemDelete([kSecClass as String:kSecClassGenericPassword,kSecAttrAccount as String:key] as CFDictionary)
    }
}
