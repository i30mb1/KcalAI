"""Снимает Baseline Profile с приложения: какой код нужен на старте и в обычный день.

    ./gradlew :app:recordBaselineProfile        — собрать, снять, положить в app/src/main/baselineProfiles
    python tools/startup/record.py --apk … --out … [--serial …]

Перед выпуском это делает сама :app:publishReleaseBundle. Телефон нужен разблокированный, Android 14 и новее;
сценарий идёт около минуты и сам нажимает на экран. Дневник не задет: сборка ставится под своим id
n7.kcalai.profiling, со своей пустой базой, и после записи удаляется.

Плагин androidx.baselineprofile делает то же, но ставит сборку под id настоящего приложения.
"""
import argparse
import os
import re
import sys
import time

from phone import adb, launch, save_profile

APP = "n7.kcalai.profiling"
OURS = "Ln7/kcalai/"
# Латиницей: `adb shell input text` кириллицу не набирает.
FOODS = ("cola 200", "nutella 20", "cola zero 330")


def pick_device():
    """ANDROID_SERIAL, иначе телефон, иначе эмулятор."""
    if os.environ.get("ANDROID_SERIAL"):
        return os.environ["ANDROID_SERIAL"]
    found = re.findall(r"^(\S+)\tdevice$", adb(None, "devices"), re.M)
    if not found:
        sys.exit("нет подключённого телефона")
    return min(found, key=lambda s: (s.startswith("emulator-"), "_adb-tls" in s))


def tap(serial, pattern):
    """Нажать на то, у чего в разметке экрана есть такой признак. Нет его — запись неполная, и это ошибка."""
    # Экран живой: шит ещё едет, персонажи двигаются — снимок разметки удаётся не с первого раза.
    for _ in range(6):
        xml = adb(serial, "shell", "rm -f /data/local/tmp/kcal-ui.xml; uiautomator dump /data/local/tmp/kcal-ui.xml >/dev/null 2>&1; "
                                   "cat /data/local/tmp/kcal-ui.xml 2>/dev/null; rm -f /data/local/tmp/kcal-ui.xml")
        for node in re.findall(r"<node [^>]*>", xml):
            if f'package="{APP}"' in node and re.search(pattern, node):
                left, top, right, bottom = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
                adb(serial, "shell", f"input tap {(left + right) // 2} {(top + bottom) // 2}")
                time.sleep(1)
                return
        time.sleep(1)
    focus = re.search(r"mCurrentFocus=.*", adb(serial, "shell", "dumpsys window"))
    sys.exit(f"на экране нет «{pattern}», открыто: {focus and focus.group(0)}, узлов в разметке: {xml.count('<node ')}")


def ordinary_day(serial):
    """Открыть и закрыть цель, записать еду, полистать переписку и дни."""
    width, height = map(int, re.findall(r"(\d+)x(\d+)", adb(serial, "shell", "wm size"))[-1])
    x, up, down = width // 2, height * 35 // 100, height * 65 // 100
    # Цель — первой: когда лента прокручена, шапка свёрнута и плиток в ней нет.
    tap(serial, r'content-desc="белки \d')
    adb(serial, "shell", "sleep 1; input keyevent BACK; sleep 1")
    for food in FOODS:
        tap(serial, r'class="android\.widget\.EditText"')
        adb(serial, "shell", f"input text '{food.replace(' ', '%s')}'; sleep 1.5; input keyevent ENTER; sleep 1.5")
    adb(serial, "shell", "input keyevent BACK; sleep 1")
    for a, b in ((up, down), (up, down), (down, up), (down, up)):
        adb(serial, "shell", f"input swipe {x} {a} {x} {b} 200; sleep 0.7")
    for a, b in ((width // 5, width * 4 // 5), (width * 4 // 5, width // 5)):
        adb(serial, "shell", f"input swipe {a} {height // 2} {b} {height // 2} 200; sleep 1")


def main():
    args = argparse.ArgumentParser()
    args.add_argument("--serial")
    args.add_argument("--apk", required=True)
    args.add_argument("--out", required=True)
    args = args.parse_args()

    serial = args.serial or pick_device()
    if int(adb(serial, "shell", "getprop ro.build.version.sdk")) < 34:
        sys.exit("профиль снимается с Android 14 и новее")
    adb(serial, "shell", "input keyevent KEYCODE_WAKEUP")
    if "isKeyguardShowing=true" in adb(serial, "shell", "dumpsys window"):
        sys.exit("телефон заблокирован")

    print(f"Снимаю профиль с {serial}: около минуты телефон лучше не трогать")
    adb(serial, "install", "-r", args.apk)
    try:
        adb(serial, "shell", f"pm clear {APP}")
        # Первый запуск раскладывает справочник, а через пять секунд приложение подкладывает себе профили
        # библиотек. В сборку они едут и так — стираем их, чтобы записалось только исполненное.
        launch(serial, APP, 20)
        time.sleep(7)
        adb(serial, "shell", f"am force-stop {APP}; pm art clear-app-profiles {APP}")
        launch(serial, APP, 10)
        time.sleep(1)
        ordinary_day(serial)
        save_profile(serial, APP)
        # Старты с заполненной лентой: так приложение открывают каждый день.
        for _ in range(3):
            launch(serial, APP, 10)
            time.sleep(1)
            save_profile(serial, APP)
        adb(serial, "shell", f"pm dump-profiles --dump-classes-and-methods {APP}")
        rules = adb(serial, "shell", f"cat /data/misc/profman/{APP}-primary.prof.txt").splitlines()
    finally:
        adb(serial, "uninstall", APP)

    rules = sorted({rule.strip() for rule in rules if re.match(r"[HSP]*L\S+;", rule)})
    ours = sum(OURS in rule for rule in rules)
    if ours < 500:
        sys.exit(f"в профиле только {ours} правил своего кода из {len(rules)} — запись не удалась")
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    with open(args.out, "w", encoding="utf-8", newline="\n") as file:
        file.write("\n".join(rules) + "\n")
    print(f"Профиль снят: {len(rules)} правил, своих {ours}")


if __name__ == "__main__":
    main()
