"""Alphabet lesson content: the source of files/alphabet/*.json. Run build.py after editing.

Card line: upper|lower|spoken name|sound fa|sound en|word|meaning fa|meaning en|picture|tip fa|tip en
A sound card (Latin-script languages) has no lower case and no name: its word is what is spoken.
"""

RUSSIAN = """
А|а|а|مثل «آ» در «آب»|like a in father|арбуз|هندوانه|watermelon|melon||
К|к|ка|مثل «ک» در «کتاب»، بدون دمیدن هوا|like k in sky, with no puff of air|кот|گربهٔ نر|cat|cat||
М|м|эм|مثل «م» در «ماه»|like m in moon|мяч|توپ|ball|ball|شکل کوچک چاپی‌اش همان M بزرگ است، فقط کوتاه‌تر.|The small printed letter is a short capital M.
О|о|о|مثل «اُ» با لب گرد|like o in more, with round lips|облако|ابر|cloud|cloud|وقتی تکیه روی آن نباشد، نزدیک به «آ» خوانده می‌شود.|Without stress it sounds close to a.
Т|т|тэ|مثل «ت» در «تاب»|like t in stop|торт|کیک|cake|cake|در دست‌خط، т کوچک شبیه m لاتین است.|In handwriting, small т looks like a Latin m.
#
В|в|вэ|مثل «و» در «وقت»|like v in very|вода|آب|water|water|شبیه B است، ولی «ب» نیست.|It looks like B but is not b.
Е|е|е|مثل «یِ» در آغاز کلمه|like ye in yes|ель|صنوبر|spruce|spruce|بعد از همخوان، معمولاً آن همخوان را نرم می‌کند و «ی» جدا شنیده نمی‌شود.|After a consonant it usually softens it, and no separate y is heard.
Н|н|эн|مثل «ن» در «نان»|like n in no|нос|بینی|nose|nose|شبیه H است، ولی «ه» نیست.|It looks like H but is not h.
Р|р|эр|مثل «ر» لرزان|a rolled r|рыба|ماهی|fish|fish|شبیه P است، ولی «پ» نیست.|It looks like P but is not p.
С|с|эс|مثل «س» در «سیب»|like s in sun|сыр|پنیر|cheese|cheese|شبیه C است، ولی «ک» نیست.|It looks like C but is never k.
У|у|у|مثل «او» در «توت»|like oo in moon|утка|اردک|duck|duck|شبیه y است، ولی «او» خوانده می‌شود.|It looks like y but sounds like oo.
Х|х|ха|مثل «خ»، کمی نرم‌تر|like ch in Scottish loch|хлеб|نان|bread|bread|شبیه X است، ولی «خ» است.|It looks like X but sounds like kh.
#
Б|б|бэ|مثل «ب» در «باد»|like b in bad|банан|موز|banana|banana||
Г|г|гэ|مثل «گ» در «گل»|like g in go|гриб|قارچ|mushroom|mushroom|در پایانهٔ его و ого صدای «و» دارد.|In the endings его and ого it sounds like v.
Д|д|дэ|مثل «د» در «در»|like d in day|дом|خانه|house|house|در دست‌خط، д کوچک شبیه g لاتین است.|In handwriting, small д looks like a Latin g.
З|з|зэ|مثل «ز» در «زرد»|like z in zoo|зонт|چتر|umbrella|umbrella|با عدد 3 اشتباه نشود.|Do not mix it up with the number 3.
И|и|и|مثل «ای» در «ایران»|like ee in see|игра|بازی|game|game|در دست‌خط، и کوچک شبیه u لاتین است.|In handwriting, small и looks like a Latin u.
Й|й|и краткое|مثل «ی» کوتاه در «چای»|like y in boy|йога|یوگا|yoga|yoga||
Л|л|эль|مثل «ل»، کمی پُرتر|like l in full|луна|ماه|moon|moon||
П|п|пэ|مثل «پ» در «پا»، بدون دمیدن هوا|like p in spot|письмо|نامه|letter|letter|در دست‌خط، п کوچک شبیه n لاتین است.|In handwriting, small п looks like a Latin n.
Ф|ф|эф|مثل «ف» در «فیل»|like f in fish|фото|عکس|photo|photo||
Э|э|э|مثل «اِ» در «اِمروز»|like e in met|эльф|اِلف، موجود افسانه‌ای|elf|elf||
Ю|ю|ю|مثل «یو» در «یونان»|like you|юг|جنوب|south|compass||
Я|я|я|مثل «یا» در «یاس»|like ya in yard|яблоко|سیب|apple|apple|به‌تنهایی یک کلمه است و یعنی «من».|On its own it is a word: I.
Ё|ё|ё|مثل «یُ»، همیشه با تکیه|like yo in yore, always stressed|ёлка|درخت کاج|fir tree|firtree|در بیشتر متن‌ها بدون دو نقطه و به شکل е چاپ می‌شود.|Most texts print it without the dots, as е.
#
Ж|ж|жэ|مثل «ژ»، پُرتر|like s in measure, but harder|жук|سوسک|beetle|beetle||
Ц|ц|цэ|«تْس» در یک حرکت|like ts in cats|цветок|گل|flower|flower||
Ч|ч|че|مثل «چ» در «چای»|like ch in cheese|чай|چای|tea|cup|این کلمه را از فارسی بلدید.|
Ш|ш|ша|مثل «ش»، پُرتر و عقب‌تر|like sh in shop, but harder|шоколад|شکلات|chocolate|chocolate||
Щ|щ|ща|«ش» نرم و کشیده|a long, soft sh|щётка|برس، مسواک|brush|toothbrush|یک دُم کوچک دارد و با Ш فرق می‌کند.|A small tail sets it apart from Ш.
Ы|ы|ы|در فارسی نیست. زبان را عقب بکشید و «ای» بگویید|say ee with the tongue pulled back|сыр|پنیر|cheese|cheese|واژه‌های معمول روسی با این حرف شروع نمی‌شوند.|Ordinary Russian words do not start with it.
Ъ|ъ|твёрдый знак|صدا ندارد. همخوان را از صدای بعدی جدا می‌کند|silent: separates a consonant from the next vowel|подъезд|ورودی ساختمان|building entrance|door|نامش «نشانهٔ سخت» است و کم دیده می‌شود.|It is called the hard sign and is rare.
Ь|ь|мягкий знак|صدا ندارد. همخوان پیش از خود را نرم می‌کند|silent: softens the consonant before it|соль|نمک|salt|salt|نامش «نشانهٔ نرم» است.|It is called the soft sign.
"""

SOUNDS = {
"it": """
C + e, i|||صدای «چ»|like ch in cheese|cena|شام|dinner|dinner|پیش از a, o, u صدای «ک» دارد: casa|Before a, o, u it is k: casa
CH|||صدای «ک»|like k|chiave|کلید|key|key|حرف h صدای «ک» را پیش از e و i نگه می‌دارد.|The h keeps the k sound before e and i.
G + e, i|||صدای «ج»|like j in jam|gelato|بستنی|ice cream|icecream|پیش از a, o, u صدای «گ» دارد: gatto|Before a, o, u it is a hard g: gatto
GH|||صدای «گ»|like g in go|funghi|قارچ‌ها|mushrooms|mushroom|حرف h صدای «گ» را پیش از e و i نگه می‌دارد.|The h keeps the hard g before e and i.
SC + e, i|||صدای «ش»|like sh in shop|pesce|ماهی|fish|fish|پیش از a, o, u صدای «سک» دارد: scuola|Before a, o, u it is sk: scuola
GN|||نزدیک به «نی»، در یک حرکت|like ny in canyon|montagna|کوه|mountain|mountain||
GLI|||نزدیک به «لی» فشرده|close to lli in million|coniglio|خرگوش|rabbit|rabbit||
H|||صدا ندارد|silent|hotel|هتل|hotel|hotel||
TT, NN, LL|||همخوان دوتایی، کشیده و محکم|double consonants are held longer|gatto|گربه|cat|cat|معنی را عوض می‌کند: nono یعنی «نهم» و nonno یعنی «پدربزرگ».|It can change the meaning: nono is ninth, nonno is grandfather.
""",
"es": """
Ñ|||نزدیک به «نی»، در یک حرکت|like ny in canyon|niño|پسربچه|boy|boy||
J|||صدای «خ»|like ch in Scottish loch|jirafa|زرافه|giraffe|giraffe|در بخش‌هایی از آمریکای لاتین نرم‌تر و شبیه «ه» است.|In parts of Latin America it is softer, like h.
H|||صدا ندارد|silent|hola|سلام|hello|hello||
LL|||معمولاً نزدیک به «ی»|usually close to y in yes|llave|کلید|key|key||
RR|||«ر» با چند ضربهٔ زبان|a rolled r|perro|سگ|dog|dog|با یک ر، pero یعنی «ولی».|With one r, pero means but.
QU|||صدای «ک»|like k|queso|پنیر|cheese|cheese|در que و qui حرف u خوانده نمی‌شود.|The u in que and qui is silent.
C + e, i|||در بیشتر اسپانیا مثل th در think|like th in think in most of Spain|cine|سینما|cinema|cinema|حرف z هم همین صدا را دارد. در بیشتر آمریکای لاتین هر دو «س» هستند.|The letter z sounds the same. In most of Latin America both are s.
G + e, i|||صدای «خ»، مثل حرف j|like the Spanish j|girasol|آفتابگردان|sunflower|sunflower|پیش از a, o, u صدای «گ» دارد: gato|Before a, o, u it is a hard g: gato
""",
"de": """
Ä|||نزدیک به «اِ»|close to e in bed|Äpfel|سیب‌ها|apples|apples||
Ö|||زبان در جای «اِ»، لب‌ها گرد|say e with round lips|Löwe|شیر جنگل|lion|lion||
Ü|||زبان در جای «ای»، لب‌ها گرد|say ee with round lips|Tür|در|door|door||
ß|||صدای «س»|like s in sun|Straße|خیابان|street|road|نامش Eszett است.|It is called Eszett.
EI|||صدای «آی»|like eye|Ei|تخم‌مرغ|egg|egg||
IE|||«ای» کشیده|like ee in see|Liebe|عشق|love|heart||
SCH|||صدای «ش»|like sh in shop|Schule|مدرسه|school|school||
CH|||بعد از a, o, u نزدیک به «خ»|after a, o, u like ch in Scottish loch|Buch|کتاب|book|book|در ich نرم‌تر و جلوتر است.|In ich it is softer and further forward.
Z|||«تْس» در یک حرکت|like ts in cats|Zug|قطار|train|train||
W|||صدای «و» فارسی|like v in very|Wasser|آب|water|water|حرف V در بیشتر واژه‌های آلمانی «ف» است: Vogel|The letter V is f in most German words: Vogel
""",
"fr": """
É|||نزدیک به «اِ»، با دهان بسته‌تر|like the start of ay in day|étoile|ستاره|star|star||
Ç|||صدای «س»|like s in sun|garçon|پسر|boy|boy|پیش از a, o, u می‌آید.|It comes before a, o, u.
CH|||صدای «ش»|like sh in shop|chat|گربه|cat|cat|حرف t در پایان این کلمه خوانده نمی‌شود.|The final t of this word is silent.
OU|||صدای «او»|like oo in moon|route|جاده|road|road||
U|||زبان در جای «ای»، لب‌ها گرد|say ee with round lips|lune|ماه|moon|moon||
OI|||صدای «اُوآ» در یک حرکت|like wa|oiseau|پرنده|bird|bird||
ON|||«اُ» تودماغی؛ «ن» جدا شنیده نمی‌شود|a nasal o; no separate n|ballon|توپ|ball|ball|در bonjour هم همین صدا را می‌شنوید.|You hear it in bonjour too.
AN, EN|||«آ» تودماغی|a nasal a|éléphant|فیل|elephant|elephant||
GN|||نزدیک به «نی»، در یک حرکت|like ny in canyon|montagne|کوه|mountain|mountain||
EU|||زبان در جای «اِ»، لب‌ها گرد|say e with round lips|fleur|گل|flower|flower||
""",
"en": """
TH|||نوک زبان بین دندان‌ها، شبیه «ث» عربی|tongue between the teeth|tooth|دندان|tooth|tooth|در this همان جای زبان است، ولی با لرزش صدا.|In this the tongue is in the same place, but the voice is on.
W|||لب‌ها گرد، مثل «اُو» کوتاه|round lips|window|پنجره|window|window|با «و» فارسی فرق دارد: دندان به لب نمی‌خورد.|The teeth do not touch the lip.
SH|||صدای «ش»|as in shop|ship|کشتی|ship|ship||
CH|||صدای «چ»|as in chair|cheese|پنیر|cheese|cheese||
EE|||«ای» کشیده|a long ee|tree|درخت|tree|tree||
OO|||«او» کشیده|a long oo|moon|ماه|moon|moon|در book کوتاه‌تر است.|It is shorter in book.
A … E|||حرف e پایانی خوانده نمی‌شود و a «اِی» می‌شود|the final e is silent and a says its name|cake|کیک|cake|cake||
PH|||صدای «ف»|like f|phone|تلفن|phone|phone||
KN|||حرف k خوانده نمی‌شود|the k is silent|knife|چاقو|knife|knife||
""",
}

# Letter names as shown on the board. The voice reads the bare letter, except for SPOKEN.
# Bare Russian names the voice misreads: о as the unstressed preposition (а), че as чё, ща as щи.
SPOKEN = {("ru", "о"): "о́", ("ru", "че"): "чэ", ("ru", "ща"): "щя", ("es", "Y"): "ye", ("de", "ß"): "Eszett"}
NAMES = {
"it": "A:a B:bi C:ci D:di E:e F:effe G:gi H:acca I:i L:elle M:emme N:enne O:o P:pi Q:cu R:erre S:esse T:ti U:u V:vu Z:zeta",
"es": "A:a B:be C:ce D:de E:e F:efe G:ge H:hache I:i J:jota K:ka L:ele M:eme N:ene Ñ:eñe O:o P:pe Q:cu R:erre S:ese T:te U:u V:uve W:uve_doble X:equis Y:ye Z:zeta",
"de": "A:A B:Be C:Ce D:De E:E F:Eff G:Ge H:Ha I:I J:Jott K:Ka L:Ell M:Emm N:Enn O:O P:Pe Q:Ku R:Err S:Ess T:Te U:U V:Vau W:We X:Ix Y:Ypsilon Z:Zett Ä:Ä Ö:Ö Ü:Ü ß:Eszett",
"fr": "A:a B:bé C:cé D:dé E:e F:effe G:gé H:ache I:i J:ji K:ka L:elle M:emme N:enne O:o P:pé Q:qu R:erre S:esse T:té U:u V:vé W:double_vé X:ixe Y:i_grec Z:zède",
"en": " ".join(f"{c}:{c}" for c in "ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
}

# Not the app's default voices where those are unclear on single letters and words: Denise puts a t or d before
# an initial vowel, Isabella's P sounds like T, Svetlana's ы is close to и and her Щ to Ш.
VOICES = {"ru": "ru-RU-DmitryNeural", "it": "it-IT-DiegoNeural", "es": "es-ES-ElviraNeural",
          "de": "de-DE-KatjaNeural", "fr": "fr-FR-HenriNeural", "en": "en-US-JennyNeural"}
