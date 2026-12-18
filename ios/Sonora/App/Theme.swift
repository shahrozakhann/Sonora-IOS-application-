import SwiftUI
import UIKit

// Pure black + electric neon green, Space Grotesk headings, Inter text (same look as Android).
extension Color {
    static let neon = Color(red: 198 / 255, green: 1, blue: 26 / 255)   // #C6FF1A
    static let ink = Color.black
    static let panel = Color(white: 0.05)                                  // #0D0D0D
    static let panelHigh = Color(white: 0.086)                             // #161616
    static let hairline = Color(white: 0.15)
    static let muted = Color(white: 0.56)
    // Older names used around the app.
    static let sonoraViolet = neon
    static let sonoraTeal = neon
}

extension UIColor {
    static let neon = UIColor(red: 198 / 255, green: 1, blue: 26 / 255, alpha: 1)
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
    /// UIKit parts SwiftUI doesn't style: navigation bar, tab bar, segmented pickers.
    @MainActor static func applyAppearance() {
        let titleFont = UIFont(name: "SpaceGrotesk-Medium", size: 17) ?? .systemFont(ofSize: 17, weight: .semibold)
        let largeFont = UIFont(name: "SpaceGrotesk-Bold", size: 34) ?? .systemFont(ofSize: 34, weight: .bold)
        let nav = UINavigationBarAppearance()
        nav.configureWithOpaqueBackground()
        nav.backgroundColor = .black
        nav.shadowColor = .clear
        nav.titleTextAttributes = [.font: titleFont, .foregroundColor: UIColor.white]
        nav.largeTitleTextAttributes = [.font: largeFont, .foregroundColor: UIColor.white]
        UINavigationBar.appearance().standardAppearance = nav
        UINavigationBar.appearance().scrollEdgeAppearance = nav
        UINavigationBar.appearance().compactAppearance = nav

        let tab = UITabBarAppearance()
        tab.configureWithOpaqueBackground()
        tab.backgroundColor = .black
        tab.shadowColor = UIColor(white: 0.15, alpha: 1)
        let tabFont = UIFont(name: "Inter-Medium", size: 11) ?? .systemFont(ofSize: 11, weight: .medium)
        for layout in [tab.stackedLayoutAppearance, tab.inlineLayoutAppearance, tab.compactInlineLayoutAppearance] {
            layout.selected.iconColor = .neon
            layout.selected.titleTextAttributes = [.foregroundColor: UIColor.neon, .font: tabFont]
            layout.normal.iconColor = UIColor(white: 0.56, alpha: 1)
            layout.normal.titleTextAttributes = [.foregroundColor: UIColor(white: 0.56, alpha: 1), .font: tabFont]
        }
        UITabBar.appearance().standardAppearance = tab
        UITabBar.appearance().scrollEdgeAppearance = tab

        let segment = UISegmentedControl.appearance()
        segment.selectedSegmentTintColor = .neon
        segment.setTitleTextAttributes([.foregroundColor: UIColor.black, .font: UIFont(name: "Inter-SemiBold", size: 13) as Any], for: .selected)
        segment.setTitleTextAttributes([.foregroundColor: UIColor.white, .font: UIFont(name: "Inter-Medium", size: 13) as Any], for: .normal)
    }
}

/// Neon pill used for section chips (Library sections, mood filters).
struct Pill: View {
    let title: String
    var systemImage: String? = nil
    var tint: Color = .neon
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let systemImage { Image(systemName: systemImage).foregroundStyle(selected ? Color.black : tint) }
                Text(title)
            }
            .font(.inter(14, .semibold))
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .foregroundStyle(selected ? Color.black : Color.white)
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
            Text(text).font(.grotesk(22, bold: true)).foregroundStyle(.white)
        }
        .textCase(nil)
    }
}
