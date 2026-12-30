# Release signing

Starting with 0.11.0-beta, the existing beta application ID
`org.dotcraft.launcher.zalith.debug` is signed by the permanent **Prism Mobile
Release** key (RSA 3072).

Certificate SHA-256:

`d8b4cb00066d4f0d1fb6fb8eaba100f020cb9dbe192828cfa969e9cf8539b0a1`

Installing 0.11.0-beta over a build signed with the preceding certificate
requires a one-time uninstall after exporting instances/worlds/settings. All
subsequent releases must retain this new signer and monotonically increase
the version code. Do not generate another key merely because a local build
workspace was reset.

## Protected signing material

The repository owner controls a GitHub Actions environment named
`prism-release-signing` with deployment restricted to the `main` branch.
It contains encrypted secrets `PRISM_RELEASE_KEYSTORE_BASE64` and
`PRISM_RELEASE_KEYSTORE_PASSWORD`. Alias: `prismmobile`; store type: PKCS12.
Private key/password values are never stored in git or printed in logs.

For subsequent release automation, use a workflow dispatched manually from
`main` with a job scoped to that environment. Require the exact successful
Android CI run and commit as inputs; download only its
`development-arm64` artifact. Do not sign arbitrary pull-request artifacts
or use `pull_request_target` to access these secrets. Use current trusted
Android SDK build tools.

Example signing step **inside the restricted job**, once the validated APK
has been downloaded and `PRISM_INPUT_APK` and `PRISM_OUTPUT_APK` set by the
workflow (the workflow itself must be manually reviewed and authorized):

```yaml
- name: Sign validated APK
  env:
    KEYSTORE_B64: ${{ secrets.PRISM_RELEASE_KEYSTORE_BASE64 }}
    KEYSTORE_PASSWORD: ${{ secrets.PRISM_RELEASE_KEYSTORE_PASSWORD }}
  run: |
    set -euo pipefail
    umask 077
    signer_dir="$(mktemp -d)"
    trap 'rm -rf "$signer_dir"' EXIT
    printf '%s' "$KEYSTORE_B64" | base64 --decode > "$signer_dir/release.p12"
    printf '%s\n' "$KEYSTORE_PASSWORD" > "$signer_dir/store-password"
    cp "$signer_dir/store-password" "$signer_dir/key-password"
    unset KEYSTORE_B64 KEYSTORE_PASSWORD
    sdk="$ANDROID_HOME/build-tools/34.0.0"
    "$sdk/apksigner" sign --ks "$signer_dir/release.p12" --ks-type PKCS12 \
      --ks-key-alias prismmobile --ks-pass "file:$signer_dir/store-password" \
      --key-pass "file:$signer_dir/key-password" --out "$PRISM_OUTPUT_APK" "$PRISM_INPUT_APK"
    "$sdk/apksigner" verify --print-certs "$PRISM_OUTPUT_APK" \
      | grep -Fx 'Signer #1 certificate SHA-256 digest: d8b4cb00066d4f0d1fb6fb8eaba100f020cb9dbe192828cfa969e9cf8539b0a1'
    "$sdk/zipalign" -c -p 4 "$PRISM_OUTPUT_APK"
    python3 tools/verify-full-apk.py "$PRISM_OUTPUT_APK"
```

Handoff: compare the signed APK's non-signature ZIP contents with the exact
CI-tested input, verify package/version/architecture, compute the SHA-256
checksum, and publish the verified APK only. Update the release manifest only
after the GitHub asset is confirmed. Never upload keystores or password files
as artifacts. The CI development key is **not** the release key.

0.11.0-beta source commit: dbe8d82f5d118a534683b085d008adb66209423e  
CI run: https://github.com/evqxywork-stack/PrismMobile/actions/runs/52751477749
