#if os(iOS)
import SwiftUI
import UIKit
import WidgetKit

/// Alerts, menus and text cursors are drawn by iOS, which takes the colour from the window.
@MainActor
enum SystemTint {
    static func apply() {
        for w in UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).flatMap(\.windows) { w.tintColor = UIColor(Theme.accent) }
    }
}

/// Keeps the app icon and the widgets in the scheme you chose.
@MainActor
enum AppIcon {
    private static var changing = false
    static func match(again: Bool = true) {
        WidgetCenter.shared.reloadAllTimelines()
        let app = UIApplication.shared, want = Palette.current.palette.icon
        guard !changing, app.supportsAlternateIcons, app.applicationState != .background, app.alternateIconName != want else { return }
        changing = true
        AppRouter.shared.iconMessage = true         // until you tap OK (see AeonicApp)
        app.setAlternateIconName(want) { error in
            Task { @MainActor in
                changing = false
                if error != nil { AppRouter.shared.iconMessage = false }
                // iOS sometimes refuses while it's busy: try once more. Also catches a colour picked in the meantime.
                if error != nil { guard again else { return }; try? await Task.sleep(for: .seconds(1)) }
                if app.alternateIconName != Palette.current.palette.icon { match(again: error == nil) }
            }
        }
    }
}

/// Settings → Colours: five schemes, or any colour you like. Everything changes as you tap.
struct ColoursView: View {
    @AppStorage(Palette.key, store: Palette.store) private var chosen = Palette.all[0].id
    @State private var any = Color.white
    @State private var ready = false

    private var now: Palette { Palette.from(chosen) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                preview
                Text("Schemes").font(.headline).padding(.horizontal, 4)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12), count: 3), spacing: 12) {
                    ForEach(Palette.all) { p in tile(p) }
                }
                Text("Your own colour").font(.headline).padding(.horizontal, 4).padding(.top, 6)
                VStack(spacing: 16) {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 5), spacing: 14) {
                        ForEach(Palette.simple, id: \.hex) { c in dot(c.name, c.hex) }
                    }
                    Divider()
                    ColorPicker("Any colour", selection: $any, supportsOpacity: false)
                }
                .padding(16)
                .background(Theme.card, in: RoundedRectangle(cornerRadius: Theme.radius, style: .continuous))
                Text("The app icon changes too, and iOS tells you so. A colour from “Any colour” gets the closest icon. Graphs and categories keep their colours in every theme.")
                    .font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 4)
            }
            .padding(16)
        }
        .navigationTitle("Colours").navigationBarTitleDisplayMode(.inline)
        .screenBackground()
        .sensoryFeedback(.selection, trigger: chosen)
        .onAppear { any = Color(hex: now.main); DispatchQueue.main.async { ready = true } }
        .onChange(of: any) { _, c in if ready, let h = Self.hex(c), h != now.main { use(.own(h)) } }
        // The icon follows right after you pick. The short wait means trying a few colours in a row asks iOS only once.
        .task(id: chosen) {
            try? await Task.sleep(for: .seconds(0.7))
            if !Task.isCancelled { AppIcon.match() }
        }
        .onDisappear { AppIcon.match() }
    }

    private func use(_ p: Palette) {
        Palette.use(p)
        SystemTint.apply()
        withAnimation(Motion.spring) { chosen = p.id }
        if Self.hex(any) != p.main { any = Color(hex: p.main) }
    }

    static func hex(_ c: Color) -> UInt32? {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0
        guard UIColor(c).getRed(&r, green: &g, blue: &b, alpha: nil) else { return nil }
        return [r, g, b].reduce(0) { $0 << 8 | UInt32((min(1, max(0, $1)) * 255).rounded()) }
    }

    // MARK: Pieces

    private var preview: some View {
        HStack(spacing: 18) {
            AeonicLogo(ground: Theme.card).frame(width: 84, height: 84).id(chosen)
            VStack(alignment: .leading, spacing: 10) {
                Text(now.name).font(.title2.weight(.bold))
                HStack(spacing: 8) {
                    Text("Button").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.onAccent)
                        .padding(.horizontal, 14).frame(height: 34).background(Theme.accent, in: Capsule())
                    Image(systemName: "sparkles").font(.body.weight(.semibold)).foregroundStyle(Theme.accent)
                        .frame(width: 34, height: 34).background(Theme.cardRaised, in: Circle())
                }
            }
        }
        .padding(18).frame(maxWidth: .infinity)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: Theme.radius, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    private func tile(_ p: Palette) -> some View {
        let on = chosen == p.id
        return Button { use(p) } label: {
            VStack(spacing: 8) {
                ZStack {
                    ForEach(0..<LogoBar.count, id: \.self) { i in
                        LogoBar(index: i).fill(Color(hex: [p.light, p.main, p.deep][i]))
                            .overlay(LogoBar(index: i).stroke(.black, style: StrokeStyle(lineWidth: 1.2, lineJoin: .round)))
                    }
                }
                .frame(width: 52, height: 52)
                .frame(maxWidth: .infinity).padding(.vertical, 14)
                .background(.black, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(on ? Theme.accent : Color.primary.opacity(0.14), lineWidth: on ? 2.5 : 1))
                Text(p.name).font(.subheadline.weight(on ? .semibold : .regular)).foregroundStyle(on ? .primary : .secondary)
            }
        }
        .buttonStyle(.press).accessibilityAddTraits(on ? .isSelected : [])
    }

    private func dot(_ name: String, _ hex: UInt32) -> some View {
        let on = now.id == Palette.own(hex).id
        return Button { use(.own(hex)) } label: {
            Circle().fill(Color(hex: hex)).frame(width: 40, height: 40)
                .overlay { if on { Image(systemName: "checkmark").font(.body.weight(.bold)).foregroundStyle(.black) } }
                .frame(width: 48, height: 48)
        }
        .buttonStyle(.press).accessibilityLabel(name).accessibilityAddTraits(on ? .isSelected : [])
    }
}
#endif
