#!/bin/sh
# Archived deployment instructions only. No live destination is configured.
printf '%s\n' 'Deployment disabled in the transfer copy.' >&2
exit 78

set -eu
echo newstoon-ready
date -u
free -m
df -Pm / | tail -1
docker --version
docker compose version || echo compose-missing
command -v aws || echo aws-missing
command -v python3 || echo python-missing
command -v pg_dump || true
docker inspect $(docker ps -q) | python3 -c '
import json,sys,re
for v in json.load(sys.stdin):
 c=v["Config"]
 h=v["HostConfig"]
 print(v["Name"],c["User"],h["NetworkMode"],h["Memory"],h["RestartPolicy"]["Name"],h["ReadonlyRootfs"])
 print([(m["Source"],m["Destination"],m["RW"]) for m in v["Mounts"]])
 print([s.split("=",1)[0] for s in c["Env"] if re.match("^(NEWSTOON_|SPRING_|POSTGRES_|PGDATA|PORT|HOST)",s)])
'
for d in /opt/newstoon /srv/newstoon /etc/newstoon; do if [ -d "$d" ]; then echo "dir $d"; fi; done
curl -sSf -o /dev/null http://127.0.0.1:3000/home
curl -sSf -o /dev/null http://127.0.0.1:8000/api/toons
echo newstoon-check-ok
