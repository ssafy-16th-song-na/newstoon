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
echo 'Checking live data'
base=$(check)
echo "$base"
if [[ $oldsha == "$sha" ]]; then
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
compose() { "$dc" -p "nt$sha" -f "$rel/compose.yml" "$@"; }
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
    if healthy; then echo 'Rollback verified'; else echo 'URGENT rollback health failed'; fi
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
compose config -q
echo 'Preparing PostgreSQL backup'
dump="backups/$pipeline-$sha.dump"
docker exec newstoon-postgres sh -ec 'exec pg_dump -U "$POSTGRES_USER" -d newstoon -Fc' > "$dump.part"
docker exec -i newstoon-postgres pg_restore --list < "$dump.part" >/dev/null
mv "$dump.part" "$dump"
echo 'Backup catalog verified; switching web and API'
swapped=1
docker stop -t 18 "$oldweb" "$oldapi" >/dev/null
compose up -d --no-build --pull never
api=$(compose ps -q api)
web=$(compose ps -q web)
[[ $api =~ ^[0-9a-f]{12,64}$ && $web =~ ^[0-9a-f]{12,64}$ ]]
healthy
printf '%s %s %s %s\n' "$prev" "$oldsha" "$oldapi" "$oldweb" > previous
printf '%s %s %s %s\n' "$pipeline" "$sha" "$api" "$web" > next
mv next current
swapped=0
echo "Active $sha"
docker inspect "$api" "$web" | python3 -c 'import json,sys
for c in json.load(sys.stdin):
 print(c["Name"],c["State"]["Status"],"oom",c["State"]["OOMKilled"],"restarts",c["RestartCount"])' || true
free -m || true
