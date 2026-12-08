#!/usr/bin/env bash
# Uses approved, app-scoped CI credentials. Never writes signing material to outputs.
set -euo pipefail
cd "$(dirname "$0")/.."
keychain initialize
app-store-connect fetch-signing-files com.presentsoft.shogi3minutes \
  --platform IOS --type IOS_APP_STORE --strict-match-identifier \
  --certificate-key '@env:CERTIFICATE_PRIVATE_KEY' --create
keychain add-certificates
xcode-project use-profiles --project BeniShogi.xcodeproj
xcode-project build-ipa --project BeniShogi.xcodeproj --scheme BeniShogi \
  --config Release --archive-directory build/AppStoreArchive \
  --ipa-directory build/AppStoreIPA --disable-xcpretty \
  --archive-xcargs 'CODE_SIGNING_ALLOWED=YES'
ipa=$(find build/AppStoreIPA -name '*.ipa' -print -quit)
test -n "$ipa"
# Upload, wait for Apple's processing, then submit 1.20.0 for App Store review. The owner chose release right
# after approval for 1.20.0 (December 8); the notes go to the primary (Japanese) localization.
app-store-connect publish --path "$ipa" --enable-package-validation \
  --app-store --platform IOS --version-string 1.20.0 --release-type AFTER_APPROVAL \
  --max-find-build-wait 20 --max-build-processing-wait 45 \
  --whats-new "$(cat scripts/whats_new_1.20.0.txt)"
cp "$ipa" outputs/AI-Shogi-Kento-AppStore-1.20.0-29.ipa
