# پایلوت یادگیری A2 و B1

A2 سه موقعیت روزمره دارد و B1 یک واحد سه‌درسی دربارهٔ انتظار و تجربه.
هر درس متن کوتاه، دیالوگ، دو سؤال درک مطلب، یک تمرین شنیداری و یک تکلیف
پاسخ‌باز با نمونه و چک‌لیست دارد. پایان واحد A2 سه سؤال با موقعیت‌های تازه
دارد. متن‌ها برای این پایلوت نوشته شده‌اند. سطح‌ها برآورد آموزشی‌اند.

## پیش‌نمایش در نسخهٔ دیباگ

از ریشهٔ مخزن این فرمان را در یک checkout تمیز اجرا کنید تا هر دو واحد
به کاتالوگ محلی نسخهٔ آزمایشی اضافه شوند.

```sh
python3 - <<'PY'
import json
import shutil
from pathlib import Path

drafts = Path("tools/learning/drafts/practice-pilot")
assets = Path("composeApp/src/commonMain/composeResources/files/learning")
index = assets / "index.json"
catalog = json.loads(index.read_text(encoding="utf-8"))
for level in ("a2", "b1"):
    unit = json.loads((drafts / f"{level}-index.json").read_text(encoding="utf-8"))["units"][0]
    unit["file"] = f"{level}/{unit['id']}.json"
    destination = assets / unit["file"]
    destination.parent.mkdir(exist_ok=True)
    shutil.copyfile(drafts / f"{level}.json", destination)
    catalog["units"] = [old for old in catalog["units"] if old["id"] != unit["id"]]
    catalog["units"].append(unit)
index.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
PY
python3 tools/learning/validate_dialogues.py
```

بیلد دیباگ را روی نصب آزمایشی تازه باز کنید. اگر بستهٔ A2 دانلودشده در
نصب آزمایشی وجود دارد، اپ آن را به‌جای واحد محلی A2 نشان می‌دهد.
در پیش‌نمایش محلی، پخش درس می‌تواند از صدای فعلی اپ استفاده کند.
تغییرات کاتالوگ پیش‌نمایش برای انتشار عمومی در نظر گرفته نشده‌اند.

## تولید MP3 با XTTS

سرویس فعلی XTTS پروژه را با `xtts-on` روی دستگاهی که مدل روی آن نصب
شده اجرا کنید. فرمان‌ها فرض می‌کنند سرویس روی همان دستگاه و روی پورت
۸۰۲۰ در دسترس است. از ریشهٔ repo اجرا کنید.

```sh
drafts=tools/learning/drafts/practice-pilot
output="$(mktemp -d)"
python3 tools/learning/synth_audio.py "$drafts/a2.json" "$output/a2"
python3 tools/learning/synth_audio.py "$drafts/b1.json" "$output/b1"
```

برای مقایسهٔ ریتم در A2 می‌توانید همان متن را با تنظیم سرعت جداگانه
بسازید. پس از شنیدن هر دو خروجی، یکی را برای بسته انتخاب کنید.

```sh
python3 tools/learning/synth_audio.py "$drafts/a2.json" "$output/a2-faster" --rate-percent 10
```

هر خروجی شامل ۱۸ فایل MP3 و یک `manifest.json` است. در نمونهٔ پنجشنبه
و بازدید خانه، عددها، ساعت‌ها و پیوستگی کلمات را گوش کنید. manifestهای
این مرحله خروجی ساخت صوت هستند. برای انتشار، فایل‌های صوتی و manifest
پایلوت باید با بسته و کاتالوگ نسخه‌بندی‌شدهٔ مخزن محتوا هماهنگ شوند.
