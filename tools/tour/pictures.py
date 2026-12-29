"""Put the numbers of the tour page on screenshots of the running app.

  uv run --with pillow tools/tour/pictures.py <screenshots> [-fa | -fr]

<screenshots> holds <section>.png for every section, taken at 1080 x 2340 without a balloon on it; Persian screens are mirrored, and so
are the places below. Never use a video, a text or a card of somebody else: a local video made of our own lesson picture and
voices, a lesson and the default deck are enough.
"""
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFont, ImageOps, ImageStat

RESOURCES = Path(__file__).resolve().parents[2] / "composeApp/src/commonMain/composeResources"
STATUS_BAR, NAVIGATION_BAR, WIDTH = 80, 66, 640
BLUE = (33, 63, 140)
# The middle of each number, in the order of the notes; None below the screen gets an arrow at the edge.
PLACES = {
    "home": [(110, 760), (520, 1720), (420, 2110), (862, 320)],
    "lessons": [(1000, 290)],
    "lesson": [(785, 300)],
    "reader": [(960, 1480), (745, 2180)],
    "video": [(990, 1345), (240, 1010), (242, 2183), (722, 1010)],
    "shadow": [(390, 1880), (545, 1860), (735, 1880), (250, 2105)],
    "dictation": [(990, 690), (870, 1250), (990, 270)],
    "cards": [(540, 1500), (540, 2050), (335, 330), (682, 170)],
    "backup": [(780, 915), (640, 1510), (800, 2215), None],
}

# The playback buttons stay left to right in Persian.
NOT_MIRRORED = {("reader", 2), ("video", 3)}

VIDEO = {"video": (0, 248, 1080, 856), "shadow": (28, 248, 1052, 816)}


def fill_video(screen, box):
    """A paused video may still be black: show our picture behind its buttons."""
    area = screen.crop(box)
    if ImageStat.Stat(area.convert("L")).median[0] < 5:
        picture = ImageOps.fit(Image.open(RESOURCES / "drawable/lesson_meeting.jpg").convert("RGB"), area.size)
        screen.paste(ImageChops.lighter(area, picture.point(lambda value: value * .45)), box)


def main(folder, suffix):
    mirrored = suffix == "-fa"
    digits = "۰۱۲۳۴۵۶۷۸۹" if mirrored else "0123456789"
    font = ImageFont.truetype(str(RESOURCES / "font/vazirmatn_bold.ttf"), 64)
    out = RESOURCES / f"drawable{suffix}"
    out.mkdir(exist_ok=True)
    for section, places in PLACES.items():
        screen = Image.open(folder / f"{section}.png").convert("RGB")
        if section in VIDEO:
            fill_video(screen, VIDEO[section])
        draw = ImageDraw.Draw(screen)
        for index, place in enumerate(places, 1):
            x, y = place or (540, screen.height - NAVIGATION_BAR - 130)
            if mirrored and (section, index) not in NOT_MIRRORED:
                x = screen.width - x
            r = 46
            draw.ellipse((x - r - 7, y - r - 7, x + r + 7, y + r + 7), fill="white")
            draw.ellipse((x - r, y - r, x + r, y + r), fill=BLUE)
            draw.text((x, y), digits[index], font=font, fill="white", anchor="mm")
            if not place:
                draw.polygon([(x - 34, y + 66), (x + 34, y + 66), (x, y + 108)], fill=BLUE)
        screen = screen.crop((0, STATUS_BAR, screen.width, screen.height - NAVIGATION_BAR))
        screen = screen.resize((WIDTH, round(screen.height * WIDTH / screen.width)), Image.LANCZOS)
        screen.save(out / f"tour_{section}.webp", quality=74, method=6)


if __name__ == "__main__":
    main(Path(sys.argv[1]), sys.argv[2] if len(sys.argv) > 2 else "")
