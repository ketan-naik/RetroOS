# RetroOS V2.0 — private production signing and release checklist

Status: release candidate, not a published production release. GitHub builds unsigned non-debug release variants only after the Android acceptance and advanced emulator job passes. The separate Build RetroOS APK workflow must also be green for the **same source commit**. Use the source commit and hashes in the unsigned artifact to confirm provenance; hashes are integrity checks, not independent proof of authenticity.

## Owner-controlled signing (Windows, Python 3.11+)

Install JDK 17 and Android SDK build-tools 35.0.0. Keep the keystore outside Git repositories, in a private directory (e.g. C:\RetroOS-Keys). Do not upload it, paste passwords in chat, put them in command arguments, or store them in CI. Use a strong unique password and keep an encrypted offline backup of the key. Loss of the key prevents ordinary upgrades.

In PowerShell, create the directory if needed and generate a key **once** (only if you do not already have your permanent RetroOS release key):

```powershell
New-Item -ItemType Directory -Force C:\RetroOS-Keys
keytool -genkeypair -v -keystore C:\RetroOS-Keys\retroos-release.p12 -storetype PKCS12 -alias retroos -keyalg RSA -keysize 3072 -validity 10000
```

The command prompts for password and certificate details. Use the same key and alias for Core and Guard, including future updates. Never reuse a public/debug key. Do not regenerate for each release.

Download and extract the **RetroOS-v2.0.0-UNSIGNED-release-inputs** artifact from a successful gated workflow; do not confuse it with the debug bundle. Compare SOURCE-COMMIT.txt to the passing workflows. Inspect the script before running. Example (adjust SDK location and extracted folder):

```powershell
$inputs = 'C:\RetroOS\release-inputs'
$sdk = "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0"
python "$inputs\sign_release.py" --inputs $inputs --build-tools $sdk --keystore C:\RetroOS-Keys\retroos-release.p12 --alias retroos --output C:\RetroOS\signed-v2.0.0
```

The script prompts through apksigner; checks exact packages, version, SHA-256, permission allowlists, absence of debuggable flag, alignment and signatures; refuses debug certificates and mismatched Core/Guard signers. Output is created only after both pass. Keep signed APKs and signer fingerprint; never publish private key. Verify the printed certificate fingerprint against your own keytool certificate.

## Final release gates

- Passing same-commit build and regression workflow plus complete acceptance/stress workflow.
- Unsigned release lint and permission audit; owner signing with matching certificate and post-signing checks.
- Signed non-debug APK installation and actual security smoke tests on a spare Android device, then Samsung-specific validation. CI debug tests do not certify signed release behavior.
- Test Samsung banking and both WhatsApp profiles with Core alone, then with optional Guard; verify stock launcher/keyboard recovery and emergency/dialer access without placing an emergency call. Guard remains removable; force-stop, disabling accessibility, OS variations and missed window events can defeat enforcement.
- Check memory, CPU, UI smoothness, idle/active battery and thermal behavior on the physical phone. Emulator snapshots are diagnostics, not real-world benchmarks.
- Review full-duration commitment limits (mock coverage only for 24-hour delay and full allowance), local data handling, backup requirements and known limitations before daily-use approval. App-level encrypted backup is not implemented.
- Existing debug install cannot normally update to a different signing certificate. Removing it deletes local data. On a test device, revert to stock launcher/keyboard and disable Guard before uninstalling both debug APKs; only then install signed Core and matching Guard. Do not erase an existing install without reviewing data loss.

No GitHub release is published automatically. Do not treat unsigned inputs or debug APKs as production releases. Only the owner controls final approval, private key and distribution.
