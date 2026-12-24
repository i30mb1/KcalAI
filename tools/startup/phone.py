"""Телефон через adb: холодный запуск со временем и профиль, снятый с приложения."""
import os
import re
import subprocess
import sys
import time

ADB = os.path.join(os.environ.get("ANDROID_HOME") or os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk"),
                   "platform-tools", "adb")

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding="utf-8", line_buffering=True)


def adb(serial, *args):
    done = subprocess.run([ADB, *(["-s", serial] if serial else []), *args], capture_output=True, text=True, encoding="utf-8", errors="replace")
    if done.returncode:
        sys.exit(f"adb {' '.join(args)}: {done.stdout}{done.stderr}")
    return done.stdout


def millis(text):
    """«+1s234ms» и «+345ms» — в миллисекунды."""
    seconds, rest = re.fullmatch(r"\+(?:(\d+)s)?(\d+)ms", text).groups()
    return int(seconds or 0) * 1000 + int(rest)


def launch(serial, app, wait_ready):
    """Один холодный запуск: (первый кадр, готовая лента или None)."""
    # Фоновая работа успевает поднять процесс между остановкой и запуском — такой старт тёплый, его повторяют.
    for _ in range(4):
        adb(serial, "shell", f"am force-stop {app}; logcat -c; sleep 0.5")
        out = adb(serial, "shell", f"am start -W -n {app}/n7.kcalai.MainActivity")
        if "LaunchState: COLD" in out:
            break
    else:
        sys.exit(f"запуск не холодный или не удался:\n{out}")
    first = int(re.search(r"TotalTime: (\d+)", out).group(1))
    until = time.time() + wait_ready
    while time.time() < until:
        ready = re.search(rf"Fully drawn {re.escape(app)}/\S+: (\+\w+)", adb(serial, "shell", "logcat -d -s ActivityTaskManager:I"))
        if ready:
            return first, millis(ready.group(1))
        time.sleep(0.2)
    return first, None


def receiver(app):
    return f"{app}/androidx.profileinstaller.ProfileInstallReceiver"


def save_profile(serial, app):
    """Работающее приложение записывает на диск то, что успело исполнить."""
    out = adb(serial, "shell", f"am broadcast -a androidx.profileinstaller.action.SAVE_PROFILE {receiver(app)}")
    if "result=12" not in out:
        sys.exit(f"профиль не сохранился:\n{out}")
    time.sleep(1)
