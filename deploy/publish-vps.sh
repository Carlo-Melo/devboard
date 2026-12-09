#!/usr/bin/env bash
set -euo pipefail
umask 077
cd /opt/devboard

environment_file=deploy/.env.vps
compose=(docker compose --env-file "$environment_file" -f compose.yaml -f compose.vps.yaml)
domain=app.devboardapp.tech
previous=$(sed -n 's/^DEVBOARD_VERSION=//p' "$environment_file")
[[ "$previous" =~ ^[0-9a-f]{7,40}$ ]]
health_url="https://$domain/api/health"

if [[ ${1-} == status ]]; then
    printf 'Versão configurada: %s\n' "$previous"
    curl -fsS --max-time 10 --resolve "$domain:443:127.0.0.1" "$health_url"
    exit
fi

request=${1-}
if [[ ! "$request" =~ ^publish\ ([0-9a-f]{40})\ ([0-9a-f]{64})$ ]]; then
    echo 'Comando de deploy inválido.' >&2
    exit 2
fi
version=${BASH_REMATCH[1]}
expected_checksum=${BASH_REMATCH[2]}
unset DEVBOARD_VERSION COMPOSE_PROJECT_NAME

exec 9>/run/lock/devboard-deploy.lock
flock -n 9
install -d -m 700 /opt/devboard/backups
package=$(mktemp /opt/devboard/.release.XXXXXXXX)
candidate=$(mktemp /opt/devboard/deploy/.env.deploy.XXXXXXXX)
backup="/opt/devboard/backups/predeploy-$previous-$version.dump"
echo 'Recebendo as imagens da revisão.'
stop_on_failure=false
cleanup() {
    if "$stop_on_failure"; then
        "${compose[@]}" stop web >&2 || true
        printf 'A publicação falhou. Backup pré-deploy em %s\n' "$backup" >&2
    fi
    rm -f -- "$package" "$candidate" "$backup.part"
}
trap cleanup EXIT

head -c 629145601 > "$package"
(( $(stat -c %s "$package") <= 629145600 ))
checksum=$(sha256sum "$package")
[[ "${checksum%% *}" == "$expected_checksum" ]]
docker image load --input "$package"
for service in web api; do
    [[ $(docker image inspect --format '{{.Os}}/{{.Architecture}}' "devboard-$service:$version") == linux/amd64 ]]
done

if [[ "$version" == "$previous" ]]; then
    curl -fsS --max-time 10 --resolve "$domain:443:127.0.0.1" "$health_url"
    exit
fi
sed "s/^DEVBOARD_VERSION=.*/DEVBOARD_VERSION=$version/" "$environment_file" > "$candidate"

# Feche o acesso externo antes do dump e do início das migrações.
"${compose[@]}" stop --timeout 30 web api
if [[ ! -s "$backup" ]]; then
    if ! "${compose[@]}" exec -T db pg_dump -U devboard -d devboard -Fc > "$backup.part" ||
       ! test -s "$backup.part"; then
        "${compose[@]}" up -d --no-build --wait --wait-timeout 120
        echo 'Não foi possível gerar o backup pré-deploy.' >&2
        exit 3
    fi
    mv -- "$backup.part" "$backup"
fi

stop_on_failure=true
export DEVBOARD_VERSION="$version"
"${compose[@]}" up -d --no-build --no-deps --wait --wait-timeout 120 api
"${compose[@]}" up -d --no-build --no-deps --wait --wait-timeout 60 web
curl -fsS --retry 6 --retry-all-errors --retry-delay 2 --max-time 10 \
    --resolve "$domain:443:127.0.0.1" "$health_url"
mv -T -- "$candidate" "$environment_file"
stop_on_failure=false
printf '\nVersão %s publicada. Versão anterior %s.\n' "$version" "$previous"
