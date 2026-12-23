"""
Картинки магазинов из настоящего экрана дневника: tools/play/store/store.html → PNG.

Сначала экран рисует тест (день в нём выдуманный):
    STORE_SHOTS=1 ./gradlew.bat :feature:diary:testAndroidHostTest --tests "*StoreScreens*"
    ./gradlew.bat :core:webhost:syncWebBundle
    node tools/play/store/shoot_web.mjs core/webhost/build/webBundle/files/web feature/diary/build/store/web
    python tools/play/render_store.py <папка>

Google Play — 1080×1920, App Store — 1320×2868 (iPhone 6,9") и 2752×2064 (iPad 13");
меньшие размеры Apple делает сама.
"""
import json
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from tempfile import TemporaryDirectory

from PIL import Image

HERE = Path(__file__).resolve().parent
SHOTS = HERE.parents[1] / "feature/diary/build/store"
SIZES = {"google": (1080, 1920), "apple": (1320, 2868), "ipad": (2752, 2064)}
FRAMES = {"google": 8, "apple": 10, "ipad": 9}  # больше восьми Google Play не берёт, App Store — до десяти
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
    Image.open(target).convert("RGB").save(target)  # магазины не берут прозрачность


def main() -> None:
    out = Path(sys.argv[1]).resolve()
    out.mkdir(parents=True, exist_ok=True)
    tints()
    with ThreadPoolExecutor(4) as pool:
        for job in [pool.submit(render, out / f"{s}-{n}.png", s, n) for s in SIZES for n in range(1, FRAMES[s] + 1)]:
            job.result()


if __name__ == "__main__":
    main()
