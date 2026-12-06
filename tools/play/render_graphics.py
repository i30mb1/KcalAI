"""
Графика: tools/play/graphics.html → иконка 512×512 и баннер 1024×500 для Google Play,
иконка 1024×1024 для iPhone.

Рендерит headless-браузер на Chromium (Chrome или Edge). Путь к браузеру — аргументом,
иначе ищется стандартное место Edge на Windows и Chrome на macOS.

    python tools/play/render_graphics.py ["C:/path/to/chrome.exe"]
"""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PAGE = ROOT / "tools/play/graphics.html"
PLAY = ROOT / "fastlane/metadata/android/ru-RU/images"
IOS_ICON = ROOT / "iosApp/KcalAI/Assets.xcassets/AppIcon.appiconset/AppIcon-1024.png"
EDGE = Path("C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe")
CHROME = Path("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome")

SHOTS = {
    PLAY / "icon.png": ("icon", 512, 512),
    PLAY / "featureGraphic.png": ("feature", 1024, 500),
    IOS_ICON: ("ios", 1024, 1024),
}


def flatten(path: Path) -> None:
    """App Store не принимает иконку с альфа-каналом; фон у #ios непрозрачный, его и оставляем."""
    from PIL import Image

    image = Image.open(path)
    if image.mode in ("RGBA", "LA", "P"):
        background = Image.new("RGBA", image.size, (44, 38, 24, 255))
        image = Image.alpha_composite(background, image.convert("RGBA"))
    image.convert("RGB").save(path)


def main() -> None:
    browser = Path(sys.argv[1]) if len(sys.argv) > 1 else (EDGE if EDGE.exists() else CHROME)
    for target, (frame, width, height) in SHOTS.items():
        target.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(
            [
                str(browser),
                "--headless=new",
                "--disable-gpu",
                "--hide-scrollbars",
                "--force-device-scale-factor=1",
                f"--window-size={width},{height}",
                "--virtual-time-budget=3000",
                f"--screenshot={target}",
                f"{PAGE.as_uri()}#{frame}",
            ],
            check=True,
            capture_output=True,
        )
        if target == IOS_ICON:
            flatten(target)
        print(target)


if __name__ == "__main__":
    main()
