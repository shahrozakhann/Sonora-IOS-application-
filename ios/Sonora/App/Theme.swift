import SwiftUI
import UIKit

// Dark: pure black + electric neon green. Light: white + the same neon on fills, deep green for text.
// Space Grotesk headings, Inter text (same look as Android).
extension UIColor {
    /// One color for dark mode, another for light mode.
    static func sonora(dark: UIColor, light: UIColor) -> UIColor {
        UIColor { $0.userInterfaceStyle == .dark ? dark : light }
    }
    private static func hex(_ v: UInt32) -> UIColor {
        UIColor(red: CGFloat(v >> 16 & 0xFF) / 255, green: CGFloat(v >> 8 & 0xFF) / 255, blue: CGFloat(v & 0xFF) / 255, alpha: 1)
    }

    /// Solid neon (#C6FF1A) in both modes. Put black text or icons on it.
    static let neonFill = hex(0xC6FF1A)
    /// Accent for text, icons and tints: neon on black, deep green (#447A00) on white so it stays readable.
    static let neon = sonora(dark: neonFill, light: hex(0x447A00))
    static let ink = sonora(dark: .black, light: .white)
    static let panel = sonora(dark: hex(0x0D0D0D), light: hex(0xF5F5F1))
    static let panelHigh = sonora(dark: hex(0x161616), light: hex(0xEEEEE9))
    static let hairline = sonora(dark: hex(0x262626), light: hex(0xD6D6D0))
    static let muted = sonora(dark: hex(0x8E8E8E), light: hex(0x5F5F5F))
}

extension Color {
    static let neon = Color(uiColor: .neon)
    static let neonFill = Color(uiColor: .neonFill)
    static let ink = Color(uiColor: .ink)
    static let panel = Color(uiColor: .panel)
    static let panelHigh = Color(uiColor: .panelHigh)
    static let hairline = Color(uiColor: .hairline)
    static let muted = Color(uiColor: .muted)
    // Older names used around the app.
    static let sonoraViolet = neon
    static let sonoraTeal = neon
}

extension Appearance {
    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .dark: return .dark
        case .light: return .light
        }
    }
    var interfaceStyle: UIUserInterfaceStyle {
        switch self {
        case .system: return .unspecified
        case .dark: return .dark
        case .light: return .light
        }
    }
}

extension Font {
    /// Space Grotesk (headings). Scales with Dynamic Type.
    static func grotesk(_ size: CGFloat, bold: Bool = false) -> Font {
        .custom(bold ? "SpaceGrotesk-Bold" : "SpaceGrotesk-Medium", size: size, relativeTo: size >= 22 ? .title : .headline)
    }

    /// Inter (body text). Scales with Dynamic Type.
    static func inter(_ size: CGFloat, _ weight: Font.Weight = .regular) -> Font {
        let name: String
        switch weight {
        case .semibold, .bold, .heavy, .black: name = "Inter-SemiBold"
        case .medium: name = "Inter-Medium"
        default: name = "Inter-Regular"
        }
        return .custom(name, size: size, relativeTo: size <= 12 ? .caption : .body)
    }
}

enum Theme {
    /// Applies the chosen look to every window, sheets and UIKit bars included.
    /// (preferredColorScheme alone doesn't always go back to "follow the phone" without a relaunch.)
    @MainActor static func apply(_ appearance: Appearance) {
        for scene in UIApplication.shared.connectedScenes {
            guard let scene = scene as? UIWindowScene else { continue }
            for window in scene.windows { window.overrideUserInterfaceStyle = appearance.interfaceStyle }
        }
    }

    /// UIKit parts SwiftUI doesn't style: navigation bar, tab bar, segmented pickers.
    @MainActor static func applyAppearance() {
        let titleFont = UIFont(name: "SpaceGrotesk-Medium", size: 17) ?? .systemFont(ofSize: 17, weight: .semibold)
        let largeFont = UIFont(name: "SpaceGrotesk-Bold", size: 34) ?? .systemFont(ofSize: 34, weight: .bold)
        let nav = UINavigationBarAppearance()
        nav.configureWithOpaqueBackground()
        nav.backgroundColor = .ink
        nav.shadowColor = .clear
        nav.titleTextAttributes = [.font: titleFont, .foregroundColor: UIColor.label]
        nav.largeTitleTextAttributes = [.font: largeFont, .foregroundColor: UIColor.label]
        UINavigationBar.appearance().standardAppearance = nav
        UINavigationBar.appearance().scrollEdgeAppearance = nav
        UINavigationBar.appearance().compactAppearance = nav

        let tab = UITabBarAppearance()
        tab.configureWithOpaqueBackground()
        tab.backgroundColor = .ink
        tab.shadowColor = .hairline
        let tabFont = UIFont(name: "Inter-Medium", size: 11) ?? .systemFont(ofSize: 11, weight: .medium)
        for layout in [tab.stackedLayoutAppearance, tab.inlineLayoutAppearance, tab.compactInlineLayoutAppearance] {
            layout.selected.iconColor = .neon
            layout.selected.titleTextAttributes = [.foregroundColor: UIColor.neon, .font: tabFont]
            layout.normal.iconColor = .muted
            layout.normal.titleTextAttributes = [.foregroundColor: UIColor.muted, .font: tabFont]
        }
        UITabBar.appearance().standardAppearance = tab
        UITabBar.appearance().scrollEdgeAppearance = tab

        let segment = UISegmentedControl.appearance()
        segment.selectedSegmentTintColor = .neonFill
        segment.setTitleTextAttributes([.foregroundColor: UIColor.black, .font: UIFont(name: "Inter-SemiBold", size: 13) as Any], for: .selected)
        segment.setTitleTextAttributes([.foregroundColor: UIColor.label, .font: UIFont(name: "Inter-Medium", size: 13) as Any], for: .normal)
    }
}

/// Neon pill used for section chips (Library sections, mood filters).
struct Pill: View {
    let title: String
    var systemImage: String? = nil
    var tint: Color = .neonFill
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let systemImage { Image(systemName: systemImage).foregroundStyle(selected ? Color.black : (tint == .neonFill ? Color.neon : tint)) }
                Text(title)
            }
            .font(.inter(14, .semibold))
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .foregroundStyle(selected ? Color.black : Color.primary)
            .background(selected ? tint : Color.clear, in: Capsule())
            .overlay(Capsule().stroke(selected ? Color.clear : Color.hairline, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }
}

/// Small section heading with a neon bar, like Android.
struct NeonHeader: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        HStack(spacing: 10) {
            RoundedRectangle(cornerRadius: 2).fill(Color.neon).frame(width: 4, height: 20)
            Text(text).font(.grotesk(22, bold: true)).foregroundStyle(.primary)
        }
        .textCase(nil)
    }
}
