"""Provision only the isolated demo flash. Never package the physical board's data/."""
import json
import os
from pathlib import Path
import shutil
import time

Import("env")

root = Path(env.subst("$PROJECT_DIR")).parent
data = Path(env.subst("$BUILD_DIR")) / "wokwi-data"
env.Replace(PROJECT_DATA_DIR=str(data))


if "buildfs" in COMMAND_LINE_TARGETS:
    cloud = os.environ.get("REHAB_WOKWI_CLOUD") == "1"
    folder = root / "demo" / (".tls-codespaces" if cloud else ".tls-wokwi")
    ca = folder / "ca.crt"
    if not ca.is_file():
        raise RuntimeError(f"Missing Wokwi CA: {ca}")
    data.mkdir(parents=True, exist_ok=True)
    config = {
        "ssid": "Wokwi-GUEST", "password": "", "url": "https://host.wokwi.internal:8444",
        "deviceKey": "rehab-demo-module-01", "caPem": ca.read_text(encoding="ascii"),
        "emptyMv": 3300, "fullMv": 4200, "divider": 1, "buildEpoch": int(time.time()),
    }
    if cloud:
        connection = json.loads((folder / "connection.json").read_text(encoding="utf-8"))
        config["url"] = connection["url"]
        config["deviceKey"] = connection["devices"]["DEMO-01"]
        relay_ca = root / "demo" / ".tls-wokwi" / "ca.crt"
        if relay_ca.is_file():
            config["relayCaPem"] = relay_ca.read_text(encoding="ascii")
    (data / "device.json").write_text(json.dumps(config, indent=2), encoding="ascii")
    framework = Path(env.PioPlatform().get_package_dir("framework-arduinoespressif32"))
    shutil.copyfile(framework / "tools" / "partitions" / "boot_app0.bin", data.parent / "boot_app0.bin")
