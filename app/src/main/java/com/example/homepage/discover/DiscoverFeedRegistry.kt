package com.example.homepage.discover

/**
 * Curated direct-from-device public RSS & Atom feeds from established publishers.
 * No Cloudflare Workers, no third-party proxy, and no proprietary backend:
 * VEYRA fetches only publisher-authorized syndication feeds, preserves publisher attribution,
 * displays only the headline + brief RSS snippet, and opens the original article URL in GeckoView.
 */
object DiscoverFeedRegistry {

    val allFeeds: List<DiscoverFeedSource> = listOf(
        // ==================== ENGLISH — TECHNOLOGY ====================
        DiscoverFeedSource(
            id = "en_tech_bbc",
            publisherName = "BBC News",
            publisherDomain = "bbc.co.uk",
            feedUrl = "https://feeds.bbci.co.uk/news/technology/rss.xml",
            category = DiscoverCategory.TECHNOLOGY,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "en_tech_verge",
            publisherName = "The Verge",
            publisherDomain = "theverge.com",
            feedUrl = "https://www.theverge.com/rss/index.xml",
            category = DiscoverCategory.TECHNOLOGY,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "en_tech_arstechnica",
            publisherName = "Ars Technica",
            publisherDomain = "arstechnica.com",
            feedUrl = "https://feeds.arstechnica.com/arstechnica/technology-lab",
            category = DiscoverCategory.TECHNOLOGY,
            language = DiscoverLanguage.ENGLISH
        ),

        // ==================== ENGLISH — INDIA ====================
        DiscoverFeedSource(
            id = "en_india_thehindu",
            publisherName = "The Hindu",
            publisherDomain = "thehindu.com",
            feedUrl = "https://www.thehindu.com/news/national/feeder/default.rss",
            category = DiscoverCategory.INDIA,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "en_india_toi",
            publisherName = "Times of India",
            publisherDomain = "timesofindia.indiatimes.com",
            feedUrl = "https://timesofindia.indiatimes.com/rssfeeds/-2128936835.cms",
            category = DiscoverCategory.INDIA,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),

        // ==================== ENGLISH — WORLD ====================
        DiscoverFeedSource(
            id = "en_world_bbc",
            publisherName = "BBC News",
            publisherDomain = "bbc.co.uk",
            feedUrl = "https://feeds.bbci.co.uk/news/world/rss.xml",
            category = DiscoverCategory.WORLD,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "en_world_guardian",
            publisherName = "The Guardian",
            publisherDomain = "theguardian.com",
            feedUrl = "https://www.theguardian.com/world/rss",
            category = DiscoverCategory.WORLD,
            language = DiscoverLanguage.ENGLISH
        ),

        // ==================== ENGLISH — BUSINESS ====================
        DiscoverFeedSource(
            id = "en_biz_bbc",
            publisherName = "BBC Business",
            publisherDomain = "bbc.co.uk",
            feedUrl = "https://feeds.bbci.co.uk/news/business/rss.xml",
            category = DiscoverCategory.BUSINESS,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "en_biz_mint",
            publisherName = "Livemint",
            publisherDomain = "livemint.com",
            feedUrl = "https://www.livemint.com/rss/markets",
            category = DiscoverCategory.BUSINESS,
            language = DiscoverLanguage.ENGLISH
        ),

        // ==================== ENGLISH — SCIENCE ====================
        DiscoverFeedSource(
            id = "en_sci_bbc",
            publisherName = "BBC Science",
            publisherDomain = "bbc.co.uk",
            feedUrl = "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml",
            category = DiscoverCategory.SCIENCE,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "en_sci_sciencedaily",
            publisherName = "ScienceDaily",
            publisherDomain = "sciencedaily.com",
            feedUrl = "https://www.sciencedaily.com/rss/top/science.xml",
            category = DiscoverCategory.SCIENCE,
            language = DiscoverLanguage.ENGLISH
        ),

        // ==================== ENGLISH — GAMING ====================
        DiscoverFeedSource(
            id = "en_game_ign",
            publisherName = "IGN",
            publisherDomain = "ign.com",
            feedUrl = "https://feeds.feedburner.com/ign/games-all",
            category = DiscoverCategory.GAMING,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "en_game_polygon",
            publisherName = "Polygon",
            publisherDomain = "polygon.com",
            feedUrl = "https://www.polygon.com/rss/index.xml",
            category = DiscoverCategory.GAMING,
            language = DiscoverLanguage.ENGLISH
        ),

        // ==================== ENGLISH — SPORTS ====================
        DiscoverFeedSource(
            id = "en_sport_bbc",
            publisherName = "BBC Sport",
            publisherDomain = "bbc.co.uk",
            feedUrl = "https://feeds.bbci.co.uk/sport/rss.xml",
            category = DiscoverCategory.SPORTS,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "en_sport_espn",
            publisherName = "ESPN",
            publisherDomain = "espn.com",
            feedUrl = "https://www.espn.com/espn/rss/news",
            category = DiscoverCategory.SPORTS,
            language = DiscoverLanguage.ENGLISH
        ),

        // ==================== ENGLISH — ENTERTAINMENT ====================
        DiscoverFeedSource(
            id = "en_ent_bbc",
            publisherName = "BBC Entertainment",
            publisherDomain = "bbc.co.uk",
            feedUrl = "https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml",
            category = DiscoverCategory.ENTERTAINMENT,
            language = DiscoverLanguage.ENGLISH,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "en_ent_variety",
            publisherName = "Variety",
            publisherDomain = "variety.com",
            feedUrl = "https://variety.com/feed/",
            category = DiscoverCategory.ENTERTAINMENT,
            language = DiscoverLanguage.ENGLISH
        ),

        // ==================== HINDI — INDIA & WORLD ====================
        DiscoverFeedSource(
            id = "hi_world_bbc",
            publisherName = "BBC News हिन्दी",
            publisherDomain = "bbc.com",
            feedUrl = "https://feeds.bbci.co.uk/hindi/rss.xml",
            category = DiscoverCategory.INDIA,
            language = DiscoverLanguage.HINDI,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "hi_world_nbt",
            publisherName = "नवभारत टाइम्स",
            publisherDomain = "navbharattimes.indiatimes.com",
            feedUrl = "https://navbharattimes.indiatimes.com/world/rssfeedsection/2279801.cms",
            category = DiscoverCategory.WORLD,
            language = DiscoverLanguage.HINDI,
            isTrendingFeed = true
        ),
        DiscoverFeedSource(
            id = "hi_tech_nbt",
            publisherName = "नवभारत टाइम्स टेक",
            publisherDomain = "navbharattimes.indiatimes.com",
            feedUrl = "https://navbharattimes.indiatimes.com/tech/rssfeedsection/20278469.cms",
            category = DiscoverCategory.TECHNOLOGY,
            language = DiscoverLanguage.HINDI
        ),
        DiscoverFeedSource(
            id = "hi_biz_nbt",
            publisherName = "नवभारत टाइम्स बिजनेस",
            publisherDomain = "navbharattimes.indiatimes.com",
            feedUrl = "https://navbharattimes.indiatimes.com/business/rssfeedsection/2279786.cms",
            category = DiscoverCategory.BUSINESS,
            language = DiscoverLanguage.HINDI
        ),
        DiscoverFeedSource(
            id = "hi_sport_nbt",
            publisherName = "नवभारत टाइम्स खेल",
            publisherDomain = "navbharattimes.indiatimes.com",
            feedUrl = "https://navbharattimes.indiatimes.com/sports/rssfeedsection/2279790.cms",
            category = DiscoverCategory.SPORTS,
            language = DiscoverLanguage.HINDI
        ),
        DiscoverFeedSource(
            id = "hi_ent_nbt",
            publisherName = "नवभारत टाइम्स मनोरंजन",
            publisherDomain = "navbharattimes.indiatimes.com",
            feedUrl = "https://navbharattimes.indiatimes.com/movie-masti/rssfeedsection/2279793.cms",
            category = DiscoverCategory.ENTERTAINMENT,
            language = DiscoverLanguage.HINDI
        )
    )

    fun selectFeedsFor(
        languages: Set<DiscoverLanguage>,
        categories: Set<DiscoverCategory>,
        includeTrendingExploration: Boolean = true
    ): List<DiscoverFeedSource> {
        val activeLangs = languages.ifEmpty { setOf(DiscoverLanguage.ENGLISH) }
        val activeCats = categories.ifEmpty { DiscoverCategory.entries.toSet() }

        val primary = allFeeds.filter { feed ->
            feed.language in activeLangs && feed.category in activeCats
        }
        if (!includeTrendingExploration) return primary

        val trendingFallback = allFeeds.filter { feed ->
            feed.language in activeLangs && feed.isTrendingFeed && feed !in primary
        }.take(4)

        return (primary + trendingFallback).distinctBy { it.id }
    }
}
