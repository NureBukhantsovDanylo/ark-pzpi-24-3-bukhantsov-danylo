"""Provision only the isolated demo flash. Never package the physical board's data/."""
import json
from pathlib import Path
import shutil
import time

Import("env")

root = Path(env.subst("$PROJECT_DIR")).parent
data = Path(env.subst("$BUILD_DIR")) / "wokwi-data"
env.Replace(PROJECT_DATA_DIR=str(data))


if "buildfs" in COMMAND_LINE_TARGETS:
    ca = root / "demo" / ".tls-wokwi" / "ca.crt"
    if not ca.is_file():
        raise RuntimeError("Start the demo first with python demo/wokwi.py up")
    data.mkdir(parents=True, exist_ok=True)
    config = {
        "ssid": "Wokwi-GUEST", "password": "", "url": "https://host.wokwi.internal:8444",
        "deviceKey": "rehab-demo-module-01", "caPem": ca.read_text(encoding="ascii"),
        "emptyMv": 3300, "fullMv": 4200, "divider": 1, "buildEpoch": int(time.time()),
    }
    (data / "device.json").write_text(json.dumps(config, indent=2), encoding="ascii")
    framework = Path(env.PioPlatform().get_package_dir("framework-arduinoespressif32"))
    shutil.copyfile(framework / "tools" / "partitions" / "boot_app0.bin", data.parent / "boot_app0.bin")
