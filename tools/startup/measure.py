"""Холодный запуск сборки для людей (n7.kcalai.minified) в четырёх видах — медианы.

    python tools/startup/measure.py [--serial СЕРИЙНЫЙ_НОМЕР] [--runs 15] [--apk путь]

Виды — те же, что у Jetpack Macrobenchmark:
  none     — без предкомпиляции, все профили выброшены;
  profile  — скомпилировано по профилю из APK: так приложение ставится из Google Play;
  own      — то же и профиль, снятый с самого приложения за несколько запусков: столько дал бы
             свой Baseline Profile, если бы его положили в APK;
  speed    — скомпилировано всё.

Время — до первого кадра и до готовой ленты («Fully drawn», см. ReportDrawnAfter в MainActivity).
Дневник в n7.kcalai не задет: у сборки свой id. Эмулятор для выводов не годится, только телефон.
"""
import argparse
import os
import statistics
import sys
import time

from phone import adb, launch, save_profile, receiver

APP = "n7.kcalai.minified"
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
APK = os.path.join(ROOT, "app", "build", "outputs", "apk", "minified", "app-minified.apk")
FILTERS = {"none": "verify", "profile": "speed-profile", "own": "speed-profile", "speed": "speed"}


def compile_as(serial, mode):
    # Сначала выбросить накопленное: прошлые запуски уже записали приложению живой профиль.
    adb(serial, "shell", f"am force-stop {APP}; pm art clear-app-profiles {APP}")
    if mode in ("profile", "own"):
        out = adb(serial, "shell", f"am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE {receiver(APP)}")
        if "result=1" not in out:
            sys.exit(f"профиль из APK не встал:\n{out}")
        adb(serial, "shell", f"am force-stop {APP}")
    if mode == "own":
        for _ in range(5):
            launch(serial, APP, 5)
            time.sleep(1.5)
            save_profile(serial, APP)
        adb(serial, "shell", f"am force-stop {APP}")
    wanted = FILTERS[mode]
    adb(serial, "shell", f"pm compile -f -m {wanted} {APP}")
    # «Success» система отвечает и тогда, когда выбрала другой вид, — поэтому спрашивается итог.
    out = adb(serial, "shell", f"dumpsys package dexopt | grep -A3 -F '[{APP}]'")
    if f"[status={wanted}]" not in out:
        sys.exit(f"скомпилировано не как {wanted}:\n{out}")


def main():
    args = argparse.ArgumentParser()
    args.add_argument("--serial", default=os.environ.get("ANDROID_SERIAL"), required="ANDROID_SERIAL" not in os.environ)
    args.add_argument("--runs", type=int, default=15)
    args.add_argument("--apk", default=APK)
    args.add_argument("--modes", default=",".join(FILTERS))
    args = args.parse_args()

    adb(args.serial, "install", "-r", args.apk)
    adb(args.serial, "shell", "input keyevent KEYCODE_WAKEUP")
    # Самый первый запуск раскладывает справочник — в замер он не идёт.
    launch(args.serial, APP, 20)
    time.sleep(5)
    for mode in args.modes.split(","):
        compile_as(args.serial, mode)
        launch(args.serial, APP, 5)
        runs = [launch(args.serial, APP, 5) for _ in range(args.runs)]
        for name, values in (("первый кадр", [r[0] for r in runs]), ("лента готова", [r[1] for r in runs if r[1] is not None])):
            if values:
                print(f"{mode:8} {name:13} медиана {statistics.median(values):5.0f} мс   {min(values)}–{max(values)}   n={len(values)}")
            else:
                print(f"{mode:8} {name:13} приложение не сообщило")
    adb(args.serial, "shell", f"am force-stop {APP}")


if __name__ == "__main__":
    main()
