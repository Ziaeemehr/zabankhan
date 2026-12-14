# پلن فعال‌سازی زبان انگلیسی در زبان‌خوان

## زمینه
تا امروز فقط فرانسوی قابل انتخاب است:
`Languages.enabledLearning = listOf(FRENCH)` در `lang/LanguageSpec.kt`.
مشخصات انگلیسی (`Languages.ENGLISH`) از قبل وجود دارد: صداهای آنلاین Edge، مدل Vosk انگلیسی، لینک دیکشنری‌ها، stop-words گرامر.
هدف: انگلیسی کامل (صدای آفلاین، درس‌های سطح‌بندی‌شده، خواندن متن و PDF، دیکشنری آفلاین، منابع)، بدون این‌که حجم پایهٔ اپ برای کاربر فقط-فرانسوی بالا برود.

## اصل اصلی: هیچ محتوای انگلیسی داخل APK نرود
همهٔ دارایی‌های انگلیسی از سه مسیر دانلودی که الان برای فرانسوی کار می‌کنند می‌آیند. ابزار جدید لازم نیست:

| دارایی | مسیر موجود | کار لازم |
|---|---|---|
| درس‌ها، تصویر، صدای کارت | کاتالوگ `zabankhan-learn` روی GitHub Pages، `LearningPackRepository` | پک‌های `language="en"` به `catalog.json` |
| دیکشنری آفلاین و lexicon | پک‌های دیکشنری روی GitHub Releases | پک `en/learner`، `en/monolingual`، `en/lexicon` |
| صدای آفلاین و تشخیص گفتار | `OfflineModelStore` | آدرس مدل Piper انگلیسی؛ Vosk انگلیسی از قبل تعریف شده |

افزایش حجم APK فقط چند ده کیلوبایت کد و JSON کوچک منابع است.
کاربر فقط-فرانسوی هیچ چیز انگلیسی دانلود نمی‌کند، چون دانلودها بر اساس زبان فعال کاربر فیلتر می‌شوند.

پیشنهاد جانبی: فایل‌های حجیم فرانسوی داخل APK، یعنی `files/fr/lexicon` حدود ۲.۸ مگ و `fr/exams` و `fr/grammar`، بعداً به همین مسیر دانلودی منتقل شوند تا کاربر فقط-انگلیسی هم بار فرانسوی نکشد. این کار در فاز آخر انجام شود و الزامی نیست.

## فاز ۰ — پاک‌سازی فرض‌های فرانسوی در کد
جاهایی که هنوز `"fr"` سخت‌کد است و باید از `LanguageSpec` بخوانند:
- `learning/LearnScreen.kt:295` و `learning/LessonStudyFlow.kt:251` کانال سوربن فقط برای `fr`؛ به فیلد `channelCatalogFile` در `LanguageSpec` یا کلید زبان در JSON منتقل شود.
- `content/DatasetRepository.kt:524` مقدار `bundledLanguages = setOf("fr")`؛ برای زبان بدون باندل، مسیر دانلود فعال شود.
- `learning/LearningPackRepository.kt:45` پیش‌فرض `language = "fr"` حذف شود.
- `speech/offline/OfflineFrenchTts`، `OfflineFrenchSettings`، `OfflineFrenchPlatform` به `OfflineTts(spec)` عمومی تغییر نام و پارامتر بگیرند. مدل از فیلد جدید `offlineTtsModel` در `LanguageSpec` خوانده شود.
- فایل‌های `*-fr.json` در `files/learning` مثل `daily-writing-fr.json` و `writing-paths-fr.json` الگوی نام‌گذاری زبان‌دار دارند؛ نسخهٔ انگلیسی در پک دانلودی بیاید، نه در APK.
- بررسی با `grep "\"fr\""` روی `commonMain` تا صفر سخت‌کد باقی بماند، به‌جز داده‌های `Languages.FRENCH`.

## فاز ۱ — موتور صدای انگلیسی
- آنلاین: صداهای Edge در `ENGLISH.onlineVoices` آماده‌اند.
- آفلاین اندروید: همان موتور sherpa-onnx با مدل Piper انگلیسی. پیشنهاد `en_US-lessac-medium` یا `en_US-amy-medium`، حدود ۶۰ مگ، مجوز آزاد. مجوز را مثل `docs/offline-french-tts-licensing.md` مستند کنیم.
- آفلاین iOS: همان مسیری که فرانسوی در `iosMain/speech/offline` دارد.
- پشتیبان: TTS سیستم با `ttsLocale = en-US`.
- تشخیص گفتار: Vosk انگلیسی ۴۰ مگ، از قبل در `ENGLISH.offlineSpeechModel` تعریف شده.
- صدای کارت‌ها و درس‌ها: همان اسکریپت‌های XTTS یا Edge در `zabankhan-learn`، فقط با صدای انگلیسی.

## فاز ۲ — دیکشنری آفلاین انگلیسی به فارسی
- منبع: Wiktionary انگلیسی از طریق kaikki برای تعریف، تلفظ IPA، نوع کلمه و مثال؛ معنی فارسی با Gemma محلی، مثل روند فرانسوی طبق تصمیم قبلی.
- خروجی با همان فرمت `DictionaryEntryCompact` و همان سازندهٔ پک فرانسوی، با تغییر ورودی زبان.
- `ENGLISH.ownDictionaryAvailable = true` و `learnerPackId = "en/learner"`، `monolingualPackId = "en/monolingual"`.
- lexicon انگلیسی برای `LemmaLexicon` و `ComprehensionAnalyzer`: lemmas، فهرست کلمات پرکاربرد و phrasal verbها به‌جای elision. منبع: kaikki برای صرف‌ها و فهرست بسامد آزاد مثل SUBTLEX یا wordfreq.
- نکتهٔ خاص انگلیسی: phrasal verb و قیدهای جداشونده مثل `give up` معادل `dictionary_negation_links` فرانسوی‌اند؛ از همان مکانیسم idioms و links استفاده شود.
- اشتراک پک با `zabankhan-dict` از همان `DictionaryShareProvider` موجود کار می‌کند.

## فاز ۳ — محتوای آموزشی سطح‌بندی‌شده
- همان ساختار `fr.a1.u1.json`، `index.json` و کاتالوگ؛ واحدهای `en.a1.*` تا `en.b2.*`.
- تولید با Luna و سه بازبینی مستقل، طبق روند `docs/LEARNING-CONTENT-QA.md`.
- تصاویر با همان `gen_deck_images.py`؛ تصاویر بی‌وابسته به زبان از پک فرانسوی قابل استفادهٔ مجدد است و فقط متن و صدا تغییر می‌کند.
- گرامر انگلیسی: `en/grammar/notes.json` در پک دانلودی، با همان `GrammarSearchIndex`.
- آزمون: TCF فقط فرانسوی است. پیشنهاد برای بعد: تمرین‌های سبک IELTS؛ در نسخهٔ اول نه.
- دیتاست جملات `files/en/dataset` موجود است اما خالی است؛ در پک دانلودی پر شود.

## فاز ۴ — خواندن متن و PDF
- `Tokenizer`، `SentenceSplitter`، `VocabHighlighter` بر پایهٔ `LanguageSpec` کار می‌کنند؛ برای انگلیسی فقط تست واحد با متن نمونه کافی است، مخصوصاً برای `don't`، `it's` و `U.S.`.
- OCR: موتور فعلی خط لاتین را پشتیبانی می‌کند؛ `OcrTextCorrector` باید با واژگان انگلیسی از lexicon دانلودی کار کند.
- ورود EPUB، متن و PDF بدون تغییر؛ فقط تشخیص زبان متن وارد‌شده انگلیسی را درست بدهد.

## فاز ۵ — منابع مخصوص انگلیسی
- `discover/ContentSources.kt`: کلید `"en"` با RSS های VOA Learning English، BBC Learning English، NPR و News in Levels.
- `learning/resources.json` و `suggested-links.json`: فیلد زبان برای هر آیتم؛ پادکست‌ها مثل 6 Minute English، ESL Pod، All Ears English؛ سایت‌ها مثل BBC Learning English، British Council LearnEnglish، Cambridge Dictionary.
- `watch/VideoCatalog.kt` و `ChannelCatalog.kt`: کانال‌های یوتیوب انگلیسی سطح‌بندی‌شده مثل BBC Learning English، English with Lucy، Easy English، VOA.
- این JSONها کوچک‌اند و می‌توانند در APK بمانند.

## فاز ۶ — دانلود بر اساس زبان و تجربهٔ کاربر
- صفحهٔ موجود `LessonDownloadsScreen` به «بسته‌های زبان» گسترش یابد: برای هر زبان فعال کاربر، فهرست دیکشنری، صدای آفلاین، تشخیص گفتار و درس‌ها با حجم هر کدام و دکمهٔ حذف.
- هنگام انتخاب زبان در onboarding یا تنظیمات، پیشنهاد دانلود بستهٔ پایه، یعنی lexicon و دیکشنری learner؛ بقیه اختیاری و هنگام نیاز.
- قبل از دانلود، lexicon نبود؛ خواندن متن باید بدون آن هم کار کند، فقط با تحلیل ضعیف‌تر.
- در آخر: `Languages.enabledLearning = listOf(FRENCH, ENGLISH)`.

## فاز ۷ — اختیاری: کوچک کردن پایهٔ فرانسوی
- انتقال `fr/lexicon`، `fr/exams` و `fr/grammar` به پک دانلودی، با مهاجرت برای کاربران فعلی که بدون اینترنت چیزی از دست ندهند.
- حدود ۴ مگ کاهش APK. فقط اگر کاربر فقط-انگلیسی مهم باشد.

## ترتیب پیشنهادی
۰ و ۱ و ۴ اول، چون فقط کد است و سریع آزمایش‌پذیر. بعد ۲ و ۵. سپس ۳ که طولانی‌ترین است و A1 اول. ۶ آخر، همراه با فعال‌سازی.
می‌شود انگلیسی را با A1 و A2 و دیکشنری learner عرضه کرد و سطوح بالاتر را بعداً به کاتالوگ اضافه کرد، بدون آپدیت اپ.

## تأیید
- گیت استاندارد پروژه:
  `./gradlew :composeApp:assemblePlayDebug :composeApp:testPlayDebugUnitTest :composeApp:iosSimulatorArm64Test :composeApp:linkDebugFrameworkIosArm64`
- تست واحد برای tokenizer و lemma انگلیسی و جست‌وجوی دیکشنری انگلیسی.
- مقایسهٔ حجم APK قبل و بعد؛ معیار: کمتر از ۱۰۰ کیلوبایت افزایش.
- روی امولاتور `fr_test` با پکیج `.debug`: کاربر فقط-فرانسوی، بررسی شود که هیچ درخواست شبکه‌ای به پک‌های `en/` نمی‌رود. کاربر انگلیسی: دانلود بسته، خواندن متن، لمس کلمه با دیکشنری آفلاین در حالت پرواز، پخش صدای آفلاین، ورود PDF انگلیسی.

## سؤال‌های باز برای تصمیم کاربر
- انگلیسی آمریکایی یا بریتانیایی پیش‌فرض باشد؛ پیشنهاد: آمریکایی، با صدای بریتانیایی آنلاین به‌عنوان انتخاب.
- فاز ۷ یعنی کوچک کردن پایهٔ فرانسوی، الان یا بعد.
- عرضهٔ اول با چه سطحی؛ پیشنهاد: A1 و A2.
