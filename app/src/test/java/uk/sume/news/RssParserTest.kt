package uk.sume.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.sume.streamfolio.data.network.RssParser
import java.io.File

class RssParserTest {

    private val parser = RssParser()

    private val rss2 = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
        <channel><title>Example Daily</title><link>https://example.com/</link>
        <item>
          <title>First headline</title>
          <link>https://example.com/a</link>
          <description><![CDATA[<p>Hello <b>world</b></p>]]></description>
          <pubDate>Fri, 23 Oct 2026 11:10:46 GMT</pubDate>
          <media:content url="https://example.com/a.jpg" medium="image"/>
        </item>
        <item>
          <title>Second headline</title>
          <link>https://example.com/b</link>
          <description>Plain text</description>
        </item>
        </channel></rss>
    """.trimIndent()

    private val atom = """
        <?xml version="1.0" encoding="utf-8"?>
        <feed xmlns="http://www.w3.org/2005/Atom">
          <title>Atom Blog</title>
          <entry>
            <title>Atom entry</title>
            <link href="https://blog.example.org/post-1"/>
            <updated>2026-10-23T11:10:46Z</updated>
            <summary>An atom summary</summary>
          </entry>
        </feed>
    """.trimIndent()

    @Test
    fun rss2_parsesItemsInOrder() {
        val articles = parser.parse(rss2, "World", feedUrl = "https://example.com/feed")
        assertEquals(listOf("First headline", "Second headline"), articles.map { it.title })
        assertEquals("https://example.com/a", articles[0].link)
        assertEquals("https://example.com/a.jpg", articles[0].thumbnailUrl)
        assertEquals("World", articles[0].category)
    }

    @Test
    fun rss2_stripsHtmlFromDescription() {
        val first = parser.parse(rss2, "World", feedUrl = "https://example.com/feed")[0]
        assertFalse(first.description.contains("<"))
        assertTrue(first.description.contains("Hello"))
        assertTrue(first.description.contains("world"))
    }

    @Test
    fun atom_usesHrefLinkAndSummary() {
        val articles = parser.parse(atom, "Tech", feedUrl = "https://blog.example.org/atom.xml")
        assertEquals(1, articles.size)
        assertEquals("Atom entry", articles[0].title)
        assertEquals("https://blog.example.org/post-1", articles[0].link)
        assertTrue(articles[0].description.contains("An atom summary"))
    }

    @Test
    fun emptyOrNonFeedInput_returnsNoArticles() {
        assertTrue(parser.parse("", "World").isEmpty())
        assertTrue(parser.parse("<html><body>Not a feed</body></html>", "World").isEmpty())
        assertTrue(parser.parse("this is not xml at all", "World").isEmpty())
    }

    @Test
    fun sitemapDocument_returnsNoArticles() {
        // mothership.sg/feed/ started serving a sitemap instead of RSS; it must not yield bogus items.
        val sitemap = """
            <?xml version="1.0" encoding="UTF-8"?>
            <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
              <url><loc>https://example.com/2026/12/story/</loc><lastmod>2026-12-11T18:37:48+08:00</lastmod></url>
            </urlset>
        """.trimIndent()
        assertTrue(parser.parse(sitemap, "Top Stories").isEmpty())
    }

    @Test
    fun truncatedFeed_keepsItemsParsedBeforeTheBreak() {
        val truncated = rss2.substringBefore("<item>\n  <title>Second") + "<item><title>Broken"
        val articles = parser.parse(truncated, "World", feedUrl = "https://example.com/feed")
        assertEquals(listOf("First headline"), articles.map { it.title })
    }

    @Test
    fun externalEntityInDoctype_isNotResolved() {
        val secret = File.createTempFile("xxe", ".txt").apply {
            writeText("TOP-SECRET-CONTENT")
            deleteOnExit()
        }
        val xxe = """
            <?xml version="1.0"?>
            <!DOCTYPE rss [<!ENTITY xxe SYSTEM "${secret.toURI()}">]>
            <rss version="2.0"><channel><title>T</title>
            <item><title>&xxe;</title><link>https://example.com/x</link></item>
            </channel></rss>
        """.trimIndent()
        val articles = parser.parse(xxe, "World", feedUrl = "https://example.com/feed")
        assertTrue(articles.none { it.title.contains("TOP-SECRET-CONTENT") || it.description.contains("TOP-SECRET-CONTENT") })
    }

    // ---- OPML ----

    private val opml = """
        <?xml version="1.0"?>
        <opml version="2.0"><head><title>x</title></head><body>
          <outline text="News">
            <outline type="rss" text="A" xmlUrl="https://a.example.com/feed"/>
            <outline type="rss" text="B" xmlUrl="https://b.example.com/rss"/>
          </outline>
          <outline type="rss" text="No url"/>
        </body></opml>
    """.trimIndent()

    @Test
    fun isOpml_detectsOpmlButNotRssOrAtom() {
        assertTrue(parser.isOpml(opml))
        assertFalse(parser.isOpml(rss2))
        assertFalse(parser.isOpml(atom))
    }

    @Test
    fun parseOpmlUrls_collectsNestedXmlUrls() {
        assertEquals(
            listOf("https://a.example.com/feed", "https://b.example.com/rss"),
            parser.parseOpmlUrls(opml)
        )
    }

    @Test
    fun sampleXmlFixtures_allParseToArticles() {
        val dir = listOf(File("../sample_xml"), File("sample_xml")).firstOrNull { it.isDirectory } ?: return
        val files = dir.listFiles { f -> f.extension == "xml" }.orEmpty()
        for (file in files) {
            // sample_xml/espn.xml is a 0-byte placeholder and ht.xml is a captured feed with no items.
            val text = file.readText()
            if (!text.contains("<item", ignoreCase = true) && !text.contains("<entry", ignoreCase = true)) continue
            val articles = parser.parse(text, "Test", feedUrl = "https://fixture.example/${file.name}")
            assertTrue("${file.name} should produce at least one article", articles.isNotEmpty())
        }
    }
}
