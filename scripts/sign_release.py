#!/usr/bin/env python3
"""Locally sign matching, audited release APKs with the owner's private key.
No network calls, no secret arguments, no automatic publishing or installation."""
import argparse, hashlib, pathlib, re, subprocess, tempfile, os

CORE="RetroOS-v2.0.0"
GUARD="RetroOS-Guard-v2.0.0"
PERMISSION="com.retroos.launcher.permission.GUARD_BRIDGE"
SPECS=((CORE,"com.retroos.launcher",{"android.permission.PACKAGE_USAGE_STATS",PERMISSION}),
       (GUARD,"com.retroos.guard",{PERMISSION}))

def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()

def tool(tools,name):
    for suffix in (".exe",".bat",""):
        p=tools/(name+suffix)
        if p.is_file():return p
    raise SystemExit("Missing Android build tool: "+name)

def capture(*args):
    return subprocess.run([str(x) for x in args],check=True,text=True,capture_output=True).stdout

def execute(*args):
    # Inherit terminal stdin/stdout so apksigner prompts for the password.
    subprocess.run([str(x) for x in args],check=True)

def require(ok,msg):
    if not ok:raise SystemExit(msg)

def audit(aapt,apk,pkg,allowed):
    info=capture(aapt,"dump","badging",apk)
    require(re.search(r"package: name='"+re.escape(pkg)+r"' versionCode='20' versionName='2\.0\.0'",info) is not None,
            "Unexpected package/version: "+str(apk))
    require("application-debuggable" not in info,"Refusing debuggable APK: "+str(apk))
    raw=capture(aapt,"dump","permissions",apk)
    perms=set(re.findall(r"""uses-permission(?:-sdk-\d+)?\s*:\s*name=['"]([^'"]+)['"]""",raw))
    require(perms==allowed,"Unexpected requested permissions: "+repr(perms))

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--inputs",type=pathlib.Path,required=True,help="Extracted UNSIGNED release-inputs artifact")
    p.add_argument("--build-tools",type=pathlib.Path,required=True,help="Android SDK build-tools/35.0.0")
    p.add_argument("--keystore",type=pathlib.Path,required=True,help="Owner's private keystore outside the repo")
    p.add_argument("--alias",default="retroos")
    p.add_argument("--output",type=pathlib.Path,required=True,help="New directory, must not already exist")
    a=p.parse_args()
    inp=a.inputs.resolve(); key=a.keystore.resolve(); dest=a.output.resolve()
    require(key.is_file(),"Keystore missing; create it locally with keytool first.")
    require(not dest.exists(),"Output already exists; refusing overwrite.")
    require(not key.is_relative_to(inp),"Keep private key outside the downloaded artifact.")
    for parent in [key.parent,*key.parents]:
        require(not (parent/".git").exists(),"Keep private signing key outside all Git repositories.")
    expected={}
    for line in (inp/"SHA256SUMS.txt").read_text().splitlines():
        parts=line.split()
        require(len(parts)==2 and re.fullmatch(r"[a-fA-F0-9]{64}",parts[0]),"Invalid input hash list")
        require(parts[1].lstrip("*") not in expected,"Duplicate input hash")
        expected[parts[1].lstrip("*")]=parts[0].lower()
    require(set(expected)=={name+"-unsigned.apk" for name,_,_ in SPECS},"Unexpected input file list")
    commit=(inp/"SOURCE-COMMIT.txt").read_text().strip()
    require(re.fullmatch(r"[a-f0-9]{40}",commit) is not None,"Missing valid source commit")
    aapt=tool(a.build_tools.resolve(),"aapt")
    signer=tool(a.build_tools.resolve(),"apksigner")
    align=tool(a.build_tools.resolve(),"zipalign")
    for name,pkg,allowed in SPECS:
        src=inp/(name+"-unsigned.apk")
        require(digest(src)==expected[src.name],"Input checksum mismatch: "+src.name)
        audit(aapt,src,pkg,allowed)
        # An expected unsigned input must not already verify as signed.
        check=subprocess.run([str(signer),"verify",str(src)],capture_output=True)
        require(check.returncode!=0,"Refusing already signed input: "+src.name)
    dest.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(dir=dest.parent,prefix="retroos-sign-") as tmp:
        work=pathlib.Path(tmp)
        final=work/"verified"; final.mkdir()
        certs=[]
        for name,pkg,allowed in SPECS:
            src=inp/(name+"-unsigned.apk")
            aligned=work/(name+"-aligned.apk")
            signed=final/(name+"-release.apk")
            execute(align,"-P","16","-f","4",src,aligned)
            execute(signer,"sign","--ks",key,"--ks-key-alias",a.alias,"--out",signed,aligned)
            execute(align,"-c","-P","16","4",signed)
            evidence=capture(signer,"verify","--verbose","--print-certs",signed)
            require("Verified using v2 scheme (APK Signature Scheme v2): true" in evidence,
                    "Missing verified v2 signature")
            cert=re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)",evidence)
            require(len(cert)==1 and len(cert[0])==64,"Expected exactly one signer certificate")
            require("CN=Android Debug" not in evidence,"Refusing Android Debug signing certificate")
            certs.append(cert[0].lower())
            audit(aapt,signed,pkg,allowed)
            (final/(name+"-signature.txt")).write_text(evidence,encoding="utf-8")
        require(certs[0]==certs[1],"Core and Guard must have identical signing certificates")
        (final/"SOURCE-COMMIT.txt").write_text(commit+"\n")
        (final/"SIGNER-SHA256.txt").write_text(certs[0]+"\n")
        (final/"SHA256SUMS.txt").write_text("".join(digest(x)+"  "+x.name+"\n" for x in sorted(final.glob("*.apk"))))
        final.rename(dest)
    print("Both non-debug APKs signed and verified:",dest)
    print("Signer SHA-256:",certs[0])
    print("Still a release candidate: test the signed pair on a spare device before daily use.")

if __name__=="__main__":
    main()
