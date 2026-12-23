"""
Картинки магазинов из настоящего экрана дневника: tools/play/store/store.html → PNG.

Сначала экран рисует тест (день в нём выдуманный):
    STORE_SHOTS=1 ./gradlew.bat :feature:diary:testAndroidHostTest --tests "*StoreScreens*"
    ./gradlew.bat :core:webhost:syncWebBundle
    node tools/play/store/shoot_web.mjs core/webhost/build/webBundle/files/web feature/diary/build/store/web
    python tools/play/render_store.py [папка — примерить, не трогая готовые]

Google Play — 1080×1920, App Store — 1206×2622 (iPhone 6,3", обязателен),
1320×2868 (iPhone 6,9") и 2752×2064 (iPad 13"); остальные размеры Apple делает сама.
Готовые лежат в fastlane: там их и берут для загрузки в магазины.
"""
import json
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from tempfile import TemporaryDirectory

from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
SHOTS = ROOT / "feature/diary/build/store"
SIZES = {"google": (1080, 1920), "apple": (1320, 2868), "ipad": (2752, 2064)}
FRAMES = {"google": 8, "apple": 10, "ipad": 9}  # больше восьми Google Play не берёт, App Store — до десяти
# Имена — как их ждёт fastlane: Google по номерам, Apple узнаёт устройство по размеру, а порядок — по имени.
PLACES = {
    "google": "fastlane/metadata/android/ru-RU/images/phoneScreenshots/{}.png",
    "apple": "fastlane/screenshots/ru/iphone-{:02}.png",
    "ipad": "fastlane/screenshots/ru/ipad-{:02}.png",
}
MEDIUM = ("fastlane/screenshots/ru/iphone-medium-{:02}.png", (1206, 2622))
CHROME = Path("C:/Program Files/Google/Chrome/Application/chrome.exe")


def tints() -> None:
    """Цвета краёв экрана: ими продолжаются полоса статуса и низ телефона."""
    out = {}
    for store in SIZES:
        for shot in (SHOTS / store).glob("*.png"):
            im = Image.open(shot).convert("RGB")
            w, h = im.size
            corners = [im.getpixel(p) for p in ((4, 1), (w - 5, 1), (4, h - 2), (w - 5, h - 2))]
            out[f"{store}/{shot.stem}"] = ["#%02x%02x%02x" % c for c in corners] + [sum(corners[0]) < 300]
    (HERE / "store/tints.js").write_text("const TINTS = " + json.dumps(out), encoding="utf-8")


def render(target: Path, store: str, n: int) -> None:
    w, h = SIZES[store]
    with TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        subprocess.run(
            [str(CHROME), "--headless=new", "--disable-gpu", "--hide-scrollbars", "--allow-file-access-from-files",
             f"--user-data-dir={profile}", f"--window-size={w},{h}", "--force-device-scale-factor=1",
             "--virtual-time-budget=4000", f"--screenshot={target}", f"{(HERE / 'store/store.html').as_uri()}#{store}-{n}"],
            check=True, capture_output=True, timeout=60,
        )
    Image.open(target).convert("RGB").save(target, optimize=True)  # магазины не берут прозрачность


def medium(out: Path) -> None:
    """iPhone 6,3" — тот же кадр меньше: пропорции экранов расходятся на пару точек."""
    for n in range(1, FRAMES["apple"] + 1):
        big = Image.open(out / PLACES["apple"].format(n))
        big.resize(MEDIUM[1], Image.LANCZOS).save(out / MEDIUM[0].format(n), optimize=True)


def main() -> None:
    out = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else ROOT
    for place in PLACES.values():
        (out / place).parent.mkdir(parents=True, exist_ok=True)
    tints()
    with ThreadPoolExecutor(4) as pool:
        jobs = [pool.submit(render, out / PLACES[s].format(n), s, n) for s in SIZES for n in range(1, FRAMES[s] + 1)]
        for job in jobs:
            job.result()
    medium(out)


if __name__ == "__main__":
    main()
