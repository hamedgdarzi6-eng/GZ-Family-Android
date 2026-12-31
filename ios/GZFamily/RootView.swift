import SwiftUI
import UIKit

struct RootView: View {
    @EnvironmentObject private var store: FamilyStore
    var body: some View {
        Group {
            if !store.loggedIn { AuthView() }
            else if store.familyId.isEmpty { WaitingView() }
            else { FamilyHomeView() }
        }
        .tint(Color(red: 0.82, green: 0.65, blue: 0.27))
        .alert("پیام برنامه", isPresented: Binding(get: { !store.error.isEmpty }, set: { if !$0 { store.error = "" } })) {
            Button("باشه", role: .cancel) { store.error = "" }
        } message: { Text(store.error) }
    }
}

struct AuthView: View {
    @EnvironmentObject private var store: FamilyStore
    @State private var name = ""
    @State private var password = ""
    @State private var register = true
    var body: some View {
        ZStack {
            Color(red: 0.035, green: 0.035, blue: 0.04).ignoresSafeArea()
            VStack(spacing: 18) {
                ZStack { Circle().fill(Color.black).frame(width: 104,height: 104).overlay(Circle().stroke(Color(red:0.85,green:0.68,blue:0.3),lineWidth:4)); Text("GZ").font(.system(size:38,weight:.black)).foregroundStyle(Color(red:0.9,green:0.72,blue:0.35)) }
                Text("GZ Family").font(.largeTitle.bold()).foregroundStyle(.white)
                Text(register ? "ساخت حساب خانوادگی" : "ورود به خانواده").foregroundStyle(.white.opacity(0.75))
                if register { TextField("نام نمایشی شما",text:$name).textContentType(.name).textInputAutocapitalization(.words).textFieldStyle(.roundedBorder) }
                SecureField("رمز حساب / رمز مشترک خانواده",text:$password).textFieldStyle(.roundedBorder)
                Button { Task { await store.authenticate(name:name,password:password,register:register) } } label: {
                    HStack { if store.busy { ProgressView().tint(.black) }; Text(register ? "ساخت حساب" : "ورود").bold() }.frame(maxWidth:.infinity).padding().background(Color(red:0.85,green:0.68,blue:0.3)).foregroundStyle(.black).clipShape(RoundedRectangle(cornerRadius:14))
                }.disabled(store.busy || password.isEmpty || (register && name.trimmingCharacters(in:.whitespaces).isEmpty))
                Button(register ? "قبلاً حساب دارم؛ ورود" : "حساب ندارم؛ ثبت‌نام") { register.toggle() }.foregroundStyle(.white)
                Text("نسخهٔ آیفون GZ Family").font(.caption).foregroundStyle(.white.opacity(0.5))
            }.padding(28).frame(maxWidth:460)
        }
    }
}

struct WaitingView: View {
    @EnvironmentObject private var store: FamilyStore
    var body: some View {
        VStack(spacing:16) { Text("GZ Family").font(.largeTitle.bold()); Text(store.info.isEmpty ? "در انتظار عضویت در خانواده" : store.info); Button("بررسی دوباره") { Task { await store.loadFamily() } }; Button("خروج",role:.destructive) { store.logout() } }
            .padding()
    }
}

struct FamilyHomeView: View {
    @EnvironmentObject private var store: FamilyStore
    @State private var tab = 0
    var body: some View {
        TabView(selection:$tab) {
            ArchiveView().tabItem { Label("آرشیو",systemImage:"photo.on.rectangle.angled") }.tag(0)
            MusicView().tabItem { Label("موسیقی",systemImage:"music.note") }.tag(1)
            AccountView().tabItem { Label("حساب",systemImage:"person.crop.circle") }.tag(2)
        }
        .toolbarBackground(Color.black,for:.tabBar).toolbarBackground(.visible,for:.tabBar)
    }
}

struct ArchiveView: View {
    @EnvironmentObject private var store: FamilyStore
    var body: some View {
        NavigationStack {
            List(store.files) { file in
                FileRow(file:file)
            }.navigationTitle("آرشیو خانواده")
             .toolbar { ToolbarItem(placement:.topBarTrailing) { Button { Task { await store.refreshContent() } } label: { Image(systemName:"arrow.clockwise") } } }
             .overlay { if store.files.isEmpty { ContentUnavailableView("هنوز فایلی نیست",systemImage:"folder",description:Text("فایل‌های بارگذاری‌شدهٔ خانواده اینجا نمایش داده می‌شوند.")) } }
        }
    }
}

struct MusicView: View {
    @EnvironmentObject private var store: FamilyStore
    var body: some View {
        NavigationStack {
            List(store.tracks) { track in FileRow(file:track) }
                .navigationTitle("موسیقی خانواده")
                .toolbar { ToolbarItem(placement:.topBarTrailing) { Button { Task { await store.refreshContent() } } label: { Image(systemName:"arrow.clockwise") } } }
                .overlay { if store.tracks.isEmpty { ContentUnavailableView("هنوز آهنگی نیست",systemImage:"music.note",description:Text("آهنگ‌های خانواده اینجا نمایش داده می‌شوند.")) } }
        }
    }
}

struct FileRow: View {
    @EnvironmentObject private var store: FamilyStore
    let file: FamilyFile
    @State private var downloading = false
    var body: some View {
        HStack(spacing:12) {
            Image(systemName: icon).font(.title2).foregroundStyle(Color(red:0.82,green:0.65,blue:0.27)).frame(width:34)
            VStack(alignment:.leading,spacing:4) { Text(file.displayName).font(.body.weight(.medium)); Text(file.mime_type ?? "فایل خانوادگی").font(.caption).foregroundStyle(.secondary) }
            Spacer()
            if downloading { ProgressView() }
            else { Button { Task { await openFile() } } label: { Image(systemName:"arrow.down.circle").font(.title2) } }
        }.padding(.vertical,4)
    }
    private var icon: String {
        let m = file.mime_type ?? ""
        if m.hasPrefix("image/") { return "photo" }; if m.hasPrefix("video/") { return "video" }; if m.hasPrefix("audio/") { return "music.note" }; return "doc"
    }
    @MainActor private func openFile() async {
        downloading = true; defer { downloading = false }
        do { let url = try await store.signedURL(for:file); UIApplication.shared.open(url) }
        catch { store.error = error.localizedDescription }
    }
}

struct AccountView: View {
    @EnvironmentObject private var store: FamilyStore
    var body: some View {
        NavigationStack {
            Form {
                Section("حساب خانوادگی") { LabeledContent("نام",value:store.displayName); LabeledContent("شناسه خانواده",value:store.familyId); LabeledContent("نقش",value:store.role) }
                Section("نمایش") { Toggle("حالت روشن",isOn:$store.isLight) }
                Section { Button("خروج از حساب",role:.destructive) { store.logout() } }
            }.navigationTitle("حساب من")
        }
    }
}
