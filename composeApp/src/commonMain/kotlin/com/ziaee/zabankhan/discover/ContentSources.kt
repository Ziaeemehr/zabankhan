package com.ziaee.zabankhan.discover

import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.percentEncode
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText

sealed interface ContentSource { val id: String; val name: String }
data class NewsSource(override val id: String, override val name: String, val feedUrl: String, val categories: List<String> = listOf("all")) : ContentSource
data class WikiSource(
    override val id: String,
    override val name: String,
    val host: String,
    val api: String = "https://$host/w/api.php",
) : ContentSource {
    fun articleUrl(title: String): String = "https://$host/wiki/" + percentEncode(title.replace(' ', '_'))
}

/** All language-specific source endpoints live here. */
object ContentSources {
    val byLanguage: Map<String, List<ContentSource>> = mapOf(
        "fr" to listOf(
            NewsSource("rfi_facile", "RFI Français facile", "https://apis.fle.rfi.fr/products/get_product/fle_getpodcast_by_nid_author_rfi?token_application=applepodcast_fle&program.entrepriseId=WBMZ39-FLE-FR-20220627", listOf("all", "culture", "society")),
            NewsSource("france_info", "franceinfo", "https://www.francetvinfo.fr/titres.rss", listOf("all", "world", "europe", "politics", "culture", "science", "society", "economy", "sports")),
            WikiSource("vikidia", "Vikidia", "fr.vikidia.org"),
            WikiSource("wikisource", "Wikisource", "fr.wikisource.org"),
        ),
        "en" to listOf(
            NewsSource("voa", "VOA Learning English", "https://learningenglish.voanews.com/api/zkm-ql-vomx-tpej-rqi", listOf("all", "world", "culture", "science", "society", "economy")),
            NewsSource("bbc", "BBC News — World", "https://feeds.bbci.co.uk/news/world/rss.xml", listOf("all", "world", "europe", "politics", "culture", "science", "society", "economy", "sports")),
            NewsSource("storynory", "Storynory", "https://www.storynory.com/feeds/stories", listOf("all", "culture")),
            WikiSource("simple_wikipedia", "Simple English Wikipedia", "simple.wikipedia.org"),
            WikiSource("wikisource", "Wikisource", "en.wikisource.org"),
        ),
        Languages.GERMAN.code to listOf(
            NewsSource("dw", "Deutsche Welle", "https://rss.dw.com/xml/rss-de-all", listOf("all", "world", "europe", "politics", "culture", "science", "society", "economy")),
            NewsSource("tagesschau", "tagesschau", "https://www.tagesschau.de/infoservices/alle-meldungen-100~rss2.xml", listOf("all", "world", "europe", "politics", "culture", "science", "society", "economy", "sports")),
            WikiSource("klexikon", "Klexikon", "klexikon.zum.de", api = "https://klexikon.zum.de/api.php"),
            WikiSource("wikisource", "Wikisource", "de.wikisource.org"),
        ),
        Languages.SPANISH.code to listOf(
            NewsSource("dw_es", "DW Español", "https://rss.dw.com/xml/rss-sp-all", listOf("all", "world", "europe", "politics", "culture", "science", "society", "economy")),
            NewsSource("bbc_mundo", "BBC News Mundo", "https://feeds.bbci.co.uk/mundo/rss.xml", listOf("all", "world", "culture", "science", "society", "economy")),
            WikiSource("vikidia", "Vikidia", "es.vikidia.org"),
            WikiSource("wikipedia", "Wikipedia", "es.wikipedia.org"),
            WikiSource("wikisource", "Wikisource", "es.wikisource.org"),
        ),
        Languages.RUSSIAN.code to listOf(
            NewsSource("bbc_ru", "BBC Русская служба", "https://feeds.bbci.co.uk/russian/rss.xml", listOf("all", "world", "europe", "politics", "society", "economy")),
            NewsSource("dw_ru", "DW на русском", "https://rss.dw.com/xml/rss-ru-all", listOf("all", "world", "europe", "politics", "society", "economy")),
            NewsSource("euronews_ru", "Euronews", "https://ru.euronews.com/rss", listOf("all", "world", "europe", "politics", "society", "economy")),
            NewsSource("rbc", "РБК", "https://rssexport.rbc.ru/rbcnews/news/30/full.rss", listOf("all", "world", "europe", "politics", "society", "economy")),
            NewsSource("championat", "Чемпионат", "https://www.championat.com/rss/news/", listOf("all", "sports")),
            NewsSource("sport_express", "Спорт-Экспресс", "https://www.sport-express.ru/services/materials/news/se/", listOf("all", "sports")),
            NewsSource("gastronom", "Гастрономъ", "https://www.gastronom.ru/rss", listOf("all", "cooking")),
            NewsSource("vkusnyblog", "Вкусный блог", "https://vkusnyblog.ru/feed", listOf("all", "cooking")),
            NewsSource("dw_ru_culture", "DW Культура", "https://rss.dw.com/xml/rss-ru-cul", listOf("all", "culture")),
            NewsSource("colta", "Colta", "https://www.colta.ru/rss", listOf("all", "culture", "society")),
            NewsSource("nplus1", "N+1", "https://nplus1.ru/rss", listOf("all", "science")),
            NewsSource("naked_science", "Naked Science", "https://naked-science.ru/feed", listOf("all", "science")),
            NewsSource("34travel", "34travel", "https://34travel.me/rss", listOf("all", "culture", "society")),
            NewsSource("ecosphere", "Экосфера", "https://ecosphere.press/feed/", listOf("all", "science", "society")),
            WikiSource("wikipedia", "Wikipedia", "ru.wikipedia.org"),
            WikiSource("wikisource", "Wikisource", "ru.wikisource.org"),
        ),
        Languages.ITALIAN.code to listOf(
            NewsSource("ansa", "ANSA", "https://www.ansa.it/sito/ansait_rss.xml", listOf("all", "world", "europe", "politics", "society", "economy")),
            NewsSource("il_post", "Il Post", "https://www.ilpost.it/feed", listOf("all", "world", "politics", "culture", "society")),
            NewsSource("rai_news", "Rai News", "https://www.rainews.it/rss/tutti", listOf("all", "world", "europe", "politics", "society", "economy")),
            NewsSource("gazzetta", "La Gazzetta dello Sport", "https://www.gazzetta.it/dynamic-feed/rss/section/last.xml", listOf("all", "sports")),
            NewsSource("cucina_italiana", "La Cucina Italiana", "https://www.lacucinaitaliana.it/feed/rss", listOf("all", "cooking")),
            NewsSource("misya", "Misya", "https://www.misya.info/feed", listOf("all", "cooking")),
            NewsSource("ansa_cultura", "ANSA Cultura", "https://www.ansa.it/sito/notizie/cultura/cultura_rss.xml", listOf("all", "culture")),
            NewsSource("finestre_arte", "Finestre sull'Arte", "https://www.finestresullarte.info/rss", listOf("all", "culture")),
            NewsSource("focus", "Focus", "https://www.focus.it/rss", listOf("all", "science")),
            NewsSource("media_inaf", "Media INAF", "https://www.media.inaf.it/feed/", listOf("all", "science")),
            WikiSource("vikidia", "Vikidia", "it.vikidia.org"),
            WikiSource("wikipedia", "Wikipedia", "it.wikipedia.org"),
            WikiSource("wikisource", "Wikisource", "it.wikisource.org"),
        ),
    )
    /** Sources written for learners or children; the others use the full language. */
    private val easy = setOf("rfi_facile", "vikidia", "voa", "storynory", "simple_wikipedia", "klexikon")
    fun isEasy(source: ContentSource) = source.id in easy
    fun level(source: ContentSource) = if (isEasy(source)) "A2–B1" else "B2–C1"

    fun forLanguage(spec: LanguageSpec): List<ContentSource> = byLanguage[spec.code].orEmpty()
}

internal suspend fun HttpClient.contentGet(url: String): String {
    require(url.startsWith("https://")) { "Content requires HTTPS" }
    val response = get(url) { header("User-Agent", "Zabankhan/1.0 (https://github.com/Ziaeemehr/zabankhan)") }
    check(response.status.value in 200..299) { "Content request failed (${response.status.value})" }
    return response.bodyAsText()
}
