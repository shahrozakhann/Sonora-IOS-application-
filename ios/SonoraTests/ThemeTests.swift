import SwiftUI
import UIKit
import XCTest
@testable import Sonora

final class ThemeTests: XCTestCase {
    private let dark = UITraitCollection(userInterfaceStyle: .dark)
    private let light = UITraitCollection(userInterfaceStyle: .light)

    func testAppearanceMapping() {
        XCTAssertNil(Appearance.system.colorScheme)
        XCTAssertEqual(Appearance.dark.colorScheme, .dark)
        XCTAssertEqual(Appearance.light.colorScheme, .light)
        XCTAssertEqual(Appearance.system.interfaceStyle, .unspecified)
        XCTAssertEqual(Appearance.dark.interfaceStyle, .dark)
        XCTAssertEqual(Appearance.light.interfaceStyle, .light)
        XCTAssertEqual(Appearance(rawValue: "light"), .light)
        XCTAssertEqual(Appearance.allCases.map(\.label), ["System", "Dark", "Light"])
    }

    func testBackgroundsFollowTheMode() {
        XCTAssertLessThan(luminance(UIColor.ink.resolvedColor(with: dark)), 0.01)
        XCTAssertGreaterThan(luminance(UIColor.ink.resolvedColor(with: light)), 0.99)
        XCTAssertLessThan(luminance(UIColor.panel.resolvedColor(with: dark)), 0.05)
        XCTAssertGreaterThan(luminance(UIColor.panel.resolvedColor(with: light)), 0.85)
    }

    /// Accent text and secondary text stay readable (WCAG AA, 4.5:1) on the background in both modes.
    func testTextContrast() {
        for traits in [dark, light] {
            let background = UIColor.ink.resolvedColor(with: traits)
            XCTAssertGreaterThanOrEqual(contrast(UIColor.neon.resolvedColor(with: traits), background), 4.5)
            XCTAssertGreaterThanOrEqual(contrast(UIColor.muted.resolvedColor(with: traits), background), 4.5)
        }
        // Black text on the neon fill (buttons, pills, play button).
        XCTAssertGreaterThanOrEqual(contrast(.black, UIColor.neonFill), 4.5)
    }

    private func luminance(_ color: UIColor) -> Double {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        color.getRed(&r, green: &g, blue: &b, alpha: &a)
        func channel(_ c: CGFloat) -> Double {
            let c = Double(c)
            return c <= 0.03928 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    private func contrast(_ a: UIColor, _ b: UIColor) -> Double {
        let (la, lb) = (luminance(a), luminance(b))
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}
