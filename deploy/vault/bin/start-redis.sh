#!/bin/sh
set -eu
umask 077
conf=/tmp/relay-redis.conf
# Redis lab credentials are generated URL-safe random strings. Refuse config injection.
safe() { case "$1" in ""|*[!A-Za-z0-9_-]*) echo "Unsupported Redis credential format" >&2; exit 78;; esac; }
case "${1:-}" in
security)
  safe "$AUTH_REDIS_PASSWORD"; safe "$IDENTITY_REDIS_PASSWORD"; safe "$FILES_REDIS_PASSWORD"; safe "$HEALTH_REDIS_PASSWORD"
  cat > "$conf" <<EOF
bind 0.0.0.0
port 6379
protected-mode yes
dir /data
appendonly yes
appendfsync always
maxmemory-policy noeviction
notify-keyspace-events Ex
user default off
user auth on >$AUTH_REDIS_PASSWORD %RW~auth:session:* -@all +get +set +del +exists +ping +hello +select +quit +echo +client|setinfo +client|setname +client|getname +client|id
user identity on >$IDENTITY_REDIS_PASSWORD %RW~identity:account:* %R~auth:session:* -@all +get +mget +set +ping +hello +select +quit +echo +client|setinfo +client|setname +client|getname +client|id
user filesync on >$FILES_REDIS_PASSWORD %R~identity:account:* %R~auth:session:* %RW~file-upload:timeout:* &__keyevent@*__:expired -@all +get +mget +set +del +exists +ping +hello +select +quit +echo +client|setinfo +client|setname +client|getname +client|id +psubscribe +punsubscribe
user health on >$HEALTH_REDIS_PASSWORD -@all +ping
EOF
 ;;
rate)
  safe "$REDIS_PASSWORD"
  cat > "$conf" <<EOF
bind 0.0.0.0
port 6379
protected-mode yes
save ""
appendonly no
maxmemory-policy noeviction
requirepass $REDIS_PASSWORD
EOF
 ;;
*) echo "Invalid Redis mode" >&2; exit 78;;
esac
chown redis:redis "$conf"
chmod 600 "$conf"
unset AUTH_REDIS_PASSWORD IDENTITY_REDIS_PASSWORD FILES_REDIS_PASSWORD HEALTH_REDIS_PASSWORD REDIS_PASSWORD
exec /usr/local/bin/docker-entrypoint.sh redis-server "$conf"
