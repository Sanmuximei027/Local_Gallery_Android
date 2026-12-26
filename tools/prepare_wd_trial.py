"""Copy verified WD trial files (or --dino) into an already installed debug build."""
import argparse
import hashlib
from pathlib import Path
import shutil
import subprocess
import uuid

ROOT = Path(__file__).resolve().parents[1]
FILES = {
    "model.onnx": "6d1bef6b8d319838133489014666f368e9bd63c9a7b475ee5cb1bd557a10f916",
    "tags_info.csv": "ccca34987f2320b189768c896e297b43b379cf309f4ef12bedbbc60a8ce27d51",
}
DINO = {"model.onnx": "4449c5faaecf741ec346e23b9f41e10ba74920c5e24e792cd5c375b1979cfcd9"}


def adb_path():
    if path := shutil.which("adb"):
        return path
    for line in (ROOT / "local.properties").read_text(encoding="utf-8").splitlines():
        if line.startswith("sdk.dir="):
            sdk = line.split("=", 1)[1].replace("\\:", ":").replace("\\\\", "\\")
            return str(Path(sdk) / "platform-tools" / "adb.exe")
    raise SystemExit("Pass --adb with the path to adb.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb")
    parser.add_argument("-s", "--serial")
    parser.add_argument("--check-only", action="store_true")
    parser.add_argument("--dino", action="store_true", help="Use the exported DINOv2-S/14 graph")
    args = parser.parse_args()
    folder = ROOT / ".gradle" / ("dino-phase1" if args.dino else "wd-phase1")
    dest = "no_backup/dinov2-small" if args.dino else "no_backup/wd-vit-v3"
    files = DINO if args.dino else FILES
    for name, expected in files.items():
        digest = hashlib.sha256()
        with (folder / name).open("rb") as source:
            for block in iter(lambda: source.read(1024 * 1024), b""):
                digest.update(block)
        if digest.hexdigest() != expected:
            raise SystemExit(f"{name} failed SHA-256 verification")
        print(f"{name} verified locally")
    if args.check_only:
        return

    adb = [args.adb or adb_path()]
    if args.serial:
        adb.extend(["-s", args.serial])

    def shell(command):
        return subprocess.check_output(adb + ["shell", "-T", command], stdin=subprocess.DEVNULL)

    def private(command):
        return shell(f"run-as com.example.localgallery sh -c '{command}'")

    private(f"mkdir -p {dest}")
    for name, expected in files.items():
        destination = f"{dest}/{name}"
        # Windows adb shell can truncate stdin at Ctrl-Z. Use the binary sync protocol
        # and pipe on the device so only the shell needs access to its temporary file.
        temp = f"/data/local/tmp/pichub-wd-{uuid.uuid4().hex}"
        try:
            subprocess.run(adb + ["push", str(folder / name), temp], check=True)
            shell(f"cat {temp} | run-as com.example.localgallery sh -c "
                  f"'umask 077 && cat > {destination}.part && chmod 600 {destination}.part'")
        finally:
            shell(f"rm -f {temp}")
        if private(f"sha256sum {destination}.part").split()[0].decode() != expected:
            raise SystemExit(f"{name} failed on-device verification")
        private(f"mv {destination}.part {destination}")
        print(f"{name} verified on device")


if __name__ == "__main__":
    main()
