#!/bin/bash
# Archived deployment instructions only. No live destination is configured.
printf '%s\n' 'Deployment disabled in the transfer copy.' >&2
exit 78

[ -n "$BASH_VERSION" ] || exec /bin/bash "$0" "$@"
set -Eeuo pipefail
umask 077
export PATH=/usr/local/bin:/usr/bin:/bin
sha=${SSM_Release:?}
pipeline=${SSM_Pipeline:?}
[[ $sha =~ ^[0-9a-f]{40}$ && $pipeline =~ ^[1-9][0-9]{0,15}$ ]]
root=/opt/newstoon/delivery
registry="${NEWSTOON_ECR_REGISTRY:?missing registry}"
export NEWSTOON_PUBLIC_HOST="${NEWSTOON_PUBLIC_HOST:?set an approved target}"
install -d -m 0700 "$root" "$root/backups" "$root/releases"
cd "$root"
exec 9>lock
flock -n 9
oldapi=newstoon-api-example
oldweb=newstoon-web-example-caddy1
prev=0
oldsha=bootstrap
if [[ -f current ]]; then
  read -r prev oldsha oldapi oldweb < current
  [[ $prev =~ ^[1-9][0-9]{0,15}$ && $oldsha =~ ^[0-9a-f]{40}$ ]]
  [[ $oldapi =~ ^[0-9a-f]{12,64}$ && $oldweb =~ ^[0-9a-f]{12,64}$ ]]
fi
((pipeline >= prev))
if ((pipeline == prev)); then [[ $sha == "$oldsha" ]]; fi
check() {
  python3 - <<'PY'
import hashlib, json, os, re, urllib.request, urllib.error
url='https://'+os.environ['NEWSTOON_PUBLIC_HOST']
def get(path,headers=None,status=200):
    try:
        r=urllib.request.urlopen(urllib.request.Request(url+path,headers=headers or {}),timeout=6)
    except urllib.error.HTTPError as ex:
        r=ex
    with r:
        assert r.getcode()==status and r.url==url+path
        return r.read()
assert b'<html' in get('/home').lower()
def listing(path):
    data=json.loads(get(path))
    assert data['items']
    return [data['totalElements'],sorted([{k:v for k,v in i.items() if k!='views'} for i in data['items']],key=lambda i:i['id'])]
news=listing('/api/toons?category=ALL&page=0&size=50')
notes=listing('/api/notices?page=0&size=50')
path=news[1][0]['thumbnailUrl']
assert re.fullmatch(r'/images/toons/[a-zA-Z0-9_-]+/0[1-4]\.jpg',path)
img=get(path)
assert img.startswith(b'\xff\xd8')
for origin,code in [(url,401),('https://invalid.example',403)]:
    get('/api/admin/notices',{'Origin':origin,'X-NewsToon-Admin':'1'},code)
digest=hashlib.sha256(json.dumps([news,notes],sort_keys=True).encode()+img).hexdigest()
print('HTTPS OK articles=%d notices=%d image=OK origin=401/403 signature=%s'%(news[0],notes[0],digest))
PY
}
# Production must keep its approved generation overlay on every release.
settings=/etc/newstoon/application-generation.yml
overlay=/etc/newstoon/generation.yml
uploads=/srv/newstoon/uploads
# Accept only the reviewed v3 -> v4 transition. Never edit the secret YAML.
v3_overlay=053114a14120988370e1fa8fff13a8d8d0def44a9f5b080224a41bdf89ceef83
v4_overlay=33896e65e31af7ba5b5b3db39da22836de65aaf72defa84ecf7c1ad02c3ef484
verify_generation_files() {
  [[ -s $settings && -f $settings && ! -L $settings && $(stat -c %u:%g:%a "$settings") == 0:999:440 ]]
  [[ -f $overlay && ! -L $overlay && $(stat -c %u:%a "$overlay") == 0:600 ]]
  local digest
  digest=$(sha256sum "$overlay")
  [[ ${digest%% *} == "$v4_overlay" || ${digest%% *} == "$v3_overlay" ]]
  local key sub
  for key in GMS_API_KEY POLICY_SERVICE_KEY STORYBOARD_MODEL IMAGE_MODEL STORYBOARD_API_KEY IMAGE_API_KEY CHAT_API_KEY CHAT_MODEL CHAT_BASE_URL; do
    grep -Eq "^NEWSTOON_${key}:[[:space:]]+[^[:space:]]{3,}" "$settings"
  done
  grep -Eq '^NEWSTOON_GMS_MAX_ARTICLES:[[:space:]]+1[[:space:]]*$' "$settings"
  grep -Eq '^NEWSTOON_GMS_MAX_IMAGES:[[:space:]]+4[[:space:]]*$' "$settings"
  [[ -d $uploads && ! -L $uploads && ! -L $uploads/images ]]
  for sub in .staging mock images/toons; do
    [[ -d $uploads/$sub && ! -L $uploads/$sub ]]
    setpriv --reuid=999 --regid=999 --clear-groups test -w "$uploads/$sub"
  done
  [[ $(stat -c %d "$uploads/.staging") == $(stat -c %d "$uploads/images/toons") ]]
}
prepare_overlay() {
  sed 's/^      NEWSTOON_CHAT_ENABLED: "false"$/      NEWSTOON_CHAT_ENABLED: "true"/' "$overlay" > "$rel/generation.yml"
  echo "$v4_overlay  $rel/generation.yml" | sha256sum -c -
}
verify_generation_api() {
  docker exec "$1" sh -ec '
    test "$SPRING_PROFILES_ACTIVE" = postgres
    test "$SPRING_CONFIG_ADDITIONAL_LOCATION" = file:/run/newstoon/application-generation.yml
    test "$NEWSTOON_GMS_ENABLED" = true
    test "$NEWSTOON_CHAT_ENABLED" = "$1"
    test -r /run/newstoon/application-generation.yml
    test ! -w /run/newstoon/application-generation.yml
    test -w /app/uploads/.staging
    test -w /app/uploads/mock
    test -w /app/uploads/images/toons' sh "$2" || return 1
  docker inspect "$1" | python3 -c 'import json,sys
mounts={m["Destination"]:(m["Source"],m["RW"]) for m in json.load(sys.stdin)[0]["Mounts"]}
assert mounts["/run/newstoon/application-generation.yml"] == (sys.argv[1],False)
assert mounts["/app/uploads"] == (sys.argv[2],True)
assert not mounts["/run/secrets/postgres_password"][1]' "$settings" "$uploads" || return 1
  echo "Generation verified: GMS enabled, chat=$2, configuration read-only, uploads writable"
}
verify_chat_mode() {
  # Query the public read-only endpoint without triggering a billable completion.
  python3 - <<'PY' || return 1
import json, os, urllib.request
url='https://'+os.environ['NEWSTOON_PUBLIC_HOST']+'/api/toons'
with urllib.request.urlopen(url+'?category=ALL&page=0&size=1',timeout=6) as r:
    toon=int(json.load(r)['items'][0]['id'])
with urllib.request.urlopen(f'{url}/{toon}/chat/suggestions',timeout=6) as r:
    assert r.status==200 and r.headers.get('X-NewsToon-Chat-Mode')=='GMS'
    assert int(json.load(r)['toonId'])==toon
print('Public chat mode verified: GMS')
PY
}
require_idle_batch() {
  local active
  active=$(docker exec -e PGOPTIONS='-c default_transaction_read_only=on -c statement_timeout=5000' \
    newstoon-postgres psql -w -XAtq -U newstoon -d newstoon -v ON_ERROR_STOP=1 \
    -c "SELECT count(*) FROM batch_job_execution WHERE status IN ('STARTING','STARTED','STOPPING')")
  [[ $active == 0 ]] || { echo 'Batch running; retry deployment when idle' >&2; return 1; }
}
echo 'Checking generation configuration'
verify_generation_files
echo 'Checking live data'
base=$(check)
echo "$base"
if [[ $oldsha == "$sha" ]]; then
  verify_generation_api "$oldapi" true
  verify_chat_mode
  printf '%s %s %s %s\n' "$pipeline" "$sha" "$oldapi" "$oldweb" > next
  mv next current
  echo "Already active $sha"
  exit 0
fi
test -s /etc/newstoon/postgres_password
test -d /srv/newstoon/uploads
test "$(uname -m)" = x86_64
df -Pk . | awk 'NR==2 {exit ($4 < 3145728)}'
export DOCKER_CONFIG
DOCKER_CONFIG=$(mktemp -d /run/newstoon-auth.XXXXXXXX)
dc="$root/compose-2.40.3"
rel="$root/releases/$sha"
install -d -m 0700 "$rel"
compose() { "$dc" -p "nt$sha" -f "$rel/compose.yml" -f "$rel/generation.yml" "$@"; }
healthy() {
  local n actual
  for n in {1..36}; do
    if curl -fsS --max-time 3 -o /dev/null 'http://127.0.0.1:8000/api/toons?category=ALL&page=0&size=1' 2>/dev/null &&
      actual=$(check 2>/dev/null) && [[ $actual == "$base" ]]; then
      echo "$actual"
      return 0
    fi
    sleep 3
  done
  return 1
}
swapped=0
finish() {
  local rc=$?
  trap - EXIT
  set +e
  rm -f "$DOCKER_CONFIG/config.json"
  rmdir "$DOCKER_CONFIG" 2>/dev/null
  if ((swapped)); then
    echo "Rolling back to $oldsha"
    compose down --timeout 12
    docker start "$oldapi" "$oldweb" >/dev/null
    if healthy && verify_generation_api "$oldapi" "$oldchat"; then echo 'Rollback verified'; else echo 'URGENT rollback health failed'; fi
  fi
  exit "$rc"
}
trap finish EXIT
trap 'exit 143' TERM INT
echo 'Verifying Compose'
if [[ ! -x $dc ]]; then
  curl --proto '=https' --proto-redir '=https' -fsSL --max-time 90 --retry 1 -o "$dc.part" \
    https://github.com/docker/compose/releases/download/v2.40.3/docker-compose-linux-x86_64
  echo "dba9d98e1ba5bfe11d88c99b9bd32fc4a0624a30fafe68eea34d61a3e42fd372  $dc.part" | sha256sum -c -
  chmod 0700 "$dc.part"
  mv "$dc.part" "$dc"
fi
echo "dba9d98e1ba5bfe11d88c99b9bd32fc4a0624a30fafe68eea34d61a3e42fd372  $dc" | sha256sum -c -
echo 'Pulling commit images'
# SSM can inherit the shared host management role. Only use the EC2 instance profile.
instance_aws() {
  env -i PATH="$PATH" HOME="$DOCKER_CONFIG" AWS_CONFIG_FILE=/dev/null \
    AWS_SHARED_CREDENTIALS_FILE=/dev/null AWS_PAGER="" AWS_EC2_METADATA_DISABLED=false \
    aws --region ap-southeast-2 "$@"
}
principal=$(instance_aws sts get-caller-identity --query Arn --output text)
[[ $principal == "${NEWSTOON_EXPECTED_PRINCIPAL:?missing principal}" ]]
echo 'EC2 instance role verified'
instance_aws ecr get-login-password | docker login --username AWS --password-stdin "$registry" >/dev/null
for app in backend frontend; do
  image="$registry/newstoon-$app:$sha"
  docker pull -q "$image"
  docker image inspect "$image" | python3 -c 'import json,sys; assert json.load(sys.stdin)[0]["Config"]["Labels"]["org.opencontainers.image.revision"]==sys.argv[1]' "$sha"
done
rm -f "$DOCKER_CONFIG/config.json"
cat > "$rel/compose.yml" <<YAML
x-common: &common
  network_mode: host
  read_only: true
  restart: unless-stopped
  cap_drop: [ALL]
  security_opt: ["no-new-privileges:true"]
  tmpfs: ["/tmp:rw,nosuid,nodev,size=64m,mode=1777"]
  logging:
    driver: json-file
    options: {max-size: "5m", max-file: "2"}
services:
  api:
    <<: *common
    image: $registry/newstoon-backend:$sha
    user: "999:999"
    mem_limit: 320m
    memswap_limit: 320m
    environment:
      SPRING_PROFILES_ACTIVE: postgres
      NEWSTOON_PG_PORT: "5432"
      NEWSTOON_PG_SECRET_DIR: /run/secrets
      NEWSTOON_UPLOAD_ROOT: /app/uploads
      NEWSTOON_GMS_ENABLED: "false"
      NEWSTOON_CHAT_ENABLED: "false"
    volumes:
      - /etc/newstoon/postgres_password:/run/secrets/postgres_password:ro
      - /srv/newstoon/uploads:/app/uploads:ro
  web:
    <<: *common
    image: $registry/newstoon-frontend:$sha
    user: "1000:1000"
    mem_limit: 96m
    memswap_limit: 96m
    environment:
      NEWSTOON_PUBLIC_HOST: $NEWSTOON_PUBLIC_HOST
YAML
prepare_overlay
oldchat=$(docker exec "$oldapi" printenv NEWSTOON_CHAT_ENABLED)
[[ $oldchat == true || $oldchat == false ]]
compose config -q
require_idle_batch
echo 'Preparing PostgreSQL backup'
dump="backups/$pipeline-$sha.dump"
docker exec newstoon-postgres sh -ec 'exec pg_dump -U "$POSTGRES_USER" -d newstoon -Fc' > "$dump.part"
docker exec -i newstoon-postgres pg_restore --list < "$dump.part" >/dev/null
mv "$dump.part" "$dump"
require_idle_batch
echo 'Backup catalog verified; switching web and API'
swapped=1
docker stop -t 18 "$oldweb" "$oldapi" >/dev/null
compose up -d --no-build --pull never
api=$(compose ps -q api)
web=$(compose ps -q web)
[[ $api =~ ^[0-9a-f]{12,64}$ && $web =~ ^[0-9a-f]{12,64}$ ]]
healthy
verify_generation_api "$api" true
verify_chat_mode
if ! cmp -s "$overlay" "$rel/generation.yml"; then
  # Keep the retired container's Compose files untouched for rollback.
  temp_overlay=$(mktemp /etc/newstoon/.generation.XXXXXXXX)
  install -m 0600 "$rel/generation.yml" "$temp_overlay"
  mv -f "$temp_overlay" "$overlay"
fi
printf '%s %s %s %s\n' "$prev" "$oldsha" "$oldapi" "$oldweb" > previous
printf '%s %s %s %s\n' "$pipeline" "$sha" "$api" "$web" > next
mv next current
swapped=0
echo "Active $sha"
docker inspect "$api" "$web" | python3 -c 'import json,sys
for c in json.load(sys.stdin):
 print(c["Name"],c["State"]["Status"],"oom",c["State"]["OOMKilled"],"restarts",c["RestartCount"])' || true
free -m || true
