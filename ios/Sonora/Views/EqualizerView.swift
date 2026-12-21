import SwiftUI

struct EqualizerView: View {
    @Environment(EQSettings.self) private var eq

    var body: some View {
        @Bindable var eq = eq
        Form {
            Section {
                Toggle("Equalizer", isOn: $eq.enabled)
            }

            Section {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(EQSettings.presets) { p in
                            Button(p.name) { eq.apply(p) }
                                .buttonStyle(.bordered)
                                .tint(eq.presetName == p.name ? Color.accentColor : Color.secondary)
                        }
                    }
                    .padding(.vertical, 4)
                }
            } header: { Text("Presets") }

            Section {
                HStack(alignment: .bottom, spacing: 0) {
                    ForEach(EQSettings.frequencies.indices, id: \.self) { i in
                        BandSlider(
                            value: Binding(get: { eq.gains[i] }, set: { eq.setGain($0, band: i) }),
                            label: frequencyLabel(EQSettings.frequencies[i])
                        )
                        .frame(maxWidth: .infinity)
                    }
                }
                .frame(height: 230)
                .disabled(!eq.enabled)
                .opacity(eq.enabled ? 1 : 0.4)
            } header: { Text("10-band EQ (±12 dB)") } footer: {
                Text("Low and high bands are shelves; the rest are one-octave peaking filters.")
            }

            Section {
                VStack(alignment: .leading) {
                    HStack {
                        Text("Pre-gain")
                        Spacer()
                        Text("\(eq.preamp, specifier: "%+.1f") dB").monospacedDigit().foregroundStyle(.secondary)
                    }
                    Slider(value: $eq.preamp, in: -12...6, step: 0.5)
                }
                Toggle(isOn: $eq.autoHeadroom) {
                    VStack(alignment: .leading) {
                        Text("Auto headroom")
                        Text("Lowers gain by your largest boost (now \(eq.effectivePreamp, specifier: "%+.1f") dB total) so boosts don't clip.")
                            .font(.inter(12)).foregroundStyle(.secondary)
                    }
                }
                Toggle(isOn: $eq.clipProtection) {
                    VStack(alignment: .leading) {
                        Text("Clip protection")
                        Text("Apple's peak limiter catches any remaining overs.")
                            .font(.inter(12)).foregroundStyle(.secondary)
                    }
                }
            } header: { Text("Headroom") }
            .disabled(!eq.enabled)

            Section {
                Button("Reset to flat", role: .destructive) { eq.reset() }
            }
        }
        .navigationTitle("Equalizer")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func frequencyLabel(_ hz: Float) -> String {
        hz >= 1000 ? "\(Int(hz / 1000))k" : "\(Int(hz))"
    }
}

/// A vertical slider for one EQ band.
private struct BandSlider: View {
    @Binding var value: Float
    let label: String
    private let range = EQSettings.gainRange

    var body: some View {
        VStack(spacing: 6) {
            Text(String(format: "%+.0f", value)).font(.inter(11)).monospacedDigit().foregroundStyle(.secondary)
            GeometryReader { geo in
                let height = geo.size.height
                let fraction = CGFloat((value - range.lowerBound) / (range.upperBound - range.lowerBound))
                ZStack(alignment: .bottom) {
                    Capsule().fill(Color.primary.opacity(0.12)).frame(width: 4)
                    Rectangle().fill(Color.primary.opacity(0.25)).frame(width: 12, height: 1)
                        .offset(y: -height / 2)
                    Capsule().fill(Color.accentColor).frame(width: 4, height: max(0, height * fraction))
                    Circle().fill(Color.white).frame(width: 18, height: 18)
                        .shadow(color: .black.opacity(0.25), radius: 2, y: 1)
                        .offset(y: -(height * fraction) + 9)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .contentShape(Rectangle())
                .gesture(DragGesture(minimumDistance: 0).onChanged { g in
                    let f = 1 - min(max(g.location.y / height, 0), 1)
                    let raw = range.lowerBound + Float(f) * (range.upperBound - range.lowerBound)
                    value = (raw * 2).rounded() / 2 // 0.5 dB steps
                })
                .onTapGesture(count: 2) { value = 0 }
            }
            Text(label).font(.inter(11, .semibold))
        }
    }
}
