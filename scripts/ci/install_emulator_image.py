"""Prepare the Android CI image before the runner starts instrumentation."""
import subprocess
import sys


def install(sdkmanager: str) -> None:
    command = [sdkmanager, "--install", "system-images;android-35;google_apis;x86_64", "--channel=0"]
    try:
        subprocess.run(command, check=True)
    except subprocess.CalledProcessError as error:
        print(f"SDK image installation exited with {error.returncode}. Retrying once.", flush=True)
        subprocess.run(command, check=True)


if __name__ == "__main__":
    install(sys.argv[1])
