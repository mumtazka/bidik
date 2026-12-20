from pathlib import Path
import json,subprocess,csv,xml.etree.ElementTree as ET
cache=Path.home()/".gradle/caches/modules-2/files-2.1"
with Path("docs/inventory.csv").open("w") as f:
    table=csv.writer(f,lineterminator="\n")
    table.writerow(["system","id","version","declared license","source"])
    for line in Path("app/gradle.lockfile").read_text().splitlines():
        if line.count(":")!=2 or line.startswith("#"):continue
        g,a,v=line.partition("=")[0].split(":")
        pom=next((cache/g/a/v).glob("*/*.pom"),None)
        names=[];links=[]
        if pom:
            for node in ET.parse(pom).findall(".//{*}license"):
                names.append(node.findtext("{*}name",""))
                links.append(node.findtext("{*}url",""))
        table.writerow(["Gradle",g+":"+a,v," / ".join(names) or "review"," ".join(links)])
    data=json.loads(subprocess.check_output(["cargo","metadata","--locked","--offline","--format-version=1","--filter-platform","aarch64-linux-android"]))
    notices=set()
    for p in data["packages"]:
        if not p["source"]:continue
        table.writerow(["Cargo",p["name"],p["version"],p["license"],p["repository"]])
        base=Path(p["manifest_path"]).parent
        for pattern in ("LICENSE-MIT*","LICENSE-APACHE*","LICENSE","NOTICE*","COPYING*"):
            for path in base.glob(pattern):
                if path.is_file():
                    notices.add(path.read_text(errors="replace"))
    Path("docs/RUST-LICENSES.txt").write_text("\n\n".join(sorted(notices)))
