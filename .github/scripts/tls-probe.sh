#!/usr/bin/env bash
# Koje certifikate šalju GitHubovi poslužitelji s kojih aplikacije preuzimaju nadogradnje
# (stari Androidi nemaju sve korijenske certifikate, vidi shared/.../UpdateTls.kt).
set -u
BASE="https://github.com/dfranje/Jukebox/releases/download/jukebox-latest"

echo "== preusmjeravanja"
hosts="github.com"
for f in version.json jukebox-tablet.apk; do
  echo "-- $f"
  locs=$(curl -sSIL -A "Jukebox/1.0 (Android)" -r 0-0 "$BASE/$f" | tr -d '\r' | awk 'tolower($1)=="location:" {print $2}')
  echo "$locs" | sed 's/?.*//'
  for l in $locs; do hosts="$hosts $(echo "$l" | sed -E 's#^https?://([^/]+).*#\1#')"; done
done
hosts="$hosts objects.githubusercontent.com release-assets.githubusercontent.com api.github.com"
hosts=$(echo $hosts | tr ' ' '\n' | awk 'NF && !seen[$0]++')

for h in $hosts; do
  echo
  echo "== $h"
  openssl s_client -servername "$h" -connect "$h:443" -showcerts </dev/null 2>/dev/null \
    | awk '/^ *[0-9]+ s:/ || /^ *i:/ || /NotAfter/'
  openssl s_client -servername "$h" -connect "$h:443" </dev/null 2>/dev/null \
    | grep -E "^(Verification|Protocol|Cipher|Server public key)" | sed 's/^/   /'
done

echo
echo "== SHA-256 korijenskih certifikata na ovom računalu"
for f in USERTrust_ECC_Certification_Authority USERTrust_RSA_Certification_Authority \
  Sectigo_Public_Server_Authentication_Root_E46 Sectigo_Public_Server_Authentication_Root_R46 \
  DigiCert_Global_Root_G2 DigiCert_Global_Root_G3 DigiCert_TLS_ECC_P384_Root_G5 DigiCert_TLS_RSA4096_Root_G5 \
  ISRG_Root_X1 ISRG_Root_X2; do
  printf '%s ' "$f"
  openssl x509 -in "/etc/ssl/certs/$f.pem" -noout -fingerprint -sha256 2>/dev/null | sed 's/.*=//; s/://g' | tr 'A-F' 'a-f' || echo "nema"
done
