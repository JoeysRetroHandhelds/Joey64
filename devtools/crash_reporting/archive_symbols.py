"""Archive only matching unstripped ELF files from trusted local builds."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile


def elf(tool, path):
    text = subprocess.check_output([tool, "-n", "-S", "-W", path], text=True, errors="replace")
    m = re.search(r"Build ID:\s*([a-fA-F0-9]{16,128})\b", text)
    if not m:
        raise ValueError("missing build ID in "+path.name)
    return m[1].lower(), ".debug_info" in text or ".zdebug_info" in text


def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def archive(apk, output, tools, pairs):
    readelf = str(tools/"llvm-readelf") if tools else "llvm-readelf"
    apk_hash = digest(apk)
    manifest = {"apk_sha256":apk_hash,"modules":{}}
    output.mkdir(parents=True, exist_ok=True)
    target = output/apk_hash
    with tempfile.TemporaryDirectory(dir=output) as tmp, zipfile.ZipFile(apk) as z:
        stage = Path(tmp)
        for member, source in pairs:
            if not re.fullmatch(r"(?:lib|assets/drivers)/[\w.+/-]+\.so",member) or z.namelist().count(member)!=1:
                raise ValueError("missing or ambiguous APK member "+member)
            if member in manifest["modules"]:
                raise ValueError("repeated member")
            packaged = stage/"packaged"
            with z.open(member) as src, packaged.open("wb") as dest:
                shutil.copyfileobj(src,dest)
            build, _ = elf(readelf,packaged)
            candidate = stage/(build+".so")
            if candidate.exists():
                raise ValueError("duplicate build ID")
            shutil.copyfile(source,candidate)
            debug_id, has_debug = elf(readelf,candidate)
            if debug_id!=build or not has_debug:
                raise ValueError("wrong build or missing debug information for "+member)
            manifest["modules"][member] = dict(build=build, binary_sha256=digest(packaged), symbols_sha256=digest(candidate))
            packaged.unlink()
        if digest(apk)!=apk_hash:
            raise ValueError("APK changed while archiving")
        (stage/"manifest.json").write_text(json.dumps(manifest,indent=2,sort_keys=True))
        if target.exists():
            if json.loads((target/"manifest.json").read_text())!=manifest:
                raise ValueError("different existing archive")
            for record in manifest["modules"].values():
                if digest(target/(record["build"]+".so"))!=record["symbols_sha256"]:
                    raise ValueError("damaged archive")
        else:
            stage.rename(target)
    return target


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--tools", type=Path)
    parser.add_argument("--pair", required=True, action="append", nargs=2, metavar=("APK_MEMBER","UNSTRIPPED_FILE"))
    args=parser.parse_args()
    print(archive(args.apk,args.output,args.tools,args.pair))
