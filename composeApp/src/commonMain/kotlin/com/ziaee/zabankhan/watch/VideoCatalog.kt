package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.lang.*
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.decodeURLPart
import kotlinx.serialization.json.*

/** Permanent channel IDs keep suggestions valid when a channel renames its handle.
 * [description] is keyed by interface language ("en", "fr", "fa"); [level] is a CEFR range such as "A2–B1". */
data class VideoChannel(val channelId: String, val title: String, val level: String? = null, val description: Map<String, String> = emptyMap(), val category: String = "education", val personal: Boolean = false)
private fun d(en: String, fr: String, fa: String) = mapOf("en" to en, "fr" to fr, "fa" to fa)
data class ChannelVideo(val videoId: String, val title: String, val published: String, val thumbnail: String)

object VideoCatalog {
    fun channels(lang: LanguageSpec): List<VideoChannel> = when (lang.code) {
        Languages.FRENCH.code -> frenchChannels
        Languages.ENGLISH.code -> englishChannels
        Languages.GERMAN.code -> germanChannels
        Languages.SPANISH.code -> spanishChannels
        Languages.ITALIAN.code -> italianChannels
        Languages.RUSSIAN.code -> russianChannels
        else -> emptyList()
    }
    val categories = listOf("education", "films", "news", "documentaries", "other")
    private val englishChannels = listOf(
        VideoChannel("UCHaHD477h-FeBbVh9Sh7syA", "BBC Learning English", "A2–B2", d("Short lessons on grammar, vocabulary and pronunciation, plus English in the news.",
            "Courtes leçons de grammaire, de vocabulaire et de prononciation, et l'anglais de l'actualité.", "درس‌های کوتاه دستور، واژگان و تلفظ، همراه با انگلیسیِ اخبار.")),
        VideoChannel("UCKyTokYo0nK2OA-az-sDijA", "VOA Learning English", "A2–B1", d("News and stories read slowly with simple words, made for learners.",
            "Actualités et histoires lues lentement avec des mots simples, pour les apprenants.", "اخبار و داستان‌هایی که آرام و با واژه‌های ساده خوانده می‌شوند؛ برای زبان‌آموزان.")),
        VideoChannel("UCz4tgANd4yy8Oe0iXCdSWfA", "English with Lucy", "B1–C1", d("British English lessons on pronunciation, vocabulary and natural expressions.",
            "Leçons d'anglais britannique : prononciation, vocabulaire et expressions naturelles.", "درس‌های انگلیسی بریتانیایی دربارهٔ تلفظ، واژگان و اصطلاح‌های طبیعی.")),
        VideoChannel("UCsooa4yRKGN_zEE8iknghZA", "TED-Ed", "B2–C1", d("Animated lessons on science, history and ideas, in clear standard English.",
            "Leçons animées sur les sciences, l'histoire et les idées, en anglais clair et standard.", "درس‌های پویانمایی دربارهٔ علم، تاریخ و اندیشه‌ها، به انگلیسی روشن و معیار.")),
        VideoChannel("UCTRHegh7UqWuKRymXoqzbzA", "Easy English", "A2–B2", d("Street interviews with everyday English, subtitled in English.",
            "Interviews dans la rue en anglais de tous les jours, sous-titrées en anglais.", "مصاحبه‌های خیابانی با انگلیسی روزمره و زیرنویس انگلیسی.")),
        VideoChannel("UCvn_XCl_mgQmt3sD753zdJA", "Rachel's English", "B1–C1", d("American English pronunciation: sounds, rhythm and connected speech.",
            "Prononciation de l'anglais américain : sons, rythme et enchaînements.", "تلفظ انگلیسی آمریکایی: صداها، ریتم و پیوستگی گفتار.")),
    VideoChannel("UC16niRr50-MSBwiO3YDb3RA", "BBC News", "B2–C1", d("International news reports in clear British English.", "Reportages d'actualité internationale en anglais britannique clair.", "گزارش‌های خبری بین‌المللی به انگلیسی بریتانیایی روشن."), category = "news"),
    VideoChannel("UCknLrEdhRCp1aegoMqRaCZg", "DW News", "B2–C1", d("World news in clearly spoken English from Germany's international broadcaster.", "L'actualité mondiale en anglais bien articulé, par le diffuseur international allemand.", "خبرهای جهان به انگلیسی شمرده و واضح از رسانهٔ بین‌المللی آلمان."), category = "news"),
    VideoChannel("UC52X5wxOL_s5yw0dQk7NtgA", "Associated Press", "B2–C1", d("Short news videos and live coverage from the AP news agency.", "Courtes vidéos d'actualité et directs de l'agence AP.", "ویدیوهای خبری کوتاه و پخش زنده از خبرگزاری AP."), category = "news"),
    VideoChannel("UCwmZiChSryoWQCZMIQezgTg", "BBC Earth", "B1–C1", d("Nature documentary clips with calm, clear narration.", "Extraits de documentaires nature avec une narration calme et claire.", "بخش‌هایی از مستندهای طبیعت با روایت آرام و روشن."), category = "documentaries"),
    VideoChannel("UCpVm7bg6pXKo1Pr6k5kxG9A", "National Geographic", "B2–C1", d("Documentaries and stories about nature, science, people and places.", "Documentaires et histoires sur la nature, la science, les gens et les lieux.", "مستند و گزارش دربارهٔ طبیعت، علم، مردم و مکان‌ها."), category = "documentaries"),
    VideoChannel("UCZwU2G-KVl-P-O-B35chZOQ", "History Hit", "B2–C1", d("History documentaries and visits to historic sites.", "Documentaires d'histoire et visites de sites historiques.", "مستندهای تاریخی و بازدید از مکان‌های تاریخی."), category = "documentaries"),
    VideoChannel("UCAuUUnT6oDeKwE6v1NGQxug", "TED", "B2–C1", d("Talks by speakers on ideas and personal stories, with subtitles.", "Conférences d'orateurs sur des idées et des histoires personnelles, sous-titrées.", "سخنرانی‌هایی دربارهٔ ایده‌ها و تجربه‌های شخصی، با زیرنویس."), category = "other"),
    VideoChannel("UCvQECJukTDE2i6aCoMnS-Vg", "Big Think", "B2–C1", d("Experts explain ideas in interviews and short talks.", "Des experts expliquent des idées en interviews et en courts exposés.", "کارشناسان ایده‌ها را در مصاحبه و سخنرانی کوتاه توضیح می‌دهند."), category = "other"),
    VideoChannel("UCzq572hUnxUKVXrNCvqQwog", "Jimmy Fallon", "B2–C1", d("Clean late-night talk show clips with guests, games and sketches.", "Extraits d'un talk-show de fin de soirée tout public : invités, jeux et sketchs.", "بخش‌هایی از یک برنامهٔ گفت‌وگوی شبانه برای همه: مهمان، بازی و اسکچ."), category = "other"),
    VideoChannel("UCsXVk37bltHxD1rDPwtNM8Q", "Kurzgesagt – In a Nutshell", "B2–C1", d("Animated science and society explainers with clear narration.", "Vidéos animées sur la science et la société, avec une narration claire.", "ویدیوهای انیمیشنی علمی و اجتماعی با روایت روشن."), category = "other"),
    VideoChannel("UCHnyfMqiRRG1u-2MsSQLbXA", "Veritasium", "B2–C1", d("Science and engineering explained through experiments and interviews.", "Science et ingénierie expliquées par des expériences et des interviews.", "علم و مهندسی با آزمایش و مصاحبه."), category = "other"),
    VideoChannel("UCBa659QWEk1AI4Tg--mrJ2A", "Tom Scott", "B2–C1", d("Curious facts about places, technology and the world, told clearly.", "Faits curieux sur les lieux, la technologie et le monde, racontés clairement.", "دانستنی‌های جالب دربارهٔ مکان‌ها، فناوری و جهان، با بیان روشن."), category = "other"),
    VideoChannel("UCvK4bOhULCpmLabd2pDMtnA", "Yes Theory", "B1–B2", d("Friends travel, meet strangers and take on challenges: natural, friendly conversation.", "Des amis voyagent, rencontrent des inconnus et relèvent des défis : conversation naturelle et chaleureuse.", "چند دوست سفر می‌کنند، با غریبه‌ها حرف می‌زنند و چالش می‌پذیرند؛ گفت‌وگوی طبیعی و صمیمی."), category = "other"),
    VideoChannel("UCY1kMZp36IQSyNx_9h4mpCg", "Mark Rober", "B1–B2", d("Fun science and engineering projects, narrated in lively everyday English.", "Projets amusants de science et d'ingénierie, racontés dans un anglais vivant et courant.", "پروژه‌های سرگرم‌کنندهٔ علمی و مهندسی با انگلیسی پرانرژی و روزمره."), category = "other"),
    VideoChannel("UCijVIIfFzspulKc7yWA2Qhg", "Friends", "B1–B2", d("Official clips from the sitcom: everyday American English in fast, funny conversation.", "Extraits officiels de la sitcom : anglais américain courant, dialogues rapides et drôles.", "کلیپ‌های رسمی سریال کمدی؛ انگلیسی روزمرهٔ آمریکایی در گفت‌وگوهای سریع و خنده‌دار."), category = "films"),
    VideoChannel("UCVzLLZkDuFGAE2BGdBuBNBg", "Bluey – Official Channel", "A1–A2", d("Cartoon about a dog family's daily life, with simple spoken English.", "Dessin animé sur la vie d'une famille de chiens, en anglais parlé simple.", "کارتونی دربارهٔ زندگی روزمرهٔ یک خانوادهٔ سگ، با انگلیسی گفتاری ساده."), category = "films"),
    VideoChannel("UCoookXUzPciGrEZEXmh4Jjg", "Sesame Street", "A1–A2", d("Songs and short scenes with slow, clear English for children.", "Chansons et courtes scènes en anglais lent et clair pour enfants.", "آهنگ و صحنه‌های کوتاه با انگلیسی آرام و روشن برای کودکان."), category = "films"),
    VideoChannel("UC0fXNmjDoC7ckPyT6qM8Urw", "CBeebies", "A1–A2", d("British children's shows and songs with simple language.", "Émissions et chansons britanniques pour enfants, au langage simple.", "برنامه‌ها و آهنگ‌های کودکانهٔ بریتانیایی با زبان ساده."), category = "films"),
    VideoChannel("UCWJ5MfdQZ6jXbF5gYuSAf5Q", "IGN Movie Trailers", "B1–C1", d("Trailers and clips for new films and series.", "Bandes-annonces et extraits de nouveaux films et séries.", "تریلر و کلیپ فیلم‌ها و سریال‌های تازه."), category = "films"),
    VideoChannel("UCTMt7iMWa7jy0fNXIktwyLA", "Omeleto", "B1–C1", d("Award-winning short films from around the world.", "Courts métrages primés du monde entier.", "فیلم‌های کوتاه برندهٔ جایزه از سراسر جهان."), category = "films"),
    )
}

fun mergeVideoChannels(curated: List<VideoChannel>, personal: List<VideoChannel>): List<VideoChannel> =
    (curated + personal).distinctBy { it.channelId }

fun filterVideoChannelsByCategory(channels: List<VideoChannel>, category: String?): List<VideoChannel> =
    if (category == null) channels else channels.filter { it.category == category }

private const val YOUTUBE_CHANNEL_ID = "UC[A-Za-z0-9_-]{22}"

private data class YoutubeChannelAddress(val explicitId: String?, val fetchUrl: String)

private fun channelAddress(input: String): YoutubeChannelAddress? = runCatching {
    val value = input.trim()
    val candidate = when {
        value.startsWith("@") -> "https://www.youtube.com/$value"
        "://" in value -> value
        else -> "https://$value"
    }
    val url = io.ktor.http.Url(candidate)
    if (url.protocol.name !in listOf("http", "https") || url.host.lowercase() !in setOf("youtube.com", "www.youtube.com", "m.youtube.com")) return null
    if (!url.user.isNullOrEmpty() || !url.password.isNullOrEmpty()) return null
    if (url.port != url.protocol.defaultPort) return null
    val path = url.encodedPath.removePrefix("/").removeSuffix("/").split('/')
    val explicitId = if (path.size == 2 && path[0] == "channel" && Regex(YOUTUBE_CHANNEL_ID).matches(path[1])) path[1] else null
    val isHandle = path.size == 1 && runCatching {
        val handle = path[0].decodeURLPart()
        handle.startsWith('@') && handle.length in 4..31 && handle.drop(1).all { ch ->
            ch.isLetterOrDigit() || ch == '.' || ch == '_' || ch == '-' || ch.code > 127 && !ch.isWhitespace() && ch.code !in 0..31 && ch.code != 127
        }
    }.getOrDefault(false)
    if (explicitId == null && !isHandle) return null
    val canonicalHost = "www.youtube.com"
    val canonicalPath = if (explicitId != null) "/channel/$explicitId" else "/${path.single()}"
    YoutubeChannelAddress(explicitId, "https://$canonicalHost$canonicalPath")
}.getOrNull()

fun youtubeChannelId(input: String): String? = channelAddress(input)?.explicitId

fun validateYoutubeChannelUrl(input: String): Boolean = channelAddress(input) != null

/** Resolve both permanent IDs and handles from YouTube's canonical channel metadata. */
suspend fun resolveYoutubeChannel(http: HttpClient, input: String): VideoChannel {
    val address = channelAddress(input) ?: throw IllegalArgumentException("Invalid YouTube channel URL")
    val response = http.get(address.fetchUrl)
    require(response.status.value in 200..299) { "Could not resolve YouTube channel" }
    val root = parseYoutubeInitialData(response.bodyAsText())
    val metadata = root.jsonObject["metadata"]?.jsonObject?.get("channelMetadataRenderer")?.jsonObject
        ?: error("YouTube channel metadata not found")
    val resolvedId = metadata["externalId"]?.jsonPrimitive?.contentOrNull
        ?.takeIf { Regex(YOUTUBE_CHANNEL_ID).matches(it) }
        ?: error("YouTube channel ID not found")
    require(address.explicitId == null || address.explicitId == resolvedId) { "YouTube channel ID does not match metadata" }
    val title = metadata["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        ?: error("YouTube channel title not found")
    return VideoChannel(resolvedId, title)
}

/** Missing levels match All only; a range includes its intermediate CEFR levels. */
fun videoLevelOverlaps(level: String?, filter: String?): Boolean {
    if (filter == null) return true
    fun range(value: String): IntRange? {
        val levels = listOf("A1", "A2", "B1", "B2", "C1", "C2")
        val found = Regex("[ABC][12]").findAll(value.uppercase()).map { levels.indexOf(it.value) }.toList()
        if (found.isEmpty()) return null
        return found.min()..if (value.contains('+')) 5 else found.max()
    }
    val channel = level?.let(::range) ?: return false
    val selected = range(filter) ?: return false
    return channel.first <= selected.last && selected.first <= channel.last
}

/** CEFR level written in a video title ("Learn French A1-A2 | …"), else the channel level. */
fun videoLevel(title: String, channelLevel: String?): String? =
    Regex("""(?<![A-Za-z0-9])[ABC][12](?![A-Za-z0-9])""").findAll(title.uppercase()).map { it.value }.toList()
        .takeIf { it.isNotEmpty() }?.joinToString("–") ?: channelLevel

/** Stable ranking preserves curated order within title matches and within secondary matches. */
fun searchVideoChannels(
    channels: List<VideoChannel>, query: String, level: String?, feeds: Map<String, List<ChannelVideo>>, lang: LanguageSpec,
): List<VideoChannel> {
    val search = normalizeForMatch(query.trim(), lang)
    return channels.filter { channel ->
        videoLevelOverlaps(channel.level, level) && (search.isBlank() ||
            (listOf(channel.title, channel.level.orEmpty()) + channel.description.values +
                feeds[channel.channelId].orEmpty().map { it.title })
                .any { normalizeForMatch(it, lang).contains(search) })
    }.sortedBy { if (search.isBlank() || normalizeForMatch(it.title, lang).contains(search)) 0 else 1 }
}

fun searchChannelVideos(videos: List<ChannelVideo>, query: String, lang: LanguageSpec): List<ChannelVideo> {
    val search = normalizeForMatch(query.trim(), lang)
    return videos.filter { search.isBlank() || normalizeForMatch(it.title, lang).contains(search) }
}

/** Small Atom reader: only direct entry title/published fields are used (not media metadata). */
fun parseYoutubeFeed(xml: String): List<ChannelVideo> {
    require(Regex("<(?:[\\w-]+:)?feed(?:\\s|/?>)").containsMatchIn(xml) && !Regex("<!DOCTYPE", RegexOption.IGNORE_CASE).containsMatchIn(xml)) { "Invalid YouTube feed" }
    fun value(text: String, name: String): String {
        val raw = Regex("<$name(?:\\s[^>]*)?>([\\s\\S]*?)</$name\\s*>").find(text)?.groupValues?.get(1).orEmpty()
        return decodeSubtitleEntities(raw.removePrefix("<![CDATA[").removeSuffix("]]>").trim())
    }
    return Regex("<(?:[\\w-]+:)?entry(?:\\s[^>]*)?>([\\s\\S]*?)</(?:[\\w-]+:)?entry\\s*>").findAll(xml).mapNotNull { match ->
        val entry = match.groupValues[1]
        val id = value(entry, "(?:[\\w-]+:)?videoId")
        if (!Regex("[A-Za-z0-9_-]{11}").matches(id)) return@mapNotNull null
        val withoutMedia = entry.replace(Regex("<media:group(?:\\s[^>]*)?>[\\s\\S]*?</media:group>"), "")
        val thumbnail = Regex("<(?:[\\w-]+:)?thumbnail\\b[^>]*\\burl\\s*=\\s*['\"]([^'\"]+)['\"]").find(entry)?.groupValues?.get(1)?.let(::decodeSubtitleEntities)
        ChannelVideo(id, value(withoutMedia, "(?:atom:)?title"), value(withoutMedia, "(?:atom:)?published"), thumbnail ?: "https://i.ytimg.com/vi/$id/mqdefault.jpg")
    }.distinctBy { it.videoId }.toList()
}

/** YouTube's public channel feed can return 404 while the channel page is still available. */
fun parseYoutubeChannelPage(html: String): List<ChannelVideo> {
    val initialData = parseYoutubeInitialData(html)
    val videos = mutableListOf<ChannelVideo>()
    fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    fun JsonObject?.displayText(): String? = this?.let { text("simpleText") ?: it["content"]?.jsonPrimitive?.contentOrNull
        ?: it["runs"]?.jsonArray?.joinToString("") { run -> run.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() } }
        ?.takeIf { it.isNotBlank() }
    fun collect(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                val renderer = element["videoRenderer"]?.jsonObject
                val lockup = element["lockupViewModel"]?.jsonObject
                val item = when {
                    renderer != null -> {
                        val id = renderer.text("videoId")
                        val title = renderer["title"]?.jsonObject.displayText()
                        val published = renderer["publishedTimeText"]?.jsonObject.displayText().orEmpty()
                        val thumbnail = renderer["thumbnail"]?.jsonObject?.get("thumbnails")?.jsonArray
                            ?.lastOrNull()?.jsonObject?.text("url")
                        if (id != null && title != null) ChannelVideo(id, title, published, thumbnail.orEmpty()) else null
                    }
                    lockup?.text("contentType") == "LOCKUP_CONTENT_TYPE_VIDEO" -> {
                        val id = lockup.text("contentId")
                        val metadata = lockup["metadata"]?.jsonObject?.get("lockupMetadataViewModel")?.jsonObject
                        val title = metadata?.get("title")?.jsonObject.displayText()
                        val rows = metadata?.get("metadata")?.jsonObject?.get("contentMetadataViewModel")
                            ?.jsonObject?.get("metadataRows")?.jsonArray
                        val published = rows?.lastOrNull()?.jsonObject?.get("metadataParts")?.jsonArray
                            ?.lastOrNull()?.jsonObject?.get("text")?.jsonObject.displayText().orEmpty()
                        val thumbnail = lockup["contentImage"]?.jsonObject?.get("thumbnailViewModel")
                            ?.jsonObject?.get("image")?.jsonObject?.get("sources")?.jsonArray
                            ?.lastOrNull()?.jsonObject?.text("url")
                        if (id != null && title != null) ChannelVideo(id, title, published, thumbnail.orEmpty()) else null
                    }
                    else -> null
                }
                if (item != null && Regex("[A-Za-z0-9_-]{11}").matches(item.videoId)) videos += item
                else element.values.forEach(::collect)
            }
            is JsonArray -> element.forEach(::collect)
            else -> Unit
        }
    }
    collect(initialData)
    return videos.distinctBy { it.videoId }
}

/** Extract and parse the balanced ytInitialData object shared by video and channel metadata readers. */
private fun parseYoutubeInitialData(html: String): JsonElement {
    val marker = "ytInitialData = "
    val start = html.indexOf(marker)
    require(start >= 0) { "YouTube channel data not found" }
    val jsonStart = start + marker.length
    var depth = 0
    var inString = false
    var escaped = false
    var jsonEnd = -1
    for (index in jsonStart until html.length) {
        val char = html[index]
        if (inString) {
            if (escaped) escaped = false
            else if (char == '\\') escaped = true
            else if (char == '"') inString = false
        } else when (char) {
            '"' -> inString = true
            '{' -> depth++
            '}' -> {
                depth--
                if (depth == 0) { jsonEnd = index + 1; break }
            }
        }
    }
    require(jsonEnd > jsonStart) { "YouTube channel data is incomplete" }
    return Json.parseToJsonElement(html.substring(jsonStart, jsonEnd))
}

suspend fun fetchChannelVideos(http: HttpClient, channelId: String): List<ChannelVideo> {
    require(Regex("UC[A-Za-z0-9_-]{22}").matches(channelId))
    val feedVideos = try {
        val response = http.get("https://www.youtube.com/feeds/videos.xml") { url { parameters.append("channel_id", channelId) } }
        if (response.status.value in 200..299) parseYoutubeFeed(response.bodyAsText()) else emptyList()
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
    if (feedVideos.isNotEmpty()) return feedVideos

    val response = http.get("https://www.youtube.com/channel/$channelId/videos")
    check(response.status.value in 200..299) { "HTTP ${response.status.value}" }
    val videos = parseYoutubeChannelPage(response.bodyAsText())
    check(videos.isNotEmpty()) { "No public videos found for this channel" }
    return videos
}

private val frenchChannels = listOf(
    VideoChannel("UCI4xp8qHD1MDErkqxb1dPbA", "innerFrench – YouTube", "B1–B2", d("Hugo talks in clear, natural French about culture, society and how to learn; made for intermediate learners.", "Hugo parle de culture, de société et d'apprentissage dans un français clair et naturel ; pour le niveau intermédiaire.", "هوگو با فرانسوی واضح و طبیعی دربارهٔ فرهنگ، جامعه و روش یادگیری حرف می‌زند؛ برای سطح متوسط.")),
    VideoChannel("UClEGQZlQURxTiMdwBPqiKDQ", "Français avec Nelly", "A2–B2", d("Everyday spoken French: expressions, pronunciation and the gap between textbook French and real-life French.", "Le français parlé du quotidien : expressions, prononciation et écart entre le français des manuels et celui de la vraie vie.", "فرانسوی گفتاری روزمره: اصطلاح‌ها، تلفظ و تفاوت فرانسوی کتاب‌ها با فرانسوی واقعی.")),
    VideoChannel("UCQpM25U6iqaRSO-SZxd5oDw", "Français Authentique – YouTube", "B1–C1", d("Johan explains expressions and shares learning advice, entirely in French.", "Johan explique des expressions et donne des conseils d'apprentissage, entièrement en français.", "یوهان اصطلاح‌ها را توضیح می‌دهد و نکته‌های یادگیری می‌گوید؛ تماماً به فرانسوی.")),
    VideoChannel("UC-XUpEBvcQcRqMdtLhoXmOA", "French Comprehensible Input", "A1–B1", d("Stories and topics told slowly with drawings and gestures, so beginners can follow without translation.", "Histoires et sujets racontés lentement, avec dessins et gestes, pour suivre sans traduction dès le niveau débutant.", "داستان‌ها و موضوع‌هایی که آرام و با نقاشی و حرکت دست تعریف می‌شوند تا مبتدی‌ها بدون ترجمه بفهمند.")),
    VideoChannel("UCbC9Utt1c6UXRqWw2lOTCBg", "Alice Ayel", "A1–B1", d("French taught through stories that Alice tells and draws, from complete beginner upwards.", "Le français par des histoires qu'Alice raconte et dessine, à partir du niveau grand débutant.", "یادگیری فرانسه با داستان‌هایی که آلیس تعریف و نقاشی می‌کند؛ از سطح کاملاً مبتدی.")),
    VideoChannel("UCftkAUwCOQM_FhQ4216qFhA", "Français avec Fluidité", "B1–B2", d("Fabien helps intermediate learners understand fast, natural spoken French.", "Fabien aide les apprenants de niveau intermédiaire à comprendre le français parlé, rapide et naturel.", "فابین به زبان‌آموزان سطح متوسط کمک می‌کند فرانسوی گفتاری سریع و طبیعی را بفهمند.")),
    VideoChannel("UC5E3cis5nJyfuiU5_bzvIwg", "Parlez-vous FRENCH", "A2–B2", d("Anne's lessons in French on grammar, vocabulary, pronunciation and correct usage.", "Les leçons d'Anne, en français, sur la grammaire, le vocabulaire, la prononciation et le bon usage.", "درس‌های آن به زبان فرانسوی دربارهٔ دستور، واژگان، تلفظ و کاربرد درست.")),
    VideoChannel("UC59NqFOvritu4Rw93tQT4LQ", "Madame à Paname", "A2–B2", d("Grammar and conjugation explained in French with humour, one point per video.", "La grammaire et la conjugaison expliquées en français avec humour, un point par vidéo.", "دستور و صرف فعل به زبان فرانسوی و با چاشنی طنز؛ هر ویدیو یک نکته.")),
    VideoChannel("UC_XYAAXeuD_3JPDJ-QSv1jg", "Ma prof de français", "A2–B2", d("Québec French explained by a teacher from Québec: expressions, pronunciation and culture.", "Le français québécois expliqué par une professeure du Québec : expressions, prononciation et culture.", "فرانسوی کبکی به زبان یک معلم اهل کبک: اصطلاح‌ها، تلفظ و فرهنگ.")),
    VideoChannel("UCb3u5vctZOjajpr39xy2jMA", "French School TV", "A1–B1", d("Themed lessons on vocabulary, grammar and everyday situations.", "Leçons thématiques sur le vocabulaire, la grammaire et les situations du quotidien.", "درس‌های موضوعی دربارهٔ واژگان، دستور و موقعیت‌های روزمره.")),
    VideoChannel("UC1ipKNAWcHhmcqKUEGg1RMg", "Le Monde des Langues", "B1–B2", d("Advice in French on how to learn a language well: methods, memory and motivation.", "Des conseils en français pour bien apprendre une langue : méthodes, mémoire et motivation.", "توصیه‌هایی به فرانسوی برای یادگیری بهتر زبان: روش‌ها، حافظه و انگیزه.")),
    VideoChannel("UCNw6J4vA8lLExo46eqBo4kg", "Carlito – Learn French Through Culture", "A2–B2", d("French taught through French culture.", "Le français à travers la culture française.", "یادگیری فرانسه از راه فرهنگ فرانسه.")),
    VideoChannel("UC2mv2wEdsVY1Yt2OAQniz0g", "Extra French – Frenchy french", "A2–B1", d("The learner sitcom Extr@ in French, with French subtitles: simple everyday dialogue.", "La sitcom pour apprenants Extr@ en français, sous-titrée en français : dialogues simples du quotidien.", "سریال کمدی آموزشی Extr@ به فرانسوی و با زیرنویس فرانسوی: گفت‌وگوهای ساده و روزمره."), category = "films"),
    VideoChannel("UCCD-nJGAxKmh1GnSuUx8Gig", "Guillaume Posé – Professeur de français", "A2–B2", d("French lessons for learners on YouTube.", "Cours de français pour apprenants sur YouTube.", "درس‌های فرانسوی برای زبان‌آموزان در یوتیوب.")),
    VideoChannel("UCXJhsHwX3IeKrP6iS8KnboQ", "Le French Club", "B1–B2", d("French lessons for learners on YouTube.", "Cours de français pour apprenants sur YouTube.", "درس‌های فرانسوی برای زبان‌آموزان در یوتیوب.")),
    VideoChannel("UCEuI3o4ZGS0W-aQU_T9vB5A", "Français avec Fred", "A2–B2", d("French lessons for learners on YouTube.", "Cours de français pour apprenants sur YouTube.", "درس‌های فرانسوی برای زبان‌آموزان در یوتیوب.")),
    VideoChannel("UCIUS_2a-HFSHmV_QVVHWp9A", "Le français by Alex", "B1–B2", d("French lessons for learners on YouTube.", "Cours de français pour apprenants sur YouTube.", "درس‌های فرانسوی برای زبان‌آموزان در یوتیوب.")),
    VideoChannel("UCSpvTtFPjWhSHiOlH5FyVzA", "Ohlala French Course", "A2–B2", d("French lessons for learners on YouTube.", "Cours de français pour apprenants sur YouTube.", "درس‌های فرانسوی برای زبان‌آموزان در یوتیوب.")),
    VideoChannel("UCzmskS6uywKc81RZCPsX5Sw", "Français | Faranak", "A1–A2", d("French from zero, explained in Persian, with short podcasts in French.", "Le français à partir de zéro, expliqué en persan, avec de courts podcasts en français.", "آموزش فرانسوی از صفر به زبان فارسی، همراه با پادکست‌های کوتاه فرانسوی.")),
    VideoChannel("UCAcAnMF0OrCtUep3Y4M-ZPw", "HugoDécrypte – Actus du jour", "B2–C1", d("The day's news summed up in about ten minutes.", "L'actualité du jour résumée en une dizaine de minutes.", "خلاصهٔ خبرهای روز در حدود ده دقیقه."), category = "news"),
    VideoChannel("UCUo1RqYV8tGjV38sQ8S5p9A", "HugoDécrypte – Grands formats", "B2–C1", d("Long interviews and in-depth explainers on current affairs.", "Longs entretiens et décryptages approfondis de l'actualité.", "گفت‌وگوهای بلند و تحلیل‌های عمیق دربارهٔ رویدادهای روز."), category = "documentaries"),
    VideoChannel("UCYpRDnhk5H8h16jpS84uqsA", "Le Monde – YouTube", "B2–C1", d("Video explainers from the daily Le Monde, with maps and graphics.", "Les vidéos explicatives du quotidien Le Monde, avec cartes et infographies.", "ویدیوهای توضیحی روزنامهٔ لوموند، با نقشه و نمودار."), category = "news"),
    VideoChannel("UCSKdvgqdnj72_SLggp7BDTg", "Brut", "B1–C1", d("Short news and society videos with on-screen French subtitles.", "Courtes vidéos d'actualité et de société, sous-titrées en français à l'écran.", "ویدیوهای کوتاه خبری و اجتماعی با زیرنویس فرانسوی روی تصویر."), category = "news"),
    VideoChannel("UCCCPCZNChQdGa9EkATeye4g", "France 24", "B2–C1", d("International news in French around the clock, with a live stream.", "L'actualité internationale en français 24 heures sur 24, avec un direct.", "خبرهای بین‌المللی به فرانسوی در تمام شبانه‌روز، همراه با پخش زنده."), category = "news"),
    VideoChannel("UCzKH70qfN_yuXq3s91fdwmg", "TV5MONDE Info", "B2–C1", d("News from the French-speaking world by TV5MONDE.", "L'actualité du monde francophone par TV5MONDE.", "خبرهای جهان فرانسوی‌زبان از TV5MONDE."), category = "news"),
    VideoChannel("UCO6K_kkdP-lnSCiO3tPx7WA", "franceinfo – YouTube", "B2–C1", d("News, reports and interviews from France's public broadcaster.", "Infos, reportages et interviews du service public français.", "خبر، گزارش و مصاحبه از رسانهٔ عمومی فرانسه."), category = "news"),
    VideoChannel("UCW2QcKZiU8aUGg4yxCIditg", "euronews (en français)", "B2–C1", d("European and world news in short reports.", "L'actualité européenne et internationale en courts reportages.", "خبرهای اروپا و جهان در گزارش‌های کوتاه."), category = "news"),
    VideoChannel("UCckz6n8QccTd6K_xdwKqa0A", "AFP", "B2–C1", d("Short news reports from the Agence France-Presse news agency.", "Courts reportages d'actualité de l'Agence France-Presse.", "گزارش‌های خبری کوتاه از خبرگزاری فرانسه."), category = "news"),
    VideoChannel("UClxaaAzHu1B5EoTtBYea7ig", "Radio-Canada Info", "B2–C1", d("News from Canada's public broadcaster, in Canadian French.", "L'actualité du diffuseur public canadien, en français du Canada.", "خبرهای رسانهٔ عمومی کانادا، با فرانسوی کانادایی."), category = "news"),
    VideoChannel("UC8EzKGkEiusTm7g0mTfkWkg", "28 minutes – ARTE", "C1–C2", d("ARTE's daily current-affairs programme: a guest, then a debate.", "Le magazine d'actualité quotidien d'ARTE : un invité, puis un débat.", "برنامهٔ روزانهٔ ARTE دربارهٔ رویدادهای روز: یک مهمان و سپس یک مناظره."), category = "news"),
    VideoChannel("UCTa1bPArjpvNMgSHAb_pflA", "Public Sénat", "C1–C2", d("The French parliamentary channel: debates, interviews and documentaries.", "La chaîne parlementaire : débats, entretiens et documentaires.", "شبکهٔ پارلمانی فرانسه: مناظره، مصاحبه و مستند."), category = "news"),
    VideoChannel("UCfHn_8-ehdem86fEvlFg-Gw", "Le Parisien", "B2–C1", d("Reports and short news videos from the daily Le Parisien.", "Reportages et courtes vidéos d'actualité du quotidien Le Parisien.", "گزارش‌ها و ویدیوهای خبری کوتاه روزنامهٔ لو پاریزین."), category = "news"),
    VideoChannel("UCCDz_XYeKWd0OIyjp95dqyQ", "Le Figaro", "B2–C1", d("News videos, interviews and debates from the daily Le Figaro.", "Vidéos d'actualité, entretiens et débats du quotidien Le Figaro.", "ویدیوهای خبری، مصاحبه‌ها و مناظره‌های روزنامهٔ لو فیگارو."), category = "news"),
    VideoChannel("UCsrPUA0ZSDCNZC6wyRlR7ZA", "TF1 INFO", "B2–C1", d("Reports from the TF1 television news.", "Les reportages des journaux télévisés de TF1.", "گزارش‌های اخبار تلویزیونی شبکهٔ TF1."), category = "news"),
    VideoChannel("UCXwDLMDV86ldKoFVc_g8P0g", "BFMTV", "B2–C1", d("Rolling news channel: live coverage, reports and interviews.", "Chaîne d'information en continu : directs, reportages et interviews.", "شبکهٔ خبری شبانه‌روزی: پوشش زنده، گزارش و مصاحبه."), category = "news"),
    VideoChannel("UCwI-JbGNsojunnHbFAc0M4Q", "ARTE", "B2–C1", d("Documentaries and reports on culture, society, history and science.", "Documentaires et reportages sur la culture, la société, l'histoire et les sciences.", "مستندها و گزارش‌هایی دربارهٔ فرهنگ، جامعه، تاریخ و علم."), category = "documentaries"),
    VideoChannel("UCHGMBrXUzClgjEzBMei-Jdw", "Le Dessous des Cartes – ARTE", "B2–C1", d("Geopolitics explained with maps, in short episodes.", "La géopolitique expliquée par les cartes, en épisodes courts.", "ژئوپلیتیک به کمک نقشه‌ها، در قسمت‌های کوتاه."), category = "documentaries"),
    VideoChannel("UCh5JF-qt2ZXg8acejcJ15Xw", "Karambolage – ARTE", "B1–B2", d("Short animated pieces on everyday habits, objects and words in France and Germany.", "Courtes séquences animées sur les habitudes, objets et mots du quotidien en France et en Allemagne.", "قطعه‌های کوتاه انیمیشنی دربارهٔ عادت‌ها، اشیا و واژه‌های روزمره در فرانسه و آلمان."), category = "documentaries"),
    VideoChannel("UCP46_MXP_WG_auH88FnfS1A", "Nota Bene", "B2–C1", d("History told in an accessible, lively way.", "L'histoire racontée de façon accessible et vivante.", "تاریخ به زبانی ساده و پرشور."), category = "documentaries"),
    VideoChannel("UC2_OG1L8DLTzQ7UrZVOk7OA", "Axolot", "B2–C1", d("Strange and astonishing true stories from history, science and nature.", "Histoires vraies, étranges et étonnantes, tirées de l'histoire, des sciences et de la nature.", "داستان‌های واقعی عجیب و شگفت‌انگیز از تاریخ، علم و طبیعت."), category = "documentaries"),
    VideoChannel("UCd5DKToXYTKAQ6khzewww2g", "France Culture", "C1–C2", d("Interviews, ideas and short explainers from the public cultural radio station.", "Entretiens, idées et courtes vidéos explicatives de la radio culturelle publique.", "گفت‌وگو، اندیشه و ویدیوهای توضیحی کوتاه از رادیوی فرهنگی عمومی فرانسه."), category = "other"),
    VideoChannel("UCzMHLUJ8xTqDq6xsk0N5IdQ", "Tout Simplement – Kurzgesagt", "B2–C1", d("Animated science explainers; the French version of Kurzgesagt.", "Vidéos de vulgarisation scientifique animées ; la version française de Kurzgesagt.", "ویدیوهای انیمیشنی علمی؛ نسخهٔ فرانسوی Kurzgesagt.")),
    VideoChannel("UCG9G2dyRv04FDSH1FSYuLBg", "Jamy – Epicurieux", "B1–B2", d("Jamy answers everyday science questions simply and clearly.", "Jamy répond simplement et clairement aux questions de science du quotidien.", "ژامی به پرسش‌های علمی روزمره ساده و روشن پاسخ می‌دهد.")),
    VideoChannel("UCaNlbnghtwlsGF-KzAFThqA", "ScienceEtonnante", "C1–C2", d("Physics, mathematics and other sciences explained in depth.", "La physique, les mathématiques et d'autres sciences expliquées en profondeur.", "توضیح عمیق فیزیک، ریاضی و علوم دیگر.")),
    VideoChannel("UCcziTK2NKeWtWQ6kB5tmQ8Q", "e-penser 2.0", "B2–C1", d("Science explained with humour.", "La science expliquée avec humour.", "علم به زبان طنز.")),
    VideoChannel("UCtqICqGbPSbTN09K1_7VZ3Q", "DirtyBiology", "B2–C1", d("Biology and evolution explained with humour.", "La biologie et l'évolution expliquées avec humour.", "زیست‌شناسی و تکامل به زبان طنز.")),
    VideoChannel("UCKjDY4joMPcoRMmd-G1yz1Q", "C'est une autre histoire", "B2–C1", d("History, art and mythology told with humour.", "L'histoire, l'art et la mythologie racontés avec humour.", "تاریخ، هنر و اسطوره‌شناسی به زبان طنز."), category = "documentaries"),
    VideoChannel("UCN4TCCaX-gqBNkrUqXdgGRA", "L'Histoire nous le dira", "B2–C1", d("History explained by a Québec historian, in Canadian French.", "L'histoire expliquée par un historien québécois, en français du Canada.", "تاریخ به روایت یک تاریخ‌دان کبکی، با فرانسوی کانادایی."), category = "documentaries"),
    VideoChannel("UCvRgiAmogg7a_BgQ_Ftm6fA", "Le Précepteur", "C1–C2", d("Philosophy explained: major thinkers and their ideas.", "La philosophie expliquée : les grands penseurs et leurs idées.", "فلسفه به زبان ساده: اندیشمندان بزرگ و ایده‌هایشان.")),
    VideoChannel("UCyJDHgrsUKuWLe05GvC2lng", "Stupid Economics", "B2–C1", d("Economics made understandable through concrete questions.", "L'économie rendue compréhensible à partir de questions concrètes.", "اقتصاد به زبان قابل‌فهم، با پرسش‌های ملموس.")),
    VideoChannel("UCofQxJWd4qkqc7ZgaLkZfcw", "Linguisticae", "B2–C1", d("Linguistics for everyone: the history of French, accents, spelling and the world's languages.", "La linguistique pour tous : histoire du français, accents, orthographe et langues du monde.", "زبان‌شناسی برای همه: تاریخ زبان فرانسه، لهجه‌ها، املا و زبان‌های جهان.")),
    VideoChannel("UCWnfDPdZw6A23UtuBpYBbAg", "Dr Nozman", "B1–B2", d("Science experiments and curious facts.", "Expériences scientifiques et faits étonnants.", "آزمایش‌های علمی و دانستنی‌های جالب.")),
    VideoChannel("UCjxfoYq1vAEGU7KD_C3I48g", "Mamytwink", "B2–C1", d("History documentaries and exploration of abandoned and historic sites.", "Documentaires d'histoire et exploration de lieux abandonnés et historiques.", "مستندهای تاریخی و کاوش در مکان‌های متروک و تاریخی."), category = "documentaries"),
    VideoChannel("UCSdJiWi0tq9CAx1bizne6mA", "Bruno Maltor", "B1–B2", d("Travel vlogs in France and around the world.", "Vlogs de voyage en France et autour du monde.", "ولاگ‌های سفر در فرانسه و سراسر جهان."), category = "other"),
    VideoChannel("UCJ9tHJbCa8ZoMbapfJLy0ZQ", "imineo Documentaires", "B2–C1", d("Full-length documentaries on nature, history, travel and society.", "Documentaires complets sur la nature, l'histoire, le voyage et la société.", "مستندهای کامل دربارهٔ طبیعت، تاریخ، سفر و جامعه."), category = "documentaries"),
    VideoChannel("UCDPK_MTu3uTUFJXRVcTJcEw", "McFly et Carlito", "B1–C1", d("Two friends joking in natural, fast conversational French.", "Deux amis qui plaisantent dans un français conversationnel naturel et rapide.", "دو دوست که با فرانسوی گفت‌وگویی طبیعی و سریع شوخی می‌کنند."), category = "films"),
    VideoChannel("UCWedHS9qKebauVIK2J7383g", "Underscore_", "B2–C1", d("Tech and culture talks in clear conversational French.", "Discussions sur la tech et la culture dans un français conversationnel clair.", "گفت‌وگوهای فناوری و فرهنگ با فرانسوی محاوره‌ایِ روشن."), category = "other"),
    VideoChannel("UCYFI5PGuw_34XaA3SGDkQOQ", "Documentaire Société", "B2–C1", d("Full-length documentaries and reports on French society.", "Documentaires et reportages complets sur la société française.", "مستندها و گزارش‌های کامل دربارهٔ جامعهٔ فرانسه."), category = "documentaries"),
    VideoChannel("UCXptamDYEVcU4JCio30hYTw", "Peppa Pig Français", "A1–A2", d("Short cartoon episodes with simple, clearly spoken everyday French.", "Courts épisodes de dessin animé, en français simple et bien articulé.", "قسمت‌های کوتاه کارتونی با فرانسوی سادهٔ روزمره و تلفظ واضح."), category = "films"),
    VideoChannel("UCBwSqx6A83sNQ5SIYWpmucQ", "Caillou Français", "A1–A2", d("A cartoon about a little boy's daily life, with simple sentences.", "Un dessin animé sur le quotidien d'un petit garçon, avec des phrases simples.", "کارتونی دربارهٔ زندگی روزمرهٔ یک پسربچه، با جمله‌های ساده."), category = "films"),
    VideoChannel("UCjd32KVfRCli1d9iqo4YZ5A", "Masha et Michka", "A1–A2", d("A cartoon with short, simple dialogues in French.", "Un dessin animé aux dialogues courts et simples, en français.", "کارتونی با گفت‌وگوهای کوتاه و ساده به فرانسوی."), category = "films"),
    VideoChannel("UC8I-UIlXPNS4luC4iV7dRdQ", "Titounis", "A1–A2", d("Nursery rhymes and children's songs with easy-to-follow lyrics.", "Comptines et chansons pour enfants, aux paroles faciles à suivre.", "ترانه‌ها و شعرهای کودکانه با متن آسان."), category = "other"),
    VideoChannel("UCIpBLlcyR1W6oEji4_qdrQA", "Miraculous – Ladybug et Chat Noir", "A2–B1", d("A French animated series with natural dialogue; a step up from preschool cartoons.", "Une série d'animation française aux dialogues naturels ; un cran au-dessus des dessins animés pour tout-petits.", "یک مجموعهٔ انیمیشن فرانسوی با گفت‌وگوهای طبیعی؛ یک پله بالاتر از کارتون‌های خردسالان."), category = "films"),
    VideoChannel("UCVgW9ZQaGBk6fsiPgE2mYDg", "Français avec Pierre", "A2–B2", d("Pierre explains grammar, vocabulary and everyday expressions in French, with easy stories and quizzes.", "Pierre explique la grammaire, le vocabulaire et les expressions du quotidien, avec des histoires faciles et des quiz.", "پیر دستور زبان، واژگان و اصطلاح‌های روزمره را به فرانسوی توضیح می‌دهد، همراه با داستان‌های آسان و آزمون.")),
    VideoChannel("UCFu6uJDqU_6vCIyN9KpMPLg", "Home Language", "A2–B2"),
    VideoChannel("UCByWJsWPztkY3Rta2B62tgg", "Hugoposé", "B2–C1"),
    VideoChannel("UCIMGfEAERXjmWwQeg15BFsg", "Europe 1", "B2–C1", category = "news"),
    VideoChannel("UCewhc0fvja891XkpIPGRMxQ", "LCI", "B2–C1", category = "news"),
    VideoChannel("UC9GGzAhhvhJO1hL10-BcgNA", "LeHuffPost", "B2–C1", category = "news"),
    VideoChannel("UCXKJrYczY2_fJEZgFPGY0HQ", "CNEWS", "B2–C1", category = "news"),
    VideoChannel("UCT67YOMntJxfRnO_9bXDpvw", "Le Média", "C1–C2", category = "news"),
    VideoChannel("UC__xRB5L4toU9yYawt_lIKg", "BLAST, Le souffle de l'info", "C1–C2", category = "news"),
    VideoChannel("UCar0yo-PpeMk51m116826pQ", "Journal l'Humanité", "C1–C2", category = "news"),
    VideoChannel("UC9hHeywcPBnLglqnQRaNShQ", "Le Fil d'Actu - Officiel", "C1–C2", category = "news"),
    VideoChannel("UCLmlUMA_bGiMWWgfDwfNDgw", "Info ou Mytho ?", "B2–C1"),
    VideoChannel("UCnf0fDz1vTYW-sl36wbVMbg", "Les Revues du Monde", "B2–C1", category = "documentaries"),
    VideoChannel("UCpi-4daExRSchtsJzO06rwA", "Quotidien", "B2–C1", category = "news"),
    VideoChannel("UC50uCdUubc04xXZz7bqv5ng", "Investigation", "B2–C1", category = "documentaries"),
    VideoChannel("UC7DHcyYJpGiSO0NIE7w_Eug", "100% DOCS - Reportages & Documentaires", "B2–C1", category = "documentaries"),
    VideoChannel("UC_majyzBb8HZV0wCmU4Z4Ag", "imineo", "B2–C1", category = "documentaries"),
    VideoChannel("UClhucq0kKFA5tSmk3H7Yz6w", "Le Corps La Maison L'esprit", "B2–C1", category = "other"),
    VideoChannel("UChG8nxeVTk6jQJyH-_TG7xw", "InPower Podcast", "B2–C1", category = "other"),
    VideoChannel("UCQfakletOMk9zXVRSHUdyDA", "Solange te parle", "B2–C1", category = "other"),
    VideoChannel("UCTafEJoRl5myC8A50plIrng", "FabienOlicard", "B2–C1", category = "other"),
    VideoChannel("UCah8C0gmLkdtvsy0b2jrjrw", "Cyrus North", "B2–C1"),
    VideoChannel("UCI-8QMy9n3I5Pv6mTmXoAXA", "Gaspard G", "B2–C1", category = "news"),
    VideoChannel("UCHQda5vLxrH0Ff0I0kMq4zw", "Konbini", "B2–C1", category = "other"),
    VideoChannel("UCmHfCD8c8CmjlyWa8d4GObg", "Clique TV", "B2–C1", category = "other"),
    VideoChannel("UCAdyNOE80FsFPYlFliyXfwQ", "France tv science & nature", "B2–C1", category = "documentaries"),
    VideoChannel("UCbdwaLd91oU_tWcHJn9-hdg", "Gauthier Dm - Science", "B2–C1"),
    VideoChannel("UCRhyS_ylPQ5GWBl1lK92ftA", "Léo - TechMaker", "B2–C1"),
    VideoChannel("UCzyN_JSs95aDgDFrfOxagEw", "Food Story", "B2–C1", category = "other"),
    VideoChannel("UCKq9JxyISqBHDd-fXfV3QtQ", "FastGoodCuisine", "B2–C1", category = "other"),
    VideoChannel("UCBmGPY1gJ4XnXfek849BjTA", "La Folle Histoire", "B2–C1", category = "documentaries"),
    VideoChannel("UCCGRtSqLfljpX9mzCYDsQIg", "Questions d'Histoire", "B2–C1", category = "documentaries"),
    VideoChannel("UCeLnsoEsuM4rWzzCU9RIlPQ", "Notre Histoire", "B2–C1", category = "documentaries"),
    VideoChannel("UCky8Z5AYEHA55-r2TFNC_KA", "L'étoile Noire", "B2–C1", category = "other"),
    VideoChannel("UC_yP2DpIgs5Y1uWC0T03Chw", "Joueur Du Grenier", "B2–C1", category = "other"),
    VideoChannel("UCCMxHHciWRBBouzk-PGzmtQ", "Bazar du Grenier", "B2–C1", category = "other"),
    VideoChannel("UCoBCHzefW1ZGnGCA_r6spdw", "Benoit Chevalier", "B2–C1", category = "other"),
    VideoChannel("UCC_r3spMB5i5QKgtdNVO0OQ", "Pierre Croce", "B2–C1", category = "other"),
    VideoChannel("UC4ii4_aeS8iOFzsHuhJTq2w", "Poisson Fécond", "B2–C1", category = "other"),
    VideoChannel("UCqfANd8RDXTcQddXMwwgUmA", "Louis-San", "B2–C1", category = "other"),
    VideoChannel("UCyWqModMQlbIo8274Wh_ZsQ", "Cyprien", "B2–C1", category = "films"),
    VideoChannel("UCww2zZWg4Cf5xcRKG-ThmXQ", "Norman", "B2–C1", category = "films"),
    VideoChannel("UCtihF1ZtlYVzoaj_bKLQZ-Q", "Natoo", "B2–C1", category = "other"),
    VideoChannel("UCWeg2Pkate69NFdBeuRFTAw", "SQUEEZIE", "B2–C1", category = "other"),
    VideoChannel("UCJruTcTs7Gn2Tk7YC-ENeHQ", "Golden Moustache (M6)", "B2–C1", category = "films"),
    VideoChannel("UCZ8kV8vuMdDLSerCIFfWnFQ", "Studio Bagel", "B2–C1", category = "films"),
    VideoChannel("UCoZoRz4-y6r87ptDp4Jk74g", "Palmashow", "C1–C2", category = "films"),
    VideoChannel("UCPHJfLg1VeNBsfzzTszpmmQ", "Montreux Comedy", "C1–C2", category = "other"),
    VideoChannel("UCMqzZ17aTG2hKj2mVl7U4MA", "Les Parodie Bros", "B2–C1", category = "films"),
    VideoChannel("UCvYqgo9dGBPVvaa4paVIhwQ", "Lou! La Série [Officiel]", "A2–B1", category = "films"),
    VideoChannel("UCv88958LRDfndKV_Y7XmAnA", "Les Kassos - CANAL+", "C1–C2", category = "films"),
    VideoChannel("UCl0u_YK8kwwZanklN6W-3tg", "Ça commence aujourd'hui - France Télévisions", "B2–C1", category = "other"),
    VideoChannel("UCeqsLJGWhZXEerY5JWvwLkg", "Le Monde à L'Envers", "B2–C1", category = "films"),
    VideoChannel("UCgvqvBoSHB1ctlyyhoHrGwQ", "Amixem", "B2–C1", category = "other"),
    VideoChannel("UC9pxNghOaqpW4FzW74_KS1Q", "Les P'tits z'Amis", "A1–A2", category = "films"),
    VideoChannel("UCdLdz4Jf5HDBrHv7_1acKiw", "Les Lapins Crétins Invasion", "A2–B1", category = "films"),
    VideoChannel("UCJ9JIVGOL07BqXp0CoG83fw", "Disney Junior FR", "A1–A2", category = "films"),
    VideoChannel("UCX2dIyMEQMWy3AQBlq1CYXQ", "TéléCrayon", "B2–C1", category = "documentaries"),
    VideoChannel("UCH0HvBshlVE7gCoV6as51og", "Madame Récré FR", "A1–A2", category = "other"),
    VideoChannel("UCKqmnQFF2PgokPDdX-L2fwQ", "StreamTVFilms", description =
        d("French films and series.", "Films et séries en français.", "فیلم‌ها و سریال‌های فرانسوی."), category = "films"),
    VideoChannel("UCoUWq2QawqdC3-nRXKk-JUw", "Easy French", "A2–B2",
        d("Street interviews with everyday French and subtitles.", "Micro-trottoirs en français courant avec sous-titres.", "مصاحبه‌های خیابانی با فرانسوی روزمره و زیرنویس.")),
    VideoChannel("UCfsS0pzbNjYKveWGYSkY0_Q", "Simply French Podcast", "A1–B2",
        d("Slow, clear French podcast episodes for learners.", "Épisodes de podcast en français lent et clair, pour les apprenants.", "پادکست فرانسوی با گفتار آرام و روشن برای زبان‌آموزان.")),
    VideoChannel("UCK6TzBHhEUCKa6dgjlsVHEw", "Learn French With Alexa", "A1–B2",
        d("French lessons on vocabulary, grammar and pronunciation.", "Cours de vocabulaire, de grammaire et de prononciation.", "درس‌های واژگان، دستور و تلفظ فرانسوی.")),
    VideoChannel("UCVzyfpNuFF4ENY8zNTIW7ug", "Piece of French", "A2–B2",
        d("Everyday vlogs made for French learners.", "Vlogs du quotidien pour les apprenants de français.", "ولاگ‌های روزمره برای زبان‌آموزان فرانسه.")),
    VideoChannel("UCbj8Qov-9b5WTU1X4y7Yt-w", "French Mornings with Elisa", "A2–B2",
        d("Listening practice, pronunciation and spoken French.", "Compréhension orale, prononciation et français parlé.", "تمرین شنیداری، تلفظ و فرانسوی گفتاری.")),
    VideoChannel("UCENv8pH4LkzvuSV_qHIcslg", "C’est pas sorcier", "B1–B2",
        d("Classic French programmes about science and discovery.", "Émissions françaises de vulgarisation et de découverte.", "برنامه‌های کلاسیک فرانسوی دربارهٔ علم و اکتشاف."), category = "documentaries"),
    VideoChannel("UCWxt-Sphj4wcAoaIfhsALRg", "bref.", "B2–C1",
        d("Short French comedy episodes with fast, colloquial dialogue.", "Épisodes courts d’une comédie française au dialogue rapide et familier.", "قسمت‌های کوتاه کمدی فرانسوی با گفت‌وگوهای سریع و محاوره‌ای."), category = "films"),
    VideoChannel("UClTOqr6qe-BmwwXDrcmuEhg", "RTS Info", "B2–C1", d("News and reports from Swiss French-language television.", "Actualités et reportages de la télévision suisse romande.", "خبر و گزارش از تلویزیون فرانسه‌زبان سوئیس."), category = "news"),
    VideoChannel("UCNG9VVd57cl3Rcq8cSgpZlQ", "RTBF", "B2–C1", d("News, reports and shows from Belgium's French-language public broadcaster.", "Actualités, reportages et émissions du service public belge francophone.", "خبر، گزارش و برنامه از رسانهٔ عمومی فرانسه‌زبان بلژیک."), category = "news"),
    VideoChannel("UCW7xZO5J2A2e2PKEkmwcoSQ", "Radio France", "B2–C1", d("Highlights and interviews from France's public radio stations.", "Moments forts et interviews des radios publiques françaises.", "بخش‌های برگزیده و مصاحبه‌ها از رادیوهای عمومی فرانسه."), category = "other"),
    VideoChannel("UCh4o9ioiqbUveUrCLP8Wv6A", "France TV", "B1–C1", d("Extracts from French public television shows, series and reports.", "Extraits d'émissions, de séries et de reportages de la télévision publique française.", "بخش‌هایی از برنامه‌ها، سریال‌ها و گزارش‌های تلویزیون عمومی فرانسه."), category = "other"),
    VideoChannel("UCJsZHPR1jqKu-soDmKNMBFg", "TV5MONDE", "B1–C1", d("Reports, culture and shows from across the French-speaking world.", "Reportages, culture et émissions de toute la francophonie.", "گزارش، فرهنگ و برنامه از سراسر جهان فرانسه‌زبان."), category = "documentaries"),
    VideoChannel("UCB_WkcAGmlt5lOW1uHCvemQ", "Arte TRACKS", "B2–C1", d("Short reports on music, art and youth culture.", "Courts reportages sur la musique, l'art et la culture jeune.", "گزارش‌های کوتاه دربارهٔ موسیقی، هنر و فرهنگ جوانان."), category = "documentaries"),
    VideoChannel("UCQgWpmt02UtJkyO32HGUASQ", "Thinkerview", "C1–C2", d("Long, calm interviews with experts on society and politics.", "Longs entretiens posés avec des experts sur la société et la politique.", "مصاحبه‌های بلند و آرام با کارشناسان دربارهٔ جامعه و سیاست."), category = "other"),
    VideoChannel("UC4PasDd25MXqlXBogBw9CAg", "Mickaël Launay (Micmaths)", "B2–C1", d("Mathematics explained with enthusiasm and clarity.", "Les mathématiques expliquées avec enthousiasme et clarté.", "ریاضیات با شور و روشنی."), category = "other"),
    VideoChannel("UCV6uM3y-8TeO7JlCtcEN-Bg", "ScienceClic", "B2–C1", d("Animated physics and mathematics explainers.", "Vulgarisation animée de physique et de mathématiques.", "توضیح انیمیشنی فیزیک و ریاضی."), category = "other"),
    VideoChannel("UCsz9DiwPtgDvxJ-njWnieZw", "Passe-Science", "B2–C1", d("Science and everyday questions explained in short videos.", "Science et questions du quotidien expliquées en courtes vidéos.", "علم و پرسش‌های روزمره در ویدیوهای کوتاه."), category = "other"),
    VideoChannel("UC99LgIedzGD1GirhFGldfUQ", "EnjoyPhoenix", "B1–B2", d("Vlogs on daily life, lifestyle and wellbeing, in casual French.", "Vlogs sur le quotidien, le style de vie et le bien-être, en français décontracté.", "ولاگ دربارهٔ زندگی روزمره، سبک زندگی و سلامت، با فرانسوی محاوره‌ای."), category = "other"),
    VideoChannel("UCpWaR3gNAQGsX48cIlQC0qw", "Tibo InShape", "B1–B2", d("Sport, challenges and conversations in everyday spoken French.", "Sport, défis et conversations en français parlé du quotidien.", "ورزش، چالش و گفت‌وگو با فرانسوی گفتاری روزمره."), category = "other"),
    VideoChannel("UCL9aTJb0ur4sovxcppAopEw", "Inoxtag", "B1–B2", d("Adventure and challenge vlogs told in lively, youthful French.", "Vlogs d'aventure et de défis, racontés dans un français vivant et jeune.", "ولاگ‌های ماجراجویی و چالش با فرانسوی پرانرژی و جوانانه."), category = "other"),
    VideoChannel("UC5hqGTWVyQQSpsh-5pyFo8Q", "T'choupi", "A1–A2", d("Cartoons for young children in slow, simple French.", "Dessins animés pour jeunes enfants, en français lent et simple.", "کارتون‌های کودکانه با فرانسوی آرام و ساده."), category = "films"),
    VideoChannel("UCwXc5G-RAKu9oC2yO4cXmuw", "AlloCiné", "B1–C1", d("Trailers, interviews and film news in French.", "Bandes-annonces, interviews et actualité du cinéma en français.", "تریلر، مصاحبه و خبر سینما به فرانسوی."), category = "films"),
)

private val germanChannels = listOf(
    VideoChannel("UCbxb2fqe9oNgglAoYqsYOtQ", "Easy German", "A2–B2", d("Street interviews with everyday German and subtitles.", "Micro-trottoirs en allemand courant, avec sous-titres.", "مصاحبه‌های خیابانی با آلمانی روزمره و زیرنویس.")),
    VideoChannel("UCxUWIEL-USsiPak0Qy6_vVg", "Deutsch lernen mit der DW", "A1–C1", d("Deutsche Welle's German courses, including the series Nicos Weg.", "Les cours d'allemand de la Deutsche Welle, dont la série Nicos Weg.", "دوره‌های آلمانی دویچه‌وله، از جمله مجموعهٔ Nicos Weg.")),
    VideoChannel("UCe7Ni75nZGKtBG7j8dWE0iw", "Chill German", "A1–B1", d("Slow, simple listening practice for beginners.", "Écoute lente et simple pour débutants.", "تمرین شنیداری آرام و ساده برای مبتدی‌ها.")),
    VideoChannel("UCGJ9gQg6AKfjRmxTVS-8nzw", "Deutsch mit Lari", "A1–B1", d("Everyday vlogs in simple German for beginners.", "Vlogs du quotidien en allemand simple, pour débutants.", "ولاگ‌های روزمره با آلمانی ساده برای مبتدی‌ها.")),
    VideoChannel("UChyx8ibmFMTTe3aS_l_eaKA", "Comprehensible German", "A1–B1", d("Easy German explained with simple words and pictures.", "L'allemand facile, expliqué avec des mots simples et des images.", "آلمانی آسان با واژه‌های ساده و تصویر.")),
    VideoChannel("UCXntXBt2YKBO1xDni0EgjXA", "Slow German - lerne Deutsch mit Annik!", "A2–B2", d("Short texts about life and culture in Germany, read slowly.", "Courts textes sur la vie et la culture en Allemagne, lus lentement.", "متن‌های کوتاه دربارهٔ زندگی و فرهنگ آلمان که آرام خوانده می‌شوند.")),
    VideoChannel("UCaeT58uDMlPpBlwAYaxN0LA", "Learn German", "A1–B2", d("Lessons on grammar, vocabulary and exam preparation.", "Leçons de grammaire et de vocabulaire, préparation aux examens.", "درس‌های دستور و واژگان و آمادگی آزمون.")),
    VideoChannel("UCXQtWe9386khJaGivyO-c-w", "Lingster Academy", "A2–C1", d("Grammar and vocabulary explained in German by a teacher.", "Grammaire et vocabulaire expliqués en allemand par une enseignante.", "توضیح دستور و واژگان به زبان آلمانی توسط یک مدرس.")),
    VideoChannel("UCCAI6jmeW5hWz2-jaLPqLUQ", "Deutsch mit Marija", "A2–B2", d("Speaking practice and learning advice in German.", "Pratique de l'oral et conseils d'apprentissage en allemand.", "تمرین گفتار و نکته‌های یادگیری به آلمانی.")),
    VideoChannel("UCeVQK7ZPXDOAyjY0NYqmX-Q", "Benjamin - Der Deutschlehrer", "B1–C1", d("Everyday words, verbs and expressions explained in German.", "Mots, verbes et expressions du quotidien expliqués en allemand.", "توضیح واژه‌ها، فعل‌ها و اصطلاح‌های روزمره به آلمانی.")),
    VideoChannel("UCw0Ygh4XYRuCGPbSNpxQofA", "Natural. Fluent. German.", "B1–C1", d("Natural spoken German for learners who want to speak fluently.", "L'allemand parlé naturel, pour s'exprimer avec aisance.", "آلمانی گفتاری طبیعی برای روان صحبت کردن.")),
    VideoChannel("UCthmoIZKvuR1-KuwednkjHg", "Deutsch mit Rieke", "B2–C2", d("Similar verbs and fine points of grammar for advanced learners.", "Verbes proches et subtilités de grammaire, pour niveau avancé.", "فعل‌های مشابه و ریزه‌کاری‌های دستور برای سطح پیشرفته.")),
    VideoChannel("UCGyOkcUw1b3B_hb5G2klsTg", "ExpertlyGerman", "B2–C1", d("Advanced words and authentic expressions.", "Mots avancés et expressions authentiques.", "واژه‌های پیشرفته و اصطلاح‌های واقعی.")),
    VideoChannel("UCuziK4bUFRr3z62bE7FMDPQ", "logo!", "A2–B1", d("The news explained for children, in simple German.", "L'actualité expliquée aux enfants, en allemand simple.", "خبرها به زبان سادهٔ آلمانی برای کودکان."), category = "news"),
    VideoChannel("UC5NOEUbkLheQcaaRldYW5GA", "tagesschau", "B2–C1", d("News from Germany's public broadcaster ARD, clearly spoken.", "L'actualité de la chaîne publique ARD, clairement articulée.", "خبرهای شبکهٔ عمومی ARD با بیان واضح."), category = "news"),
    VideoChannel("UCeqKIgPQfNInOswGRWt48kQ", "ZDFheute Nachrichten", "B2–C1", d("News programmes and explainers from public broadcaster ZDF.", "Journaux et décryptages de la chaîne publique ZDF.", "برنامه‌های خبری و توضیحی شبکهٔ عمومی ZDF."), category = "news"),
    VideoChannel("UCMIgOXM2JEQ2Pv2d0_PVfcg", "DW Deutsch", "B2–C1", d("World news and background reports from Deutsche Welle.", "Actualité mondiale et reportages de fond de la Deutsche Welle.", "خبرهای جهان و گزارش‌های تحلیلی دویچه‌وله."), category = "news"),
    VideoChannel("UCACdxU3VrJIJc7ujxtHWs1w", "euronews (deutsch)", "B2–C1", d("European and world news in short reports.", "L'actualité européenne et internationale en courts reportages.", "خبرهای اروپا و جهان در گزارش‌های کوتاه."), category = "news"),
    VideoChannel("UCcweJsCV2TUP_kzMX25U-oQ", "BR24", "B2–C1", d("News and reports from Bavaria's public broadcaster.", "Actualités et reportages de la radio-télévision publique bavaroise.", "خبر و گزارش از رسانهٔ عمومی بایرن."), category = "news"),
    VideoChannel("UCSeil5V81-mEGB1-VNR7YEA", "ntv Nachrichten", "B2–C1", d("Rolling news, reports and interviews.", "Information en continu, reportages et interviews.", "خبر شبانه‌روزی، گزارش و مصاحبه."), category = "news"),
    VideoChannel("UCZMsvbAhhRblVGXmEXW8TSA", "WELT", "B2–C1", d("News channel: reports, live coverage and opinion.", "Chaîne d'information : reportages, directs et opinions.", "شبکهٔ خبری: گزارش، پخش زنده و دیدگاه."), category = "news"),
    VideoChannel("UC1w6pNGiiLdZgyNpXUnA4Zw", "SPIEGEL TV & DER SPIEGEL", "B2–C1", d("Reports and interviews from the news magazine Der Spiegel.", "Reportages et interviews du magazine Der Spiegel.", "گزارش‌ها و مصاحبه‌های مجلهٔ خبری اشپیگل."), category = "news"),
    VideoChannel("UCp02Io-l9Y7_Gd-MApFhnhA", "Zeit im Bild", "B2–C1", d("News from Austria's public broadcaster ORF.", "L'actualité de la chaîne publique autrichienne ORF.", "خبرهای شبکهٔ عمومی اتریش ORF."), category = "news"),
    VideoChannel("UCqdXpIZSamBceDmH8uOoTHA", "SRF News & Hintergründe", "B2–C1", d("News from Swiss public television; some speakers use Swiss German.", "L'actualité de la télévision publique suisse ; certains parlent suisse allemand.", "خبرهای تلویزیون عمومی سوئیس؛ بعضی گوینده‌ها به لهجهٔ سوئیسی حرف می‌زنند."), category = "news"),
    VideoChannel("UCLLibJTCy3sXjHLVaDimnpQ", "ARTEde", "B2–C1", d("Documentaries and reports on culture, society and history.", "Documentaires et reportages sur la culture, la société et l'histoire.", "مستند و گزارش دربارهٔ فرهنگ، جامعه و تاریخ."), category = "documentaries"),
    VideoChannel("UC7FeuS5wwfSR9IwOPkBV7SQ", "ZDFinfo Dokus & Reportagen", "B2–C1", d("Full-length documentaries on history, politics and society.", "Documentaires complets sur l'histoire, la politique et la société.", "مستندهای کامل دربارهٔ تاریخ، سیاست و جامعه."), category = "documentaries"),
    VideoChannel("UCA3mpqm67CpJ13YfA8qAnow", "Terra X History", "B2–C1", d("History documentaries with clear narration.", "Documentaires d'histoire avec une narration claire.", "مستندهای تاریخی با روایت روشن."), category = "documentaries"),
    VideoChannel("UC5E9-r42JlymhLPnDv2wHuA", "Terra X Lesch & Co", "B2–C1", d("Professor Harald Lesch explains science and the universe.", "Le professeur Harald Lesch explique la science et l'univers.", "پروفسور هارالد لش علم و کیهان را توضیح می‌دهد."), category = "documentaries"),
    VideoChannel("UCsVWpmoRsNAWZb59b6Pt9Kg", "MrWissen2go Geschichte", "B1–C1", d("History explained clearly in short videos.", "L'histoire expliquée clairement en courtes vidéos.", "توضیح روشن تاریخ در ویدیوهای کوتاه."), category = "documentaries"),
    VideoChannel("UCUuab1dctZzN5ZmRmQnTzkg", "WDR Doku", "B2–C1", d("Documentaries about people and everyday life.", "Documentaires sur les gens et la vie quotidienne.", "مستندهایی دربارهٔ مردم و زندگی روزمره."), category = "documentaries"),
    VideoChannel("UCTPAHk1b-h-WGQn9cfGlw2Q", "NDR Doku", "B2–C1", d("Reports on life and people in northern Germany.", "Reportages sur la vie et les gens du nord de l'Allemagne.", "گزارش‌هایی دربارهٔ زندگی و مردم شمال آلمان."), category = "documentaries"),
    VideoChannel("UCH1kA4LQsyjKeW0mPLOAdGQ", "DW Doku", "B2–C1", d("Documentaries on culture, science and world affairs.", "Documentaires sur la culture, la science et le monde.", "مستندهایی دربارهٔ فرهنگ، علم و جهان."), category = "documentaries"),
    VideoChannel("UCLoWcRy-ZjA-Erh0p_VDLjQ", "Y-Kollektiv", "B2–C1", d("Young reporters look into social topics.", "De jeunes reporters explorent des sujets de société.", "خبرنگاران جوان موضوع‌های اجتماعی را بررسی می‌کنند."), category = "documentaries"),
    VideoChannel("UCfa7jJFYnn3P5LdJXsFkrjw", "STRG_F", "B2–C1", d("Investigative reports in everyday spoken German.", "Reportages d'investigation en allemand parlé courant.", "گزارش‌های تحقیقی با آلمانی گفتاری روزمره."), category = "documentaries"),
    VideoChannel("UCQtsd17U8NOM1VRI8oxdwiQ", "CHECKER WELT", "A2–B1", d("Children's reports that explain the world in simple German.", "Reportages pour enfants qui expliquent le monde en allemand simple.", "گزارش‌های کودکانه که جهان را با آلمانی ساده توضیح می‌دهند."), category = "documentaries"),
    VideoChannel("UCRWSxXBnz9IRS4SgRhG2wpQ", "Die Maus", "A2–B1", d("How everyday things are made, explained simply.", "Comment sont fabriqués les objets du quotidien, expliqué simplement.", "توضیح سادهٔ اینکه چیزهای روزمره چگونه ساخته می‌شوند."), category = "documentaries"),
    VideoChannel("UCwRH985XgMYXQ6NxXDo8npw", "Dinge Erklärt – Kurzgesagt", "B2–C1", d("Animated science explainers; the German version of Kurzgesagt.", "Vulgarisation scientifique animée ; la version allemande de Kurzgesagt.", "ویدیوهای انیمیشنی علمی؛ نسخهٔ آلمانی Kurzgesagt."), category = "other"),
    VideoChannel("UCZHpIFMfoJJ_1QxNGLJTzyA", "MrWissen2go", "B1–C1", d("Politics and current affairs explained clearly.", "La politique et l'actualité expliquées clairement.", "توضیح روشن سیاست و رویدادهای روز."), category = "other"),
    VideoChannel("UCyHDQ5C6z1NDmJ4g6SerW8g", "MAITHINK X", "B2–C1", d("Science and health questions checked with humour.", "Questions de science et de santé vérifiées avec humour.", "بررسی پرسش‌های علمی و سلامت با چاشنی طنز."), category = "other"),
    VideoChannel("UC1Y7onDsPyfP-lu--SXF-ew", "Quarks", "B2–C1", d("Everyday science questions explained by WDR journalists.", "Les questions de science du quotidien expliquées par la WDR.", "توضیح پرسش‌های علمی روزمره توسط شبکهٔ WDR."), category = "other"),
    VideoChannel("UC1XrG1M_hw8103zO2x-oivg", "Galileo", "B1–B2", d("Reports on technology, food and curious facts.", "Reportages sur la technique, l'alimentation et des faits insolites.", "گزارش‌هایی دربارهٔ فناوری، غذا و دانستنی‌ها."), category = "other"),
    VideoChannel("UCKGMHVipEvuZudhHD05FOYA", "Simplicissimus", "B2–C1", d("Video essays on society, media and history.", "Essais vidéo sur la société, les médias et l'histoire.", "ویدیوهای تحلیلی دربارهٔ جامعه، رسانه و تاریخ."), category = "other"),
    VideoChannel("UCesjlAoEgN_Sz_cKTvKEmmw", "Doktor Whatson", "B2–C1", d("Science, technology and the future in clear German.", "Science, technologie et avenir, en allemand clair.", "علم، فناوری و آینده به آلمانی روشن."), category = "other"),
    VideoChannel("UCjhkuC_Pi85wGjnB0I1ydxw", "extra 3", "C1–C2", d("Political satire from public television.", "Satire politique de la télévision publique.", "طنز سیاسی از تلویزیون عمومی."), category = "other"),
    VideoChannel("UCFqcNI0NaAA21NS9W3ExCRg", "ZDF heute-show", "C1–C2", d("Weekly news satire with Oliver Welke.", "Satire hebdomadaire de l'actualité avec Oliver Welke.", "طنز خبری هفتگی با اولیور ولکه."), category = "other"),
    VideoChannel("UCNNEMxGKV1LsKZRt4vaIbvw", "ZDF MAGAZIN ROYALE", "C1–C2", d("Satire and investigations with Jan Böhmermann.", "Satire et enquêtes avec Jan Böhmermann.", "طنز و گزارش تحقیقی با یان بومرمان."), category = "other"),
    VideoChannel("UCdoEOMoNFwsCAABHXmxNHtA", "NightWash club", "B2–C2", d("Stand-up comedy in fast, colloquial German.", "Stand-up en allemand rapide et familier.", "استندآپ کمدی با آلمانی سریع و محاوره‌ای."), category = "other"),
    VideoChannel("UCNclt7O1bO7hz8Mari68neg", "Peppa Pig Deutsch - Offizieller Kanal", "A1–A2", d("Short cartoon episodes with simple everyday German.", "Courts épisodes de dessin animé en allemand simple.", "قسمت‌های کوتاه کارتونی با آلمانی سادهٔ روزمره."), category = "films"),
    VideoChannel("UCRmdnsnElWlSHS5VM2kV4Uw", "Caillou Deutsch - WildBrain", "A1–A2", d("A cartoon about a little boy's daily life, with simple sentences.", "Un dessin animé sur le quotidien d'un petit garçon, avec des phrases simples.", "کارتونی دربارهٔ زندگی روزمرهٔ یک پسربچه، با جمله‌های ساده."), category = "films"),
    VideoChannel("UCkYs7CD2fGjsrHyBafws02w", "Sesamstraße", "A1–A2", d("Short scenes and songs for children in clear German.", "Courtes scènes et chansons pour enfants, en allemand clair.", "صحنه‌های کوتاه و آهنگ‌های کودکانه با آلمانی روشن."), category = "films"),
    VideoChannel("UCA_DdzBmf5yNaxMpVGwZV4g", "Mascha und der Bär", "A1–A2", d("A cartoon with short, simple dialogues.", "Un dessin animé aux dialogues courts et simples.", "کارتونی با گفت‌وگوهای کوتاه و ساده."), category = "films"),
    VideoChannel("UCx-LlEGFXPe74sV83VNfe0Q", "ZDFchen", "A1–A2", d("Series for young children from public broadcaster ZDF.", "Séries pour jeunes enfants de la chaîne publique ZDF.", "مجموعه‌های کودکانه از شبکهٔ عمومی ZDF."), category = "films"),
    VideoChannel("UCXa_Oq65-bXDim7ZbBraXcw", "Bibi Blocksberg TV", "A2–B1", d("Episodes about a young witch, with natural dialogue.", "Les aventures d'une jeune sorcière, aux dialogues naturels.", "ماجراهای یک جادوگر نوجوان با گفت‌وگوهای طبیعی."), category = "films"),
    VideoChannel("UCOL10n-as9dXO2qtjjFUQbQ", "KinoCheck", "B1–C1", d("Film and series trailers in German.", "Bandes-annonces de films et de séries en allemand.", "تریلر فیلم‌ها و سریال‌ها به آلمانی."), category = "films"),
)

private val spanishChannels = listOf(
    VideoChannel("UCouyFdE9-Lrjo3M_2idKq1A", "Dreaming Spanish", "A1–C1", d("Stories and immersion at several levels.", "Histoires et immersion à plusieurs niveaux.", "داستان و تمرین شنیداری در چند سطح.")),
    VideoChannel("UCAL4AMMMXKxHDu3FqZV6CbQ", "Easy Spanish", "A1–B2", d("Street interviews in Spain and Mexico.", "Micro-trottoirs en Espagne et au Mexique.", "مصاحبه‌های خیابانی در اسپانیا و مکزیک.")),
    VideoChannel("UCoHJ7PkM6T92LwgJgrnDhWA", "Español con Juan", "A2–B2", d("Stories and everyday Spanish from Spain.", "Histoires et espagnol courant d’Espagne.", "داستان و اسپانیایی روزمرهٔ اسپانیا.")),
    VideoChannel("UCqNXeDiSHSXD5fPLjhHYVHA", "Spanish Boost with Martin", "A1–B2", d("Listening practice with clear, natural Spanish.", "Exercices d’écoute en espagnol clair et naturel.", "تمرین شنیداری با اسپانیایی روشن و طبیعی.")),
    VideoChannel("UC9yudInUYzMh9H4gJs4DrHg", "Butterfly Spanish", "A1–B1", d("Mexican Spanish grammar and vocabulary.", "Grammaire et vocabulaire de l’espagnol mexicain.", "دستور و واژگان اسپانیایی مکزیک.")),
    VideoChannel("UCIdFcLCIJQ_YMrormG_nU8w", "Why Not Spanish?", "A2–B2", d("Listening and conversation from Colombia.", "Écoute et conversation en espagnol colombien.", "تمرین شنیدن و گفت‌وگو با اسپانیایی کلمبیا.")),
    VideoChannel("UC67BDv__7er_ZaYKqhOSOFQ", "Hola Spanish", "A1–B2", d("Grammar and pronunciation with an Argentine teacher.", "Grammaire et prononciation avec une professeure argentine.", "دستور و تلفظ با مدرس آرژانتینی.")),
    VideoChannel("UCj2Gb3Zq814Fruw7Kpc5QIQ", "Español Automático | Speak Spanish Naturally", "A2–C1", d("Podcasts and expressions for fluent speaking.", "Podcasts et expressions pour parler avec aisance.", "پادکست و اصطلاح برای روان صحبت کردن.")),
    VideoChannel("UCoT2EhKDzP6kjTdIMD1vInw", "Linguriosa", "B2–C1", d("Spanish linguistics and the history of words.", "Linguistique espagnole et histoire des mots.", "زبان‌شناسی اسپانیایی و تاریخ واژه‌ها.")),
    VideoChannel("UCB48D9vFzR2OKW53uI4q5Aw", "How to Spanish Podcast", "A2–B2", d("Mexican conversations about daily life and culture.", "Conversations mexicaines sur la vie quotidienne et la culture.", "گفت‌وگوهای مکزیکی دربارهٔ زندگی روزمره و فرهنگ.")),
    VideoChannel("UCeJguGZvG8yKQW6ZAgG060Q", "Mextalki - Learn Mexican Spanish", "A2–C1", d("Mexican slang and conversations for learners.", "Argot mexicain et conversations pour les apprenants.", "اصطلاحات عامیانهٔ مکزیکی و گفت‌وگو برای زبان‌آموزان.")),
    VideoChannel("UCuvOWBdv3vqahioA4C3fLyQ", "Spanish with Vicente", "B1–C1", d("Vocabulary, conversation and DELE practice.", "Vocabulaire, conversation et préparation au DELE.", "واژگان، گفت‌وگو و تمرین آزمون DELE.")),
    VideoChannel("UCfG2VhlQgy5bHGmkpeKcjVA", "Spanish After Hours", "A1–B1", d("Stories and vlogs in clear Spanish from Spain.", "Histoires et vlogs en espagnol clair d’Espagne.", "داستان و ولاگ با اسپانیایی روشنِ اسپانیا.")),
    VideoChannel("UCiCwYsOVt-EirMwYht345MQ", "Español con María - Spanish with María", "A1–B2", d("Colombian Spanish and everyday expressions.", "Espagnol colombien et expressions courantes.", "اسپانیایی کلمبیا و اصطلاح‌های روزمره.")),
    VideoChannel("UCjeiOtq3Uh0wmviSPQnHVOg", "Spanish with Alma", "A1–B1", d("Short stories told in accessible Spanish.", "Histoires courtes racontées en espagnol accessible.", "داستان‌های کوتاه با اسپانیایی آسان.")),
    VideoChannel("UCjTIEnsvhWPvrBqtRkB1cLA", "Spanish and Go", "A2–B2", d("Travel and daily life in Latin America.", "Voyages et vie quotidienne en Amérique latine.", "سفر و زندگی روزمره در آمریکای لاتین.")),
    VideoChannel("UC7QZIf0dta-XPXsp9Hv4dTw", "RTVE Noticias", "B2–C1", d("Reporting from Spain’s public broadcaster.", "Reportages de la télévision publique espagnole.", "گزارش‌های رسانهٔ عمومی اسپانیا."), category = "news"),
    VideoChannel("UCT4Jg8h03dD0iN3Pb5L0PMA", "DW Español", "B2–C1", d("World news and reporting in Spanish.", "Actualité internationale et reportages en espagnol.", "خبرهای جهان و گزارش به اسپانیایی."), category = "news"),
    VideoChannel("UCUBIrDsIVzRpKsClMlSlTpQ", "BBC News Mundo", "B2–C1", d("News and explanations for Latin American audiences.", "Actualités et explications pour le public latino-américain.", "خبر و توضیح برای مخاطبان آمریکای لاتین."), category = "news"),
    VideoChannel("UCpyYUq9kcBMLPlfE8EzguvA", "National Geographic España", "B2–C1", d("Wildlife, travel and science in Spanish.", "Faune, voyages et science en espagnol.", "حیات وحش، سفر و علم به اسپانیایی."), category = "documentaries"),
    VideoChannel("UCdwdFOhBP9CoAOlHDTmTxaw", "Un Mundo Inmenso", "B1–C1", d("Geography stories narrated in Argentine Spanish.", "Récits de géographie en espagnol argentin.", "داستان‌های جغرافیا با اسپانیایی آرژانتین."), category = "documentaries"),
    VideoChannel("UCBIMW0ZhwULY_x7fdaPRPiQ", "Pero eso es otra Historia", "B2–C1", d("History told through maps and illustrations.", "Histoire racontée avec cartes et illustrations.", "تاریخ با نقشه و تصویر."), category = "documentaries"),
    VideoChannel("UCv05qOuJ6Igbe-EyQibJgwQ", "Academia Play", "B1–C1", d("Illustrated lessons on history and culture.", "Leçons illustrées sur l’histoire et la culture.", "درس‌های تصویری دربارهٔ تاریخ و فرهنگ."), category = "documentaries"),
    VideoChannel("UCshVTOdmZLdLj8LTV1j_0uw", "Sé Curioso — TED-Ed", "B1–C1", d("Animated TED-Ed lessons in Spanish.", "Leçons animées de TED-Ed en espagnol.", "درس‌های پویانمایی TED-Ed به اسپانیایی."), category = "other"),
    VideoChannel("UCbdSYaPD-lr1kW27UJuk8Pw", "QuantumFracture", "B2–C1", d("Animated explanations of physics.", "Explications animées de physique.", "توضیح‌های پویانمایی دربارهٔ فیزیک."), category = "other"),
    VideoChannel("UCns-8DssCBba7M4nu7wk7Aw", "Date un Voltio", "B2–C1", d("Physics and technology explained in Spanish.", "Physique et technologie expliquées en espagnol.", "توضیح فیزیک و فناوری به اسپانیایی."), category = "other"),
    VideoChannel("UC52hytXteCKmuOzMViTK8_w", "CdeCiencia", "B2–C1", d("Astronomy and science for a broad audience.", "Astronomie et science pour le grand public.", "نجوم و علم برای عموم."), category = "other"),
    VideoChannel("UCa3DVlGH2_QhvwuWlPa6MDQ", "Jaime Altozano", "B2–C1", d("Music theory and how songs are made.", "Théorie musicale et découverte de la création des chansons.", "نظریهٔ موسیقی و شیوهٔ ساخت ترانه‌ها."), category = "other"),
    VideoChannel("UCECJDeK0MNapZbpaOzxrUPA", "Luisito Comunica", "B1–C1", d("Travel vlogs in colloquial Mexican Spanish.", "Vlogs de voyage en espagnol familier du Mexique.", "ولاگ‌های سفر به اسپانیایی محاوره‌ای مکزیک."), category = "other"),
    VideoChannel("UCX16cLWl6dCjlZMgUBxgGkA", "CuriosaMente", "B1–C1", d("Animated science and culture in Mexican Spanish.", "Science et culture en animation, en espagnol mexicain.", "علم و فرهنگ در پویانمایی با اسپانیایی مکزیک."), category = "other"),
    VideoChannel("UCnB5W_ZJgiDFnklejRGADxw", "Pocoyó Español", "A1–A2", d("Short cartoons with simple language.", "Dessins animés courts au langage simple.", "کارتون‌های کوتاه با زبان ساده."), category = "films"),
    VideoChannel("UCaVPhFg-Ax873wvhbNitsrQ", "El Robot de Platón", "B2–C1", d("Science questions answered in Peruvian Spanish.", "Réponses à des questions scientifiques en espagnol péruvien.", "پاسخ به پرسش‌های علمی با اسپانیایی پرو."), category = "other"),
)

private val russianChannels = listOf<VideoChannel>(
    VideoChannel("UCxvt-g7JsPNnEn8tUtZZBBg", "Easy Russian", "A2–B2", d("Street interviews introduce everyday Russian.", "Des interviews de rue font découvrir le russe du quotidien.", "مصاحبه‌های خیابانی شما را با روسی روزمره آشنا می‌کنند.")),
    VideoChannel("UCklUqFEcJqFnWKEBozw5p4g", "Russian With Max", "B1–C1", d("Max talks about daily life in clear Russian for learners.", "Max parle de la vie quotidienne dans un russe clair pour les apprenants.", "مکس با روسی شمرده و روشن از زندگی روزمره می‌گوید.")),
    VideoChannel("UCDNbk-uX4D6nsthi8L03fng", "Comprehensible Russian", "A1–B1", d("Slow, visual lessons help beginners understand Russian.", "Des leçons lentes et illustrées aident les débutants à comprendre le russe.", "درس‌های آرام و تصویری به مبتدی‌ها کمک می‌کند روسی را بفهمند.")),
    VideoChannel("UCyJznKYS9kkP7RWWq3YAbFw", "Real Russian Club", "A1–B2", d("Daria teaches Russian grammar, listening and speaking.", "Daria enseigne la grammaire, l’écoute et l’expression orale en russe.", "داریا دستور زبان، شنیدار و گفتار روسی را آموزش می‌دهد.")),
    VideoChannel("UCF0ZeqSkybD1aFtFxjA8z9w", "Russian Progress", "A2–B2", d("Subtitled videos build Russian through natural listening.", "Des vidéos sous-titrées font progresser en russe par l’écoute naturelle.", "ویدیوهای زیرنویس‌دار روسی شما را با شنیدن طبیعی تقویت می‌کنند.")),
    VideoChannel("UCtMqRKjQcFJoq4TOIdHDiew", "Be Fluent in Russian", "A2–B2", d("Fedor explains Russian words, grammar and usage.", "Fedor explique le vocabulaire, la grammaire et l’usage du russe.", "فیودور واژه‌ها، دستور زبان و کاربردهای روسی را توضیح می‌دهد.")),
    VideoChannel("UCUg_JDaHFAPEiFGDMddoIzA", "RussianPod101", "A1–B1", d("Short lessons cover basic vocabulary and phrases.", "De courtes leçons présentent le vocabulaire et les phrases de base.", "درس‌های کوتاه، واژه‌ها و عبارت‌های پایه را آموزش می‌دهند.")),
    VideoChannel("UCtZ7CepLxk_dSbsbRFgPaFw", "Russian with Anastasia", "A2–B2", d("Anastasia practises vocabulary and listening with learners.", "Anastasia fait travailler le vocabulaire et l’écoute.", "آناستازیا واژگان و مهارت شنیدن را با زبان‌آموزان تمرین می‌کند.")),
    VideoChannel("UCcZfmnPdD6ZgzzuD3fm6WIQ", "Sergey Storyteller", "A1–B1", d("Stories in simple Russian train your listening.", "Des histoires en russe simple entraînent l’écoute.", "داستان‌هایی به روسی ساده، گوش شما را تقویت می‌کنند.")),
    VideoChannel("UCOUSkEv4d3thPSUHaEr8meQ", "In Simple Russian", "A2–B1", d("A calm podcast told entirely in easy Russian.", "Un podcast paisible entièrement en russe facile.", "پادکستی آرام که کاملاً به روسی ساده است.")),
    VideoChannel("UCDbpAegmUoQcILqhMtYC1AQ", "Daily Russian", "A2–B1", d("Alina tells short stories and shows daily life in Russian.", "Alina raconte des histoires et montre le quotidien en russe.", "آلینا داستان‌های کوتاه تعریف می‌کند و زندگی روزمره را به روسی نشان می‌دهد.")),
    VideoChannel("UCymAc4YKWYjDqNnLoK7m-2A", "Amazing Russian", "A1–B1", d("Structured lessons on basic grammar and vocabulary.", "Des leçons structurées sur la grammaire et le vocabulaire de base.", "درس‌های مرحله‌به‌مرحلهٔ دستور زبان و واژگان پایه.")),
    VideoChannel("UCd99oM7GvrWrVoaz1i_6fwA", "Russian with Dasha", "A2–B2", d("Dasha shares study advice and listening practice.", "Dasha donne des conseils d’apprentissage et des exercices d’écoute.", "داشا راهکارهای یادگیری و تمرین شنیداری ارائه می‌کند.")),
    VideoChannel("UCDjKZQs24IDWz_c0_yQH5Gg", "Slow Russian Stories with Anastasia", "A1–B1", d("Very slow stories for beginners.", "Des histoires très lentes pour débutants.", "داستان‌هایی بسیار آرام برای مبتدی‌ها.")),
    VideoChannel("UCZEqXoz7G4sPniv_hJJbVhw", "Olga Matvey", "B1–B2", d("Olga cooks home-style dishes step by step.", "Olga prépare des plats maison étape par étape.", "اولگا غذاهای خانگی را قدم‌به‌قدم می‌پزد."), category = "other"),
    VideoChannel("UC5hcH25pD-rgIlQvzErgE7A", "oblomoff", "B1–C1", d("Home recipes with exact quantities.", "Des recettes maison avec des quantités précises.", "دستور غذاهای خانگی با اندازه‌های دقیق."), category = "other"),
    VideoChannel("UC3LOcZujdjWltMeTWCXaLgg", "Едим Дома", "B1–C1", d("Recipes and food tips for home cooks.", "Des recettes et des conseils culinaires pour la maison.", "دستور غذا و نکته‌های آشپزی خانگی."), category = "other"),
    VideoChannel("UC3KKTJ-z5RmBqNtleRBl7fQ", "Всегда Вкусно!", "B1–B2", d("Easy everyday and holiday recipes.", "Des recettes faciles pour tous les jours et les fêtes.", "دستورهای آسان برای هر روز و روزهای جشن."), category = "other"),
    VideoChannel("UCsMLYhyPAaVvUhwZn7T5MNA", "Юлия Высоцкая", "B1–C1", d("Julia shares recipes and home inspiration.", "Julia partage des recettes et des idées pour la maison.", "یولیا دستور غذا و ایده‌هایی برای خانه معرفی می‌کند."), category = "other"),
    VideoChannel("UCgeval0um2gyuRhP1qch8Uw", "GadgetChef", "B1–B2", d("A chef explains sauces and kitchen techniques.", "Un chef explique les sauces et les techniques de cuisine.", "یک سرآشپز سس‌ها و فنون آشپزی را توضیح می‌دهد."), category = "other"),
    VideoChannel("UCwZ6TJuh2PsR83k5PkkQx4A", "Luda Easy Cook", "B1–B2", d("Simple dishes for family and guests.", "Des plats simples pour la famille et les invités.", "غذاهای ساده برای خانواده و مهمان."), category = "other"),
    VideoChannel("UCVgvnGSFU41kIhEc09aztEg", "Arzamas", "B2–C1", d("Lectures on culture, history and literature.", "Des conférences sur la culture, l’histoire et la littérature.", "درس‌گفتارهایی دربارهٔ فرهنگ، تاریخ و ادبیات."), category = "documentaries"),
    VideoChannel("UCQkXs-5n3awzvGOSvxRsOzw", "Эрмитаж", "B2–C1", d("The State Hermitage presents its collections and exhibitions.", "L’Ermitage présente ses collections et ses expositions.", "موزهٔ ارمیتاژ مجموعه‌ها و نمایشگاه‌هایش را معرفی می‌کند."), category = "documentaries"),
    VideoChannel("UCCJR2fHtwpHs5eYirnbCNQA", "Третьяковская галерея", "B2–C1", d("Films and lectures about Russian art.", "Des films et des conférences sur l’art russe.", "فیلم‌ها و سخنرانی‌هایی دربارهٔ هنر روسیه."), category = "documentaries"),
    VideoChannel("UCw-SvnADFRiC87aKAuzZcXQ", "Пушкинский музей", "B2–C1", d("Exhibitions and lectures from the Pushkin Museum.", "Expositions et conférences du musée Pouchkine.", "نمایشگاه‌ها و سخنرانی‌های موزهٔ پوشکین."), category = "documentaries"),
    VideoChannel("UCSZujkjLtAKbTCieGdpDP5Q", "Garage", "B2–C1", d("Lectures and talks on contemporary art.", "Conférences et débats sur l’art contemporain.", "سخنرانی و گفت‌وگو دربارهٔ هنر معاصر."), category = "documentaries"),
    VideoChannel("UCCpJKEslyLjhxhc8NVbf5ag", "Полка", "B2–C1", d("Podcasts about Russian literature.", "Des podcasts sur la littérature russe.", "پادکست‌هایی دربارهٔ ادبیات روسی."), category = "documentaries"),
    VideoChannel("UCxKXuwuFxXA8ovD_gAE4qFQ", "Государственный исторический музей", "B2–C1", d("Stories about objects in the State Historical Museum.", "Des récits sur les objets du Musée historique d’État.", "روایت‌هایی دربارهٔ اشیای موزهٔ تاریخ دولتی."), category = "documentaries"),
    VideoChannel("UCwJ3S2Ix7aI1BhHexDJlmEg", "КХЛ", "B1–C1", d("Ice hockey highlights and match reviews.", "Résumés et temps forts de hockey sur glace.", "خلاصه و صحنه‌های برتر مسابقه‌های هاکی روی یخ."), category = "other"),
    VideoChannel("UCDkzI249yRSmKfcYJZOlQUw", "ФК Зенит", "B1–C1", d("Interviews and club life at Zenit football club.", "Interviews et vie du club de football Zénit.", "مصاحبه‌ها و حال‌وهوای باشگاه فوتبال زنیت."), category = "other"),
    VideoChannel("UCgki8WHtFvVlcqgCocQVhhQ", "ФК Спартак Москва", "B1–C1", d("Player interviews and games from Spartak Moscow.", "Interviews de joueurs et jeux du Spartak Moscou.", "مصاحبه و سرگرمی با بازیکنان اسپارتاک مسکو."), category = "other"),
    VideoChannel("UCXA22L0X3bdXwHpufPuRv-w", "Йога с Натальей Полянской", "A2–B2", d("Guided yoga with clear spoken instructions.", "Yoga guidé avec des consignes claires.", "تمرین یوگا با راهنمایی گفتاری روشن."), category = "other"),
    VideoChannel("UCdwRBTP5LBk86EtX5Iv_6ow", "Yoga Work", "A2–B2", d("Yoga and Pilates for posture and flexibility.", "Yoga et pilates pour la posture et la souplesse.", "یوگا و پیلاتس برای اصلاح قامت و انعطاف بدن."), category = "other"),
    VideoChannel("UCI6fRMt5jDqtOL4ZNeRjKtQ", "Фитнес дома с Колсановой", "A2–B2", d("Short home workouts.", "De courtes séances d’entraînement à la maison.", "تمرین‌های کوتاه ورزشی در خانه."), category = "other"),
    VideoChannel("UC8zQiuT0m1TELequJ5sp5zw", "BBC News Русская служба", "B2–C1", d("World news and explainers from the BBC.", "Actualité internationale et décryptages de la BBC.", "اخبار جهان و گزارش‌های تحلیلی بی‌بی‌سی."), category = "news"),
    VideoChannel("UCXoAjrdHFa2hEL3Ug8REC1w", "DW на русском", "B2–C1", d("News and features from Germany’s international broadcaster.", "Actualités et reportages de la radio-télévision internationale allemande.", "خبر و گزارش از رسانهٔ بین‌المللی آلمان."), category = "news"),
    VideoChannel("UCJmklJ8Q-Q4yWIRsqMrGbjQ", "RFI на русском", "B2–C1", d("News and interviews from Radio France Internationale.", "Actualités et entretiens de Radio France Internationale.", "خبر و مصاحبه از رادیو بین‌المللی فرانسه."), category = "news"),
    VideoChannel("UCSPd93is2UQsd_jZ6yHBfqQ", "ПостНаука", "B2–C1", d("Researchers explain their fields.", "Des chercheurs expliquent leurs domaines.", "پژوهشگران رشتهٔ خود را توضیح می‌دهند."), category = "documentaries"),
    VideoChannel("UCSaVoRErW4kqKsDqExs2MXA", "SciOne", "B2–C1", d("Videos and talks about new science.", "Vidéos et entretiens sur la science actuelle.", "ویدیو و گفت‌وگو دربارهٔ دستاوردهای تازهٔ علم."), category = "documentaries"),
    VideoChannel("UCY6zVRa3Km52bsBmpyQnk6A", "Vert Dider", "B2–C1", d("Popular science videos voiced in Russian.", "Des vidéos de vulgarisation doublées en russe.", "ویدیوهای علمی همگانی با دوبلهٔ روسی."), category = "documentaries"),
    VideoChannel("UCMR8RxR6J8U5QIJmUTADLAA", "QWERTY", "B2–C1", d("Short science and technology news.", "De brèves actualités scientifiques et techniques.", "خبرهای کوتاه علم و فناوری."), category = "documentaries"),
    VideoChannel("UCmeHX75iiqezgdKgYfrFKSA", "Антропогенез.ру", "B2–C1", d("Human origins and archaeology, with myth checking.", "Origines de l’homme et archéologie, contre les idées reçues.", "خاستگاه انسان و باستان‌شناسی، همراه با نقد باورهای نادرست."), category = "documentaries"),
    VideoChannel("UC09VpabKaMl-CAq5piB_7oA", "Учёные против мифов", "B2–C1", d("Scientists’ talks that debunk popular myths.", "Des scientifiques démontent les idées reçues.", "دانشمندان افسانه‌های رایج را نقد می‌کنند."), category = "documentaries"),
    VideoChannel("UCY03gpyR__MuJtBpoSyIGnw", "Droider", "B2–C1", d("Phones and gadgets explained.", "Les téléphones et gadgets expliqués.", "آشنایی با گوشی‌ها و ابزارهای دیجیتال."), category = "documentaries"),
    VideoChannel("UClk8C-ve3vb96jSqltT05wA", "НаукаPRO", "B2–C1", d("Lectures on history and science.", "Conférences d’histoire et de sciences.", "سخنرانی‌هایی دربارهٔ تاریخ و علم."), category = "documentaries"),
    VideoChannel("UCt7sv-NKh44rHAEb-qCCxvA", "Wylsacom", "B2–C1", d("Reviews of phones and new technology.", "Tests de téléphones et de nouvelles technologies.", "بررسی گوشی‌ها و فناوری‌های تازه."), category = "documentaries"),
    VideoChannel("UCMgAJsnI00fDZ592Fh5PCWQ", "Русское географическое общество", "B1–C1", d("Nature and expeditions from the Russian Geographical Society.", "Nature et expéditions de la Société géographique russe.", "طبیعت و سفرهای اکتشافی انجمن جغرافیای روسیه."), category = "documentaries"),
    VideoChannel("UCgovv1nO7nnCwulSBa2Kjsw", "Bogdan Bulychev", "B1–C1", d("Road expeditions across remote regions.", "Expéditions routières dans des régions reculées.", "سفرهای جاده‌ای به سرزمین‌های دورافتاده."), category = "documentaries"),
    VideoChannel("UCsCl7UVfq16tbILpVgHdlEw", "Клуб путешествий Михаила Кожухова", "B1–C1", d("A travel journalist shares places and people.", "Un journaliste voyageur raconte des lieux et des rencontres.", "روزنامه‌نگاری جهانگرد از سرزمین‌ها و مردمانشان می‌گوید."), category = "documentaries"),
    VideoChannel("UCHS2LM1n3f5cyL-ebgkqyLw", "Союзмультфильм", "A2–B2", d("Cartoons from the official studio.", "Des dessins animés du studio officiel.", "کارتون‌های استودیوی رسمی سایوزمولت‌فیلم."), category = "films"),
    VideoChannel("UC5A-Wp9ujcr5g9sYagAafEA", "Смешарики", "A2–B1", d("Friendly round characters in short stories.", "De courtes histoires avec de sympathiques personnages tout ronds.", "ماجراهای کوتاه شخصیت‌های گرد و دوست‌داشتنی."), category = "films"),
    VideoChannel("UCRv76wLBC73jiP7LX4C3l8Q", "Маша и Медведь", "A1–B1", d("The adventures of Masha and the Bear.", "Les aventures de Macha et l’Ours.", "ماجراهای ماشا و خرس."), category = "films"),
    VideoChannel("UCh4LXQWe5NG1gCcZxZLMd7Q", "Фиксики", "A2–B1", d("Tiny heroes explain how things work.", "De petits héros expliquent le fonctionnement des objets.", "قهرمانان کوچک طرز کار وسایل را توضیح می‌دهند."), category = "films"),
    VideoChannel("UCfDRjvQuyBA3YT0aXQ0DtLw", "Что? Где? Когда?", "B2–C1", d("The famous team quiz show and interviews.", "Le célèbre jeu télévisé de réflexion et des entretiens.", "مسابقهٔ فکری مشهور و گفت‌وگو با بازیکنانش."), category = "other"),
    )
private val italianChannels = listOf<VideoChannel>(
    VideoChannel("UChpDG_WQkf_2tgLUr9xTR0g", "Easy Italian", "A2–B2", d("Street interviews and lessons introduce everyday Italian.", "Des interviews de rue et des leçons font découvrir l’italien du quotidien.", "مصاحبه‌های خیابانی و درس‌های این کانال شما را با زبان ایتالیایی روزمره آشنا می‌کنند.")),
    VideoChannel("UChJtl-bJFgQit_BmjL5axtg", "Italiano Automatico", "A2–B2", d("Alberto teaches Italian through stories and everyday conversations.", "Alberto enseigne l’italien à travers des histoires et des conversations du quotidien.", "آلبرتو با داستان‌ها و گفت‌وگوهای روزمره زبان ایتالیایی یاد می‌دهد.")),
    VideoChannel("UCnVc-IW8Q98qFmQcXla5FdQ", "Learn Italian with Lucrezia", "A2–B2", d("Lucrezia explains grammar and shares scenes from daily life.", "Lucrezia explique la grammaire et partage des scènes de la vie quotidienne.", "لوکرتسیا دستور زبان را توضیح می‌دهد و لحظه‌هایی از زندگی روزمره را نشان می‌دهد.")),
    VideoChannel("UCegEedDeryCYSVT7eBCm-RQ", "Podcast Italiano", "B1–C1", d("Davide talks about Italian language and culture at different speeds.", "Davide parle de la langue et de la culture italiennes à différents rythmes.", "داویده با سرعت‌های مختلف دربارهٔ زبان و فرهنگ ایتالیا صحبت می‌کند.")),
    VideoChannel("UCb5faEH1hEiLaT_aGMBWeBg", "Learn Italian with ItalianPod101.com", "A1–B1", d("Short beginner dialogues build vocabulary for common situations.", "De courts dialogues pour débutants enrichissent le vocabulaire des situations courantes.", "گفت‌وگوهای کوتاه و ساده واژگان موقعیت‌های روزمره را آموزش می‌دهند.")),
    VideoChannel("UCVGo10hbyIyD6cbz3Jm3aoQ", "One World Italiano", "A1–B2", d("Veronica teaches Italian with dialogues and grammar exercises.", "Veronica enseigne l’italien avec des dialogues et des exercices de grammaire.", "ورونیکا با گفت‌وگوها و تمرین‌های دستور زبان ایتالیایی درس می‌دهد.")),
    VideoChannel("UC887X6DiamLP0QxZSxhmm4w", "LearnAmo", "A2–B2", d("These lessons explain Italian grammar and idiomatic expressions.", "Ces leçons expliquent la grammaire et les expressions idiomatiques italiennes.", "این درس‌ها دستور زبان و اصطلاح‌های ایتالیایی را توضیح می‌دهند.")),
    VideoChannel("UCkIJwkoTFKjIglDDWQQbUog", "Vaporetto Italiano", "A2–B2", d("Francesco teaches common expressions and helps learners practise listening.", "Francesco enseigne des expressions courantes et aide à travailler la compréhension orale.", "فرانچسکو عبارت‌های رایج را آموزش می‌دهد و به تقویت مهارت شنیداری کمک می‌کند.")),
    VideoChannel("UCXpzgrSDgeFhmIFropRjyZg", "Italiano con Valeria", "A2–B2", d("Valeria uses examples to explain everyday Italian expressions.", "Valeria explique les expressions italiennes du quotidien à l’aide d’exemples.", "والریا عبارت‌های روزمرهٔ ایتالیایی را با مثال توضیح می‌دهد.")),
    VideoChannel("UCoPVjvf4wXzTkrH1_KhBSqw", "Teacher Stefano", "A1–B2", d("Stefano teaches Italian pronunciation, grammar and vocabulary.", "Stefano enseigne la prononciation, la grammaire et le vocabulaire italiens.", "استفانو تلفظ، دستور زبان و واژگان ایتالیایی را آموزش می‌دهد.")),
    VideoChannel("UCTY2a5H6z0ZvyYQ3nq-zQNA", "Italiano in 7 minuti", "A2–B2", d("Short episodes introduce common words and expressions.", "De courts épisodes présentent des mots et des expressions courants.", "قسمت‌های کوتاه، واژه‌ها و عبارت‌های رایج را معرفی می‌کنند.")),
    VideoChannel("UCLh4Z6aVuEMWEqVyLVcoN4w", "Un Italiano Vero", "B1–B2", d("Podcast conversations explore Italian life and everyday language.", "Les conversations du podcast explorent la vie en Italie et la langue du quotidien.", "گفت‌وگوهای این پادکست به زندگی در ایتالیا و زبان روزمره می‌پردازند.")),
    VideoChannel("UC76vuUkGWnPUDFWcgM2_yMg", "GialloZafferano", "A2–B1", d("Cooks demonstrate popular Italian dishes step by step.", "Des cuisiniers montrent étape par étape comment préparer des plats italiens populaires.", "آشپزها طرز تهیهٔ غذاهای محبوب ایتالیایی را گام‌به‌گام نشان می‌دهند."), category = "other"),
    VideoChannel("UCIIe8pQHrmWSzs1i5o3r10w", "Fatto in Casa da Benedetta", "A2–B1", d("Benedetta Rossi makes approachable dishes and desserts for home cooks.", "Benedetta Rossi prépare des plats et des desserts faciles à refaire chez soi.", "بندتا روسی غذاها و دسرهایی درست می‌کند که تهیه‌شان در خانه آسان است."), category = "other"),
    VideoChannel("UCETyhmgxupv93Ix4VnIiQJQ", "Italia Squisita", "B1–C1", d("Professional chefs explain Italian recipes and kitchen techniques.", "Des chefs professionnels expliquent des recettes et des techniques culinaires italiennes.", "آشپزهای حرفه‌ای دستور غذاها و فنون آشپزی ایتالیایی را توضیح می‌دهند."), category = "other"),
    VideoChannel("UCYseFbvJWe2IqHSTOYG5fow", "Chef in Camicia", "B1–B2", d("Chefs demonstrate recipes and share practical cooking tips.", "Des chefs réalisent des recettes et partagent des conseils pratiques.", "آشپزها طرز تهیهٔ غذاها را نشان می‌دهند و نکته‌های کاربردی آشپزی را می‌گویند."), category = "other"),
    VideoChannel("UC57y8n08hzTwGeoHPOV_rpA", "Cookaround", "A2–B1", d("Recipe videos guide viewers through everyday dishes.", "Les vidéos montrent comment préparer des plats du quotidien.", "این ویدیوها طرز تهیهٔ غذاهای روزمره را نشان می‌دهند."), category = "other"),
    VideoChannel("UCcgF05LFpEsY5jB3gXfS7tw", "Casa Pappagallo", "A2–B2", d("Luca Pappagallo cooks regional Italian dishes and explains each step.", "Luca Pappagallo prépare des plats régionaux italiens et explique chaque étape.", "لوکا پاپاگالو غذاهای محلی ایتالیا را می‌پزد و هر مرحله را توضیح می‌دهد."), category = "other"),
    VideoChannel("UCgkw_MMOy6k1wGN9VM3kKOA", "Chef Max Mariola", "B1–B2", d("Max Mariola demonstrates Italian recipes with lively kitchen commentary.", "Max Mariola réalise des recettes italiennes en commentant chaque étape avec entrain.", "مکس ماریولا غذاهای ایتالیایی می‌پزد و با شور و هیجان مراحل کار را توضیح می‌دهد."), category = "other"),
    VideoChannel("UCEsWu0kgEEUgycJvCXe_TBQ", "Il Goloso Mangiar Sano", "A2–B2", d("The channel demonstrates plant-based recipes for home cooking.", "La chaîne montre comment préparer des recettes végétales à la maison.", "این کانال طرز تهیهٔ غذاهای گیاهی در خانه را نشان می‌دهد."), category = "other"),
    VideoChannel("UCSz7ACPV6dgOO_U9tzLPb-A", "Benedetta Parodi", "A2–B2", d("Benedetta Parodi shares home recipes and kitchen ideas.", "Benedetta Parodi partage des recettes maison et des idées de cuisine.", "بندتا پارودی دستور غذاهای خانگی و ایده‌هایی برای آشپزی به اشتراک می‌گذارد."), category = "other"),
    VideoChannel("UC9iTjM1LI5k60EhfTwNPO5w", "Gallerie degli Uffizi", "B1–C1", d("Museum staff introduce artworks and collections from the Uffizi.", "Le personnel du musée présente des œuvres et des collections des Offices.", "کارکنان موزه آثار هنری و مجموعه‌های گالری اوفیتزی را معرفی می‌کنند."), category = "documentaries"),
    VideoChannel("UC3XTe6E1YqBx0iPxLvabt1g", "Musei Vaticani", "B2–C1", d("Museum videos explore Vatican collections and restoration work.", "Les vidéos du musée explorent les collections du Vatican et les travaux de restauration.", "ویدیوهای موزه به مجموعه‌های واتیکان و کار مرمت آثار می‌پردازند."), category = "documentaries"),
    VideoChannel("UCu0NN4cZekeB2KKha2XwYyQ", "Museo Egizio", "B1–C1", d("Egyptologists present artefacts from the Egyptian Museum in Turin.", "Des égyptologues présentent des objets du Musée égyptien de Turin.", "مصرشناسان اشیای تاریخی موزهٔ مصرشناسی تورین را معرفی می‌کنند."), category = "documentaries"),
    VideoChannel("UCTAVrYqSPDvyG0d6Oxxah3Q", "Finestre sull’Arte", "B2–C1", d("The channel covers artworks, exhibitions and Italian cultural heritage.", "La chaîne présente des œuvres, des expositions et le patrimoine culturel italien.", "این کانال آثار هنری، نمایشگاه‌ها و میراث فرهنگی ایتالیا را معرفی می‌کند."), category = "documentaries"),
    VideoChannel("UC0uNACYulGNzCx8f-_UYM7g", "Accademia Teatro alla Scala", "B1–C1", d("The academy goes behind the scenes of dance, opera and stagecraft training.", "L’académie montre les coulisses des formations en danse, en opéra et aux métiers de la scène.", "آکادمی پشت‌صحنهٔ آموزش رقص، اپرا و فنون صحنه را نشان می‌دهد."), category = "documentaries"),
    VideoChannel("UCUnVodBnteAdGONNcUpS_kw", "FIGC Azzurri e Azzurre", "B1–B2", d("Interviews and training clips follow Italy’s national football teams.", "Des interviews et des extraits d’entraînement suivent les équipes nationales italiennes de football.", "مصاحبه‌ها و ویدیوهای تمرین، تیم‌های ملی فوتبال ایتالیا را دنبال می‌کنند."), category = "other"),
    VideoChannel("UCzneljSKX9QKU3pb9FSwhKg", "GCN Italia", "B1–B2", d("Cyclists explain road riding, training and bike maintenance.", "Des cyclistes expliquent le vélo de route, l’entraînement et l’entretien du vélo.", "دوچرخه‌سواران دربارهٔ رکاب‌زدن در جاده، تمرین و نگهداری دوچرخه توضیح می‌دهند."), category = "other"),
    VideoChannel("UCg-RnRrxsogxKgj7341ewEQ", "Fixfit", "A2–B1", d("Instructors guide viewers through workouts they can do at home.", "Des instructeurs guident les spectateurs dans des séances de sport à faire chez soi.", "مربیان بینندگان را در انجام تمرین‌های ورزشی خانگی راهنمایی می‌کنند."), category = "other"),
    VideoChannel("UCiscdYLef36m_7FnEqurPEA", "La Scimmia Yoga", "A2–B2", d("Guided yoga sessions use repeated cues for movement and breathing.", "Les séances de yoga guidées répètent les consignes de mouvement et de respiration.", "در جلسه‌های یوگا، راهنمای حرکت و تنفس چند بار تکرار می‌شود."), category = "other"),
    VideoChannel("UCArw4_137rIo9ybVodR7cxA", "Denise Dellagiacoma", "A2–B2", d("Denise guides viewers through yoga and Pilates exercises.", "Denise guide les spectateurs dans des exercices de yoga et de Pilates.", "دنیزه بینندگان را در انجام تمرین‌های یوگا و پیلاتس راهنمایی می‌کند."), category = "other"),
    VideoChannel("UCxqR9g_1XlnfrqwHK9viwCw", "Rai News", "B2–C1", d("Rai covers Italian and international news through reports and interviews.", "La Rai couvre l’actualité italienne et internationale avec des reportages et des entretiens.", "رای خبرهای ایتالیا و جهان را در قالب گزارش و مصاحبه پوشش می‌دهد."), category = "news"),
    VideoChannel("UCz6E3lF72mb6uoJ-mOlNo2A", "Sky TG24", "B2–C1", d("Reporters cover current events in Italy and around the world.", "Les journalistes couvrent l’actualité en Italie et dans le monde.", "خبرنگاران رویدادهای روز ایتالیا و جهان را پوشش می‌دهند."), category = "news"),
    VideoChannel("UCx7EWheHmjCW3vX8K2d09vg", "Geopop", "B1–B2", d("Presenters explain the science and technology behind current events.", "Les présentateurs expliquent la science et la technologie derrière l’actualité.", "مجری‌ها جنبه‌های علمی و فناوری رویدادهای روز را توضیح می‌دهند."), category = "documentaries"),
    VideoChannel("UCGe1EHmk2SHt9fnpIRchvqg", "Il Post", "B2–C1", d("Journalists discuss current events and give background on the stories.", "Des journalistes discutent de l’actualité et donnent le contexte des événements.", "روزنامه‌نگاران دربارهٔ خبرهای روز گفت‌وگو می‌کنند و زمینهٔ رویدادها را توضیح می‌دهند."), category = "news"),
    VideoChannel("UC1mX9vuLOYf8fhaXS_KcDRg", "euronews in Italiano", "B1–C1", d("Short news reports cover Europe and the rest of the world.", "De courts reportages couvrent l’actualité européenne et internationale.", "گزارش‌های کوتاه، خبرهای اروپا و دیگر نقاط جهان را پوشش می‌دهند."), category = "news"),
    VideoChannel("UCYj2t05uU65UrlI1f0OGhlg", "TG La7", "B2–C1", d("The newsroom publishes Italian news bulletins and interviews.", "La rédaction publie des journaux télévisés et des entretiens en italien.", "تحریریه بخش‌های خبری تلویزیونی و مصاحبه‌هایی به زبان ایتالیایی منتشر می‌کند."), category = "news"),
    VideoChannel("UCWJhBqnyVdHAuxexgjghNFw", "Fanpage.it", "B2–C1", d("Journalists report on current affairs and social issues in Italy.", "Des journalistes couvrent l’actualité et les questions de société en Italie.", "روزنامه‌نگاران خبرهای روز و مسائل اجتماعی ایتالیا را پوشش می‌دهند."), category = "news"),
    VideoChannel("UCvG_mqHj_wmFZiM1SkoZccw", "Amedeo Balbi", "B2–C1", d("An astrophysicist explains black holes, cosmology and new discoveries.", "Un astrophysicien explique les trous noirs, la cosmologie et les nouvelles découvertes.", "یک اخترفیزیک‌دان دربارهٔ سیاه‌چاله‌ها، کیهان‌شناسی و کشف‌های تازه توضیح می‌دهد."), category = "documentaries"),
    VideoChannel("UCJphwa8Wsgzsm1zJS4sm-mA", "Dario Bressanini", "B1–C1", d("A chemist explains the science behind food and cooking.", "Un chimiste explique les phénomènes scientifiques liés aux aliments et à la cuisine.", "یک شیمی‌دان جنبه‌های علمی غذا و آشپزی را توضیح می‌دهد."), category = "documentaries"),
    VideoChannel("UCHRTziAevLPgAE9Y5VhSs5g", "Link4Universe", "B1–C1", d("Videos explore astronomy, space missions and new discoveries.", "Les vidéos explorent l’astronomie, les missions spatiales et les nouvelles découvertes.", "ویدیوها به ستاره‌شناسی، مأموریت‌های فضایی و کشف‌های تازه می‌پردازند."), category = "documentaries"),
    VideoChannel("UCc_SJNc1V5ghzvljj7j-zKA", "La Fisica Che Ci Piace", "B1–B2", d("A teacher explains physics with familiar examples and demonstrations.", "Un enseignant explique la physique avec des exemples familiers et des démonstrations.", "یک معلم فیزیک را با مثال‌های آشنا و نمایش‌های عملی توضیح می‌دهد.")),
    VideoChannel("UCRCWJCFoZUvkkWzIqzfBy6g", "Nova Lectio", "B2–C1", d("Narrated videos explain historical events and their global context.", "Des vidéos commentées expliquent des événements historiques et leur contexte mondial.", "ویدیوهای روایت‌محور رویدادهای تاریخی و زمینهٔ جهانی آن‌ها را توضیح می‌دهند."), category = "documentaries"),
    VideoChannel("UC5fmXZRQS-6xa2kCbCQds8g", "CURIUSS", "B2–C1", d("Narrated videos trace the history of scientific ideas and inventions.", "Des vidéos commentées retracent l’histoire des idées et des inventions scientifiques.", "ویدیوهای روایت‌محور تاریخ اندیشه‌ها و اختراع‌های علمی را مرور می‌کنند."), category = "documentaries"),
    VideoChannel("UCB9-VTcQkAh-J7FpcinYj2A", "Human Safari", "B1–B2", d("Nicolò shares travel diaries from Italy and abroad.", "Nicolò partage des carnets de voyage en Italie et à l’étranger.", "نیکولو سفرنامه‌هایش را از ایتالیا و کشورهای دیگر به اشتراک می‌گذارد."), category = "other"),
    VideoChannel("UCCDtBHQGboy9eTvNd_KqfTA", "Progetto Happiness", "B1–C1", d("Giuseppe travels and interviews people about what makes them happy.", "Giuseppe voyage et interroge des personnes sur ce qui les rend heureuses.", "جوزپه سفر می‌کند و از مردم می‌پرسد چه چیزهایی آن‌ها را خوشحال می‌کند."), category = "documentaries"),
    VideoChannel("UCLmrzwjR8yDW6ZYS3ILmroQ", "THE PILLOW", "B1–C1", d("Travel reports introduce people and ways of life in lesser-known places.", "Des reportages de voyage font découvrir les habitants et les modes de vie de lieux méconnus.", "گزارش‌های سفر، مردم و شیوه‌های زندگی در جاهای کمترشناخته‌شده را معرفی می‌کنند."), category = "documentaries"),
    VideoChannel("UCRrIKx1d9n2bH29GikgiZQA", "WWF Italia", "B1–B2", d("The WWF presents Italian wildlife and habitat conservation projects.", "Le WWF présente la faune italienne et des projets de protection des habitats naturels.", "صندوق جهانی طبیعت حیات‌وحش ایتالیا و طرح‌های حفاظت از زیستگاه‌ها را معرفی می‌کند."), category = "documentaries"),
    VideoChannel("UCS1SHyxP0UhAg84AKamy3jA", "Peppa Pig Italiano - Canale Ufficiale", "A1–A2", d("Peppa and her family use simple Italian in everyday adventures.", "Peppa et sa famille parlent un italien simple dans leurs aventures du quotidien.", "پپا و خانواده‌اش در ماجراهای روزمره‌شان به ایتالیایی ساده حرف می‌زنند."), category = "films"),
    VideoChannel("UCSH8CjSBSMnD1gYvTOyjREw", "Masha e Orso", "A2–B1", d("Masha and Bear get into playful adventures with Italian dialogue.", "Masha et l’Ours vivent des aventures amusantes avec des dialogues en italien.", "ماشا و خرس ماجراهای بامزه‌ای را با گفت‌وگوهای ایتالیایی از سر می‌گذرانند."), category = "films"),
    VideoChannel("UCwQ-5RSINDVfzfxyTtQPSww", "Pocoyo Italiano", "A1–A2", d("An Italian narrator helps tell Pocoyo’s simple animated stories.", "Un narrateur italien aide à raconter les histoires animées et simples de Pocoyo.", "یک راوی ایتالیایی داستان‌های ساده و پویانمایی‌شدهٔ پوکویو را روایت می‌کند."), category = "films"),
    VideoChannel("UCuNnpwvG5E-hGKM2F-U5YRg", "Radio Deejay", "B2–C1", d("Radio hosts interview musicians and other guests about entertainment.", "Des animateurs de radio reçoivent des musiciens et d’autres invités pour parler de divertissement.", "مجری‌های رادیو با موسیقی‌دانان و مهمانان دیگر دربارهٔ دنیای سرگرمی گفت‌وگو می‌کنند."), category = "other"),
    VideoChannel("UC7taYIDsseS-WAbdCvHbrIw", "Casa Surace", "B1–C1", d("Comedy sketches play with Italian family habits and regional speech.", "Des sketches humoristiques jouent avec les habitudes familiales et les parlers régionaux italiens.", "نمایش‌های طنز با عادت‌های خانوادگی و شیوه‌های حرف‌زدن در مناطق مختلف ایتالیا شوخی می‌کنند."), category = "other"),
    VideoChannel("UCqxWYf1b5068EQvP22Rvr5Q", "Radio Italia - Solo musica Italiana", "B1–B2", d("The station interviews Italian musicians and shares live performances.", "La station reçoit des musiciens italiens et partage des prestations en direct.", "این ایستگاه رادیویی با هنرمندان موسیقی ایتالیا مصاحبه می‌کند و اجراهای زنده را منتشر می‌کند."), category = "other"),
    VideoChannel("UCAvNr5DMVncoJnJAotXOjOQ", "Sky Sport", "B1–C1", d("Sports news, highlights and interviews.", "Actualité sportive, temps forts et interviews.", "خبرهای ورزشی، صحنه‌های برتر و مصاحبه."), category = "other"),
    VideoChannel("UCKuhExlRMWgfcaD__HtN1yw", "LBA – Lega Basket Serie A", "B1–C1", d("Highlights and stories from Italian basketball.", "Temps forts et histoires du basket italien.", "صحنه‌های برتر و داستان‌های بسکتبال ایتالیا."), category = "other"),
    VideoChannel("UCGE_wbbHqiptf-sjYa4q-ig", "Artesplorando", "B1–C1", d("Art history and famous paintings explained.", "Histoire de l'art et tableaux célèbres expliqués.", "تاریخ هنر و شرح نقاشی‌های مشهور."), category = "documentaries"),
)
