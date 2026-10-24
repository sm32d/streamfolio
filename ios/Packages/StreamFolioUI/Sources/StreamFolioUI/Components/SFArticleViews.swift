import SwiftUI
import StreamFolioCore
import StreamFolioTokens

// MARK: - Formatting

enum SFTime {
    /// "2 hr. ago"; empty when the feed gave no usable date.
    static func relative(_ article: Article, now: Date = .now) -> String {
        guard let date = article.publishedAt else { return "" }
        return min(date, now).formatted(.relative(presentation: .numeric, unitsStyle: .abbreviated))
    }
}

// MARK: - Avatar

/// Publisher badge: two-letter initials on a color picked deterministically from the name. It never
/// loads a favicon, so it is safe for link-only sources and keeps the app from calling third parties.
public struct SFPublisherAvatar: View {
    private let name: String
    private let size: Double

    public init(name: String, size: Double = 20) {
        self.name = name
        self.size = size
    }

    private static let palette: [Color] = [
        SFColor.primary, SFColor.secondary, SFColor.indigo, SFColor.teal, SFColor.violet, SFColor.amber, SFColor.coral, SFColor.green,
    ]

    private var initials: String {
        let words = name.split(whereSeparator: { !$0.isLetter && !$0.isNumber })
        let letters = words.count >= 2 ? [words[0].first, words[1].first] : Array(name.filter(\.isLetter).prefix(2)).map { Optional($0) }
        let text = letters.compactMap { $0 }.map(String.init).joined().uppercased()
        return text.isEmpty ? "?" : text
    }

    private var color: Color {
        // djb2: stable across launches (Swift's String.hashValue is randomized per process).
        let hash = name.unicodeScalars.reduce(UInt64(5381)) { ($0 &* 33) &+ UInt64($1.value) }
        return Self.palette[Int(hash % UInt64(Self.palette.count))]
    }

    public var body: some View {
        Text(initials)
            .font(.system(size: size * 0.42, weight: .bold, design: .rounded))
            .foregroundStyle(SFColor.onPrimary)
            .frame(width: size, height: size)
            .background(color, in: .circle)
            .accessibilityHidden(true)
    }
}

// MARK: - Row

/// A story in a list: thumbnail, headline, source and time, dimmed once read, with the number of
/// other publishers covering it. The same row serves Home, Search, Saved and widgets' previews.
public struct SFArticleRow: View {
    private let group: ArticleGroup
    private let isSaved: Bool

    public init(group: ArticleGroup, isSaved: Bool) {
        self.group = group
        self.isSaved = isSaved
    }

    public init(article: Article, isSaved: Bool) {
        self.init(group: ArticleGroup(primary: article), isSaved: isSaved)
    }

    public var body: some View {
        let article = group.primary
        HStack(alignment: .top, spacing: SFSpacing.s6) {
            SFThumbnail(article: article)
                .frame(width: SFSpacing.thumbLarge, height: SFSpacing.thumbLarge)
                .clipShape(.rect(cornerRadius: SFRadius.r16))
            VStack(alignment: .leading, spacing: SFSpacing.s3) {
                Text(article.title)
                    .font(SFFont.cardTitle)
                    .foregroundStyle(SFColor.onSurface)
                    .lineLimit(3)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                HStack(spacing: SFSpacing.s3) {
                    SFPublisherAvatar(name: article.sourceName, size: 18)
                    Text(article.sourceName)
                        .lineLimit(1)
                    let time = SFTime.relative(article)
                    if !time.isEmpty { Text("· \(time)").lineLimit(1) }
                    Spacer(minLength: 0)
                    if isSaved {
                        Image(systemName: "bookmark.fill").foregroundStyle(SFColor.primary).accessibilityLabel("Saved")
                    }
                }
                .font(SFFont.caption)
                .foregroundStyle(SFColor.textMuted)
                if !group.secondary.isEmpty {
                    Label("Also covered by \(group.secondary.count)", systemImage: "rectangle.stack")
                        .font(SFFont.caption)
                        .foregroundStyle(SFColor.primary)
                }
            }
        }
        .padding(SFSpacing.cardPadding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .sfCard()
        .opacity(article.isRead ? SFAlpha.readArticle : 1)
        .contentShape(.rect(cornerRadius: SFRadius.card))
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Trending card

/// Large lead-story card with a scrim so white text stays legible over any photo.
public struct SFTrendingCard: View {
    private let article: Article
    private let isSaved: Bool

    public init(article: Article, isSaved: Bool) {
        self.article = article
        self.isSaved = isSaved
    }

    public var body: some View {
        ZStack(alignment: .bottomLeading) {
            SFThumbnail(article: article, maxPointSize: 700, initialScale: 0.43)
            SFGradient.scrim
            VStack(alignment: .leading, spacing: SFSpacing.s4) {
                Text("Trending")
                    .font(SFFont.micro)
                    .foregroundStyle(SFColor.onPrimary)
                    .padding(.horizontal, SFSpacing.s5)
                    .padding(.vertical, SFSpacing.s2)
                    .sfGlassCapsuleProminent(interactive: false)
                Spacer(minLength: 0)
                Text(article.title)
                    .font(SFFont.sheetTitle)
                    .foregroundStyle(SFColor.onPrimary)
                    .lineLimit(3)
                HStack(spacing: SFSpacing.s3) {
                    SFPublisherAvatar(name: article.sourceName, size: 18)
                    Text(article.sourceName)
                    let time = SFTime.relative(article)
                    if !time.isEmpty { Text("· \(time)") }
                    Spacer(minLength: 0)
                    if isSaved { Image(systemName: "bookmark.fill").accessibilityLabel("Saved") }
                }
                .font(SFFont.caption)
                .foregroundStyle(SFColor.onPrimary.opacity(0.85))
            }
            .padding(SFSpacing.s8)
        }
        .frame(maxWidth: .infinity)
        .frame(height: 280)
        .clipShape(.rect(cornerRadius: SFRadius.hero))
        .contentShape(.rect(cornerRadius: SFRadius.hero))
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Thumbnail

/// An article's picture, or, when it has none, a gradient tile with the publisher's first letter
/// (Android's no-photo look). One implementation for every list, so what may be shown is decided
/// once: `ArticleCapabilities` keeps link-only publishers from ever requesting an image.
public struct SFThumbnail: View {
    private let url: URL?
    private let maxPointSize: CGFloat
    private let initial: String?
    private let initialScale: CGFloat

    public init(article: Article, maxPointSize: CGFloat = 300, initialScale: CGFloat = 0.33) {
        let allowed = ArticleCapabilities(for: article).showsThumbnail
        url = allowed ? Self.validURL(article.thumbnailUrl) : nil
        initial = article.sourceName.first.map(String.init) ?? "?"
        self.maxPointSize = maxPointSize
        self.initialScale = initialScale
    }

    /// A picture by URL only (collection covers), with no letter tile.
    public init(urlString: String?, maxPointSize: CGFloat = 300) {
        url = Self.validURL(urlString)
        initial = nil
        self.maxPointSize = maxPointSize
        initialScale = 0.33
    }

    private static func validURL(_ string: String?) -> URL? {
        guard let string, !string.isEmpty, string != "failed" else { return nil }
        return URL(string: string)
    }

    public var body: some View {
        #if canImport(UIKit)
        SFRemoteImage(url: url, maxPointSize: maxPointSize, initial: initial, initialScale: initialScale)
        #else
        SFGradient.thumbnailFallback.overlay { if let initial { SFThumbnailInitial(initial, scale: initialScale) } }
        #endif
    }
}

/// The publisher's letter, sized relative to its tile.
struct SFThumbnailInitial: View {
    private let text: String
    private let scale: CGFloat

    init(_ text: String, scale: CGFloat) {
        self.text = text
        self.scale = scale
    }

    var body: some View {
        GeometryReader { proxy in
            Text(text)
                .font(.system(size: min(proxy.size.width, proxy.size.height) * scale, weight: .bold))
                .foregroundStyle(SFColor.onPrimary)
                .frame(width: proxy.size.width, height: proxy.size.height)
        }
        .accessibilityHidden(true)
    }
}
