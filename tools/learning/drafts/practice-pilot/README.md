# درس‌های آزمایشی A1، A2 و دورهٔ B1

A1 یک درس خرید از نانوایی دارد. A2 هفت موقعیت روزمره، از تغییر زمان بازدید
خانه تا پیگیری وسیلهٔ گمشده، و شش موقعیت مستقل برای مرور دارد. دورهٔ B1
در هشت واحد و ۱۳ درس سازمان‌دهی شده است. هر درس تمرین شنیداری، متن،
درک مطلب، نوشتار و گفتار دارد. راهنمای هر پاسخ پیش از نمونه باز می‌شود و
ترتیب یا نکته‌های لازم را پیشنهاد می‌دهد. معیارها برای خودارزیابی‌اند.

| واحد B1 | کاری که زبان‌آموز تمرین می‌کند |
| --- | --- |
| انتظارها و تجربه‌ها | تجربه را روایت کند، انتظار را با واقعیت مقایسه کند و نظر مستدل بدهد |
| مسکن و زندگی روزمره | دو گزینه را مقایسه کند و مشکل خانه را با جزئیات گزارش کند |
| سفر و حل مشکل | برای سفر مختل‌شده مسیر جایگزین بخواهد و یک قرار تازه تنظیم کند |
| محیط کار | مراحل یک کار را توضیح دهد و درک طرف مقابل را بررسی کند |
| تحصیل و همکاری | وظایف را تقسیم کند، توافق را بازگو کند و با تغییر برنامه کنار بیاید |
| خبر و رسانه | نکته‌های اصلی خبر کوتاه را منتقل کند و واقعیت را از نظر جدا کند |
| توضیح و انتقال اطلاعات | دستورالعمل کوتاه را برای نفر دیگری روشن و خلاصه کند |
| مشارکت و حل اختلاف | مسئله‌ای را مؤدبانه مطرح کند، راه‌حل بخواهد و برای کار گروهی توافق کند |

این مسیر با توصیف‌گرهای ارتباطی B1 هم‌راستاست. پوشش شامل درک نکته و
جزئیات کاربردی، نوشتن متن پیوسته، گفتار و تمرین تعامل، و انتقال اطلاعات است.
تمرین‌های تعاملی با نقش و پاسخ نمونه شبیه‌سازی می‌شوند. ارزیابی گفتار زنده
و صدای ضبط‌شده هنوز در این بسته انجام نشده است. منبع معیارها
[CEFR Companion Volume 2020](https://rm.coe.int/common-european-frameworkof-reference-for-languages-learning-teaching/16809ea0d4)
است. متن‌های تمرین برای این دوره نوشته شده‌اند.

## پیش‌نمایش در نسخهٔ دیباگ

از ریشهٔ مخزن، در checkout آزمایشی، فرمان زیر را اجرا کنید. کاتالوگ اصلی
محلی حفظ می‌شود و واحدهای آزمایشی به آن اضافه می‌شوند.

```sh
python3 - <<'PY'
import json
import shutil
from pathlib import Path

drafts = Path("tools/learning/drafts/practice-pilot")
assets = Path("composeApp/src/commonMain/composeResources/files/learning")
index = assets / "index.json"
catalog = json.loads(index.read_text(encoding="utf-8"))
for level in ("a1", "a2", "b1"):
    units = json.loads((drafts / f"{level}-index.json").read_text(encoding="utf-8"))["units"]
    for unit in units:
        source = drafts / unit["file"]
        unit["file"] = f"{level}/{unit['id']}.json"
        destination = assets / unit["file"]
        destination.parent.mkdir(exist_ok=True)
        shutil.copyfile(source, destination)
        catalog["units"] = [old for old in catalog["units"] if old["id"] != unit["id"]]
        catalog["units"].append(unit)
index.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
PY
python3 tools/learning/validate_dialogues.py
```

بیلد دیباگ را روی نصب آزمایشی تازه باز کنید. بستهٔ دانلودشده در هر سطح
بر واحد محلی همان سطح اولویت دارد. در پیش‌نمایش محلی، پخش درس می‌تواند از
صدای فعلی اپ استفاده کند. بسته‌های عمومی فعلاً این واحدها را دریافت نمی‌کنند.

## تولید MP3 با XTTS

روی دستگاهی که XTTS نصب است سرویس پروژه را با `xtts-on` روی پورت ۸۰۲۰
اجرا کنید. سپس از ریشهٔ مخزن:

```sh
drafts=tools/learning/drafts/practice-pilot
output="$(mktemp -d)"
python3 tools/learning/synth_audio.py "$drafts/a1-index.json" "$output/a1" --index
python3 tools/learning/synth_audio.py "$drafts/a2-index.json" "$output/a2" --index
python3 tools/learning/synth_audio.py "$drafts/b1-index.json" "$output/b1" --index
```

تعداد کلیپ‌ها به‌ترتیب **۶، ۴۲ و ۷۸** است. هر پوشه یک manifest دارد.
گزینهٔ `--rate-percent 10` را می‌توان با پوشهٔ خروجی جدا برای مقایسهٔ
ریتم اجرا کرد. قبل از انتشار، تطبیق کاتالوگ نسخه‌بندی‌شده با manifest و
بازبینی شنیداری فایل‌ها لازم است.
