import SwiftUI
import StreamFolioTokens

/// Home's quick filter: one round badge per publisher in the current category; tap one to show only
/// its stories, tap it again (or change category) to clear. Port of Android's "Publishers" carousel.
public struct SFPublisherFilter: View {
    private let publishers: [String]
    @Binding private var selection: String?

    public init(publishers: [String], selection: Binding<String?>) {
        self.publishers = publishers
        self._selection = selection
    }

    public var body: some View {
        ScrollView(.horizontal) {
            HStack(spacing: SFSpacing.s8) {
                ForEach(publishers, id: \.self) { name in
                    let isSelected = selection == name
                    Button {
                        withAnimation(.smooth) { selection = isSelected ? nil : name }
                    } label: {
                        VStack(spacing: SFSpacing.s2) {
                            SFPublisherAvatar(name: name, size: 44)
                                .padding(SFSpacing.s3)
                                .background(SFColor.surfaceVariant.opacity(0.5), in: .circle)
                                .overlay {
                                    Circle().strokeBorder(isSelected ? SFColor.primary : SFColor.border, lineWidth: 2)
                                }
                            Text(name)
                                .font(SFFont.caption)
                                .foregroundStyle(SFColor.textSecondary)
                                .lineLimit(1)
                        }
                        .frame(width: 64)
                        .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(name)
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                }
            }
            .padding(.horizontal, SFSpacing.gutter)
            .padding(.vertical, SFSpacing.s4)
        }
        .scrollIndicators(.hidden)
    }
}
