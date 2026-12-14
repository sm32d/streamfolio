package uk.sume.news

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import uk.sume.streamfolio.data.local.ALL_MIGRATIONS
import uk.sume.streamfolio.data.local.AppDatabase

/**
 * Runs the real migrations against the exported schemas (app/schemas, wired in as androidTest assets)
 * and checks that user data survives. Needs a device or emulator:
 * `./gradlew connectedDebugAndroidTest`.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    private fun insertV5Article(db: androidx.sqlite.db.SupportSQLiteDatabase, link: String, bookmarked: Int) {
        db.execSQL(
            "INSERT INTO articles (link, title, description, pubDate, sourceName, sourceUrl, category, " +
                "isBookmarked, isRead) VALUES ('$link', 'T', 'D', '2026-01-01', 'S', 'https://s.example/feed', " +
                "'World', $bookmarked, 0)"
        )
    }

    @Test
    fun migrate5To9_keepsArticlesAndMovesBookmarksIntoDefaultList() {
        helper.createDatabase(dbName, 5).apply {
            insertV5Article(this, "https://example.com/saved", bookmarked = 1)
            insertV5Article(this, "https://example.com/other", bookmarked = 0)
            execSQL("INSERT INTO custom_feeds (title, url, category) VALUES ('Feed', 'https://f.example/rss', 'Tech')")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 9, true, *ALL_MIGRATIONS)

        db.query("SELECT COUNT(*) FROM articles").use { c ->
            c.moveToFirst(); assertEquals(2, c.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM custom_feeds").use { c ->
            c.moveToFirst(); assertEquals(1, c.getInt(0))
        }
        db.query("SELECT name FROM bookmark_lists WHERE id = 1 AND isDefault = 1").use { c ->
            assertEquals(1, c.count); c.moveToFirst(); assertEquals("Saved", c.getString(0))
        }
        db.query("SELECT articleLink FROM article_bookmark_lists WHERE listId = 1").use { c ->
            assertEquals(1, c.count); c.moveToFirst(); assertEquals("https://example.com/saved", c.getString(0))
        }
    }

    @Test
    fun migrate5To6_createsPlaylistStateTable() {
        helper.createDatabase(dbName, 5).close()
        val db = helper.runMigrationsAndValidate(dbName, 6, true, *ALL_MIGRATIONS)
        db.query("SELECT COUNT(*) FROM tts_playlist_state").use { c ->
            c.moveToFirst(); assertEquals(0, c.getInt(0))
        }
    }

    @Test
    fun migrate8To9_addsGroupIdIndexAndKeepsRows() {
        helper.createDatabase(dbName, 8).apply {
            execSQL(
                "INSERT INTO articles (link, title, description, pubDate, sourceName, sourceUrl, category, " +
                    "isBookmarked, isRead) VALUES ('https://example.com/a', 'T', 'D', '2026-01-01', 'S', " +
                    "'https://s.example/feed', 'World', 0, 0)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(dbName, 9, true, *ALL_MIGRATIONS)
        db.query("SELECT COUNT(*) FROM articles").use { c ->
            c.moveToFirst(); assertEquals(1, c.getInt(0))
        }
        db.query("SELECT name FROM sqlite_master WHERE type='index' AND name='index_articles_groupId'").use { c ->
            assertEquals(1, c.count)
        }
    }
}
