"""Resolve the Android test runner before booting the emulator."""
import re
import subprocess
import time
from pathlib import Path


def prepare():
    command = ["bash", "./gradlew", ":app:prepareAndroidRunner", "--dependency-verification",
               "strict", "--no-daemon", "--console=plain"]
    for attempt in range(2):
        result = subprocess.run(command, cwd=Path(__file__).resolve().parents[2] / "android",
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        print(result.stdout, flush=True)
        limited = re.search(
            r"Could not (?:GET|HEAD) 'https://repo\.maven\.apache\.org/maven2/[^'\n]+'\.\s*"
            r">\s*Received status code 429\b", result.stdout)
        if result.returncode and not attempt and limited:
            print("Maven Central HTTP 429. Retrying runner preparation once in 60 seconds.", flush=True)
            time.sleep(60)
            continue
        result.check_returncode()
        return


if __name__ == "__main__":
    prepare()
