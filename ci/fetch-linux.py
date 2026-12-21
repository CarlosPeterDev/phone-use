"""Puts the Linux system into the app: proot (from Termux's packages) and an Alpine root filesystem, per
processor. Every download is checked against the SHA-256 its publisher lists. Android only unpacks files
named lib*.so, hence the names."""
import hashlib, io, lzma, os, re, subprocess, sys, tarfile, tempfile, urllib.request

ABIS = {"arm64-v8a": ("aarch64", "aarch64"), "armeabi-v7a": ("arm", "armv7"), "x86_64": ("x86_64", "x86_64")}
TERMUX = "https://packages.termux.dev/apt/termux-main/"
ALPINE = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/"


def get(url, sha256=None):
    data = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "phoneuse-build"}), timeout=120).read()
    if sha256 and hashlib.sha256(data).hexdigest() != sha256:
        sys.exit("Checksum mismatch: " + url)
    return data


for abi, (termux, alpine) in ABIS.items():
    out = f"app/src/main/jniLibs/{abi}"
    os.makedirs(out, exist_ok=True)
    index = get(f"{TERMUX}dists/stable/main/binary-{termux}/Packages").decode()
    packages = {}
    for block in index.split("\n\n"):
        fields = dict(re.findall(r"^([\w-]+): (.*)$", block, re.M))
        if "Package" in fields:
            packages[fields["Package"]] = fields
    wanted = {
        "proot": {"bin/proot": "libproot.so", "libexec/proot/loader": "libproot_loader.so"},
        "libtalloc": {"lib/libtalloc.so": "libtalloc.so"},
        "libandroid-shmem": {"lib/libandroid-shmem.so": "libandroid-shmem.so"},
    }
    for name, files in wanted.items():
        p = packages[name]
        print(abi, name, p["Version"])
        with tempfile.TemporaryDirectory() as tmp:
            deb = os.path.join(tmp, "p.deb")
            open(deb, "wb").write(get(TERMUX + p["Filename"], p["SHA256"]))
            member = next(m for m in subprocess.check_output(["ar", "t", deb], text=True).split() if m.startswith("data.tar"))
            data = subprocess.check_output(["ar", "p", deb, member])
            with tarfile.open(fileobj=io.BytesIO(data), mode="r:*") as tar:
                members = {m.name.split("/usr/", 1)[-1]: m for m in tar.getmembers()}
                for source, target in files.items():
                    m = members[source]
                    while m.issym():
                        folder = os.path.dirname(source)
                        source = os.path.normpath(os.path.join(folder, m.linkname))
                        m = members[source]
                    open(os.path.join(out, target), "wb").write(tar.extractfile(m).read())
    releases = get(f"{ALPINE}{alpine}/latest-releases.yaml").decode()
    entry = next(e for e in re.split(r"^-\s*$", releases, flags=re.M) if "flavor: alpine-minirootfs" in e)
    file = re.search(r"file: (\S+)", entry).group(1)
    digest = re.search(r"sha256: (\S+)", entry).group(1)
    print(abi, file)
    open(os.path.join(out, "libalpine.so"), "wb").write(get(f"{ALPINE}{alpine}/{file}", digest))
