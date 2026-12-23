#!/usr/bin/env bash
# Creates the key that signs the Android TV app, and gives it to the release
# workflow through the secrets of the GitHub repository. Run it once, in a
# terminal: Android refuses an update signed with another key.
set -euo pipefail

KEY="${1:-$HOME/fs11-release.jks}"
STUDIO="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool"
KEYTOOL="$STUDIO"
[ -x "$KEYTOOL" ] || KEYTOOL=keytool

cd "$(dirname "$0")/.."
gh auth status > /dev/null # stops here if gh is not signed in

if [ -e "$KEY" ]; then
  echo "Using the key already in $KEY"
  read -rsp "Its password: " KEY_PASSWORD && echo
  export KEY_PASSWORD
  "$KEYTOOL" -list -keystore "$KEY" -alias fs11 -storepass:env KEY_PASSWORD > /dev/null ||
    { echo "This password does not open it." >&2; exit 1; }
else
  if gh secret list | grep -q "^ANDROID_KEYSTORE[[:space:]]"; then
    echo "The repository already has a key, but it is not in $KEY." >&2
    echo "Give the path of your copy: $0 path/to/fs11-release.jks" >&2
    exit 1
  fi
  read -rsp "Choose a password for the key (6 characters or more): " KEY_PASSWORD && echo
  read -rsp "Again: " AGAIN && echo
  [ "$KEY_PASSWORD" = "$AGAIN" ] || { echo "The passwords are different." >&2; exit 1; }
  [ "${#KEY_PASSWORD}" -ge 6 ] || { echo "The password is too short." >&2; exit 1; }
  export KEY_PASSWORD
  (umask 077 && "$KEYTOOL" -genkeypair -keystore "$KEY" -storetype PKCS12 -alias fs11 \
    -keyalg RSA -keysize 4096 -validity 20000 -dname "CN=FS11 Stream" -storepass:env KEY_PASSWORD)
fi

base64 < "$KEY" | gh secret set ANDROID_KEYSTORE
printf %s "$KEY_PASSWORD" | gh secret set ANDROID_KEYSTORE_PASSWORD

echo
echo "Done. Now keep a copy of $KEY and its password somewhere safe:"
echo "GitHub cannot give them back, and without them the app cannot be updated."
