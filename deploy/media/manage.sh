#!/usr/bin/env bash
# Archived deployment instructions only. No live destination is configured.
printf '%s\n' 'Deployment disabled in the transfer copy.' >&2
exit 78

# EC2 호스트용. 기존 PostgreSQL 및 프록시 설정은 변경하지 않는다.
set -euo pipefail
cd -- "$(dirname -- "$0")"
kit="$(pwd -P)"
uploads=/srv/newstoon/uploads
password=/etc/newstoon/postgres_password
image=eclipse-temurin:21-jre
name=newstoon-media
port=8191

case "${1:-}" in
  check) sha256sum -c SHA256SUMS; exit ;;
  verify)
    docker run --rm --network host --read-only -v "$kit:/kit:ro" -w /kit node:24-bookworm-slim \
      node scripts/seed.mjs verify --port "$port"
    exit ;;
  seed|start) ;;
  *) echo 'Usage: sudo bash manage.sh check|seed|start|verify' >&2; exit 2 ;;
esac

sha256sum -c SHA256SUMS
test -s "$password" || { echo 'DB credential file missing' >&2; exit 1; }
uid="$(stat -c %u "$password")"
gid="$(stat -c %g "$password")"
if [[ "$uid" == 0 ]]; then
  echo 'Use a non-root service account with read access to the DB credential.' >&2
  exit 1
fi
if [[ ! -e "$uploads" ]]; then
  install -d -m 0750 -o "$uid" -g "$gid" "$uploads"
fi
[[ -d "$uploads" && ! -L "$uploads" ]] || exit 1
common=(--network host --user "$uid:$gid" --cap-drop ALL --security-opt no-new-privileges
  --read-only --tmpfs /tmp:rw,nosuid,nodev,size=64m --memory 400m
  --mount "type=bind,src=$password,dst=/run/secrets/postgres_password,readonly"
  --mount "type=bind,src=$uploads,dst=/app/uploads"
  --mount "type=bind,src=$kit/app.jar,dst=/app/app.jar,readonly"
  -w /app -e NEWSTOON_PG_SECRET_DIR=/run/secrets -e NEWSTOON_UPLOAD_ROOT=/app/uploads)
jvm=(java -Xms32m -Xmx220m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Djava.awt.headless=true)

if [[ "$1" == seed ]]; then
  if docker ps --format '{{.Names}}' | grep -Fxq "$name"; then
    echo 'Stop the media server before seeding.' >&2
    exit 1
  fi
  docker run --rm "${common[@]}" --mount "type=bind,src=$kit,dst=/kit,readonly" \
    "$image" "${jvm[@]}" -Dloader.path=/kit/team-seed.jar -Dloader.main=io.newstoon.feed.TeamSeed \
    -cp /app/app.jar org.springframework.boot.loader.launch.PropertiesLauncher \
    /kit/fixtures/team/manifest.json /kit/NewsToon-Images-11.zip --postgres
else
  docker run -d --name "$name" --restart unless-stopped "${common[@]}" \
    "$image" "${jvm[@]}" -jar /app/app.jar --spring.profiles.active=postgres \
    --server.address=127.0.0.1 --server.port="$port" --newstoon.batch.recover-on-startup=false \
    --spring.sql.init.mode=never --spring.batch.jdbc.initialize-schema=never
fi
