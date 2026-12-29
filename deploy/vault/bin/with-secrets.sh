#!/bin/sh
# Load exactly the explicitly permitted keys. Never source/eval rendered text.
set -eu
umask 077
trap 'rc=$?; if [ "$rc" -ne 0 ]; then printf "WARN secret_load service=%s result=error code=%s\\n" "${RELAY_SECRET_SERVICE:-unknown}" "$rc" >&2; fi' 0
file=/run/relay-secrets/app.b64
[ -s "$file" ] || { echo "Secret sidecar not ready" >&2; exit 78; }
seen=" "
while IFS= read -r line || [ -n "$line" ]; do
  [ -n "$line" ] || continue
  key=${line%%=*}
  encoded=${line#*=}
  [ "$key" != "$line" ] || { echo "Malformed secret template" >&2; exit 78; }
  case "$key" in ""|*[!A-Z0-9_]*|[0-9]*) echo "Invalid secret name" >&2; exit 78;; esac
  case " ${RELAY_SECRET_KEYS:-} " in *" $key "*) ;; *) echo "Unexpected secret key" >&2; exit 78;; esac
  case "$seen" in *" $key "*) echo "Duplicate secret key" >&2; exit 78;; esac
  # Sentinel preserves trailing newlines. NUL bytes are not valid process env values.
  value=$(printf '%s' "$encoded" | base64 -d; test $? -eq 0 || exit 78; printf '.')
  value=${value%.}
  export "$key=$value"
  seen="$seen$key "
done < "$file"
for key in $RELAY_SECRET_KEYS; do
  case "$seen" in *" $key "*) ;; *) echo "Missing required secret key" >&2; exit 78;; esac
done
unset line encoded key value seen file RELAY_SECRET_KEYS
printf 'INFO secret_load service=%s result=success\n' "${RELAY_SECRET_SERVICE:-unknown}" >&2
trap - 0
exec "$@"
