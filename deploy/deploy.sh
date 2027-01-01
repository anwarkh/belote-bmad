#!/bin/sh
# Deploys the committed revision (HEAD) to the production server, from the author's machine (Linux or Git Bash).
#
#   deploy/deploy.sh
#
# Settings, from the environment or from deploy/private/deploy.conf (ignored by git; the environment wins):
#   DEPLOY_SSH_TARGET  SSH destination, as given to ssh.
#   DEPLOY_DIR         absolute folder on the server. It must already hold belote.env, created once by hand.
#
# On the server, inside DEPLOY_DIR:
#   belote.env   ADMIN_SECRET and PUBLIC_HOST. Outside the source tree, so never in the build context.
#   app/         live source tree.
#   app.new/     staging tree: uploaded and built before it replaces app/.
#   app.old/     previous tree, only while the swap is in progress.
#
# No value from belote.env is ever printed.
set -eu

UP_TIMEOUT_S=180    # containers healthy
HTTPS_TIMEOUT_S=180 # first certificate included
HTTPS_RETRY_S=5

say() { printf '==> %s\n' "$*"; }
warn() { printf 'WARNING: %s\n' "$*" >&2; }
die() {
	printf 'ERROR: %s\n' "$*" >&2
	exit 1
}

# --- Settings ------------------------------------------------------------------------------------------

cd "$(dirname "$0")/.."

env_target=${DEPLOY_SSH_TARGET:-}
env_dir=${DEPLOY_DIR:-}
if [ -f deploy/private/deploy.conf ]; then
	. ./deploy/private/deploy.conf
fi
target=${env_target:-${DEPLOY_SSH_TARGET:-}}
dir=${env_dir:-${DEPLOY_DIR:-}}

[ -n "$target" ] || die "DEPLOY_SSH_TARGET is not set: nothing deployed."
case $target in
-* | *[!A-Za-z0-9._@:/%-]*) die "DEPLOY_SSH_TARGET is not a valid SSH destination: nothing deployed." ;;
esac

# The folder goes into remote commands, some of which delete: accept only a plain absolute path.
while [ "$dir" != "${dir%/}" ]; do dir=${dir%/}; done
[ -n "$dir" ] || die "DEPLOY_DIR is not set, or is /: nothing deployed."
case $dir in
[!/]* | *[!A-Za-z0-9._/-]* | *//* | */./* | */. | */../* | */..)
	die "DEPLOY_DIR must be a plain absolute path (letters, digits, . _ - /): nothing deployed."
	;;
esac

for tool in git ssh curl; do
	command -v "$tool" >/dev/null 2>&1 || die "$tool is not installed: nothing deployed."
done

# --- Remote commands -----------------------------------------------------------------------------------

# Every remote command starts with this. A variable set in the server's shell would win over the env file.
prelude="set -eu
unset ADMIN_SECRET PUBLIC_HOST COMPOSE_PROJECT_NAME
cd '$dir' || { echo 'ERROR: the remote folder DEPLOY_DIR does not exist.' >&2; exit 1; }
compose() { tree=\$1; shift; docker compose --env-file belote.env -f \"\$tree/deploy/compose.yaml\" \"\$@\"; }
"

# MSYS_NO_PATHCONV: Git Bash must not rewrite the remote paths, should ssh be the Windows one.
ssh_run() {
	MSYS_NO_PATHCONV=1 ssh -o BatchMode=yes -o ConnectTimeout=15 \
		-o ServerAliveInterval=15 -o ServerAliveCountMax=4 "$@"
}

# remote COMMANDS: runs them in DEPLOY_DIR, without input.
remote() { ssh_run -n "$target" "$prelude$1"; }

# --- Revision ------------------------------------------------------------------------------------------

commit=$(git rev-parse --verify HEAD)
short=$(git rev-parse --short HEAD)
if [ -n "$(git status --porcelain)" ]; then
	warn "the working tree has uncommitted changes: they are NOT deployed, only commit $short is."
fi

# --- 1. Server configuration ---------------------------------------------------------------------------

say "Checking the server's configuration"
# The only output is PUBLIC_HOST, captured for the final check and never shown.
# shellcheck disable=SC2016 # expanded on the server
host=$(remote '
fail() { echo "ERROR: $1" >&2; exit 1; }
# Quotes around a value are dropped: compose drops them too.
value() {
	sed -n "s/^$1=//p" belote.env | tail -n 1 | tr -d "\r\"\047" |
		sed -e "s/^[[:space:]]*//" -e "s/[[:space:]]*\$//"
}
[ -f belote.env ] || fail "belote.env is missing in the remote folder."
[ -r belote.env ] || fail "belote.env is not readable by the SSH user."
case $(value ADMIN_SECRET) in
"" | "#"*) fail "ADMIN_SECRET is missing or empty in belote.env." ;;
esac
# Compose would expand it: the app would get another secret, and a warning would show a part of this one.
if grep -q "^ADMIN_SECRET=.*[\$]" belote.env; then
	fail "ADMIN_SECRET in belote.env must not contain a dollar sign."
fi
host=$(value PUBLIC_HOST)
case $host in
"") fail "PUBLIC_HOST is missing or empty in belote.env." ;;
[Ll][Oo][Cc][Aa][Ll][Hh][Oo][Ss][Tt]) fail "PUBLIC_HOST is localhost in belote.env." ;;
[!A-Za-z0-9]* | *[!A-Za-z0-9.-]*) fail "PUBLIC_HOST in belote.env must be a bare host name." ;;
esac
printf "%s\n" "$host"
') || die "the server's configuration could not be validated: nothing deployed."
case $host in
"" | *[!A-Za-z0-9.-]*) die "unexpected output from the server's shell while reading its configuration: nothing deployed." ;;
esac

# --- 2. Upload to the staging tree ---------------------------------------------------------------------

say "Uploading commit $short"
archive=$(mktemp)
trap 'rm -f "$archive"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
# Written to a file first, so that a failing git archive cannot pass for a complete upload.
# autocrlf off: git archive would otherwise convert text files to CRLF on Windows.
git -c core.autocrlf=false archive --format=tar "$commit" >"$archive"
ssh_run "$target" "$prelude
rm -rf app.new
mkdir app.new
tar -xf - -C app.new" <"$archive" ||
	die "the upload failed: the live source tree and the running site are untouched."

# --- 3. Build ------------------------------------------------------------------------------------------

say "Building the image on the server (tests run inside the build)"
remote 'compose app.new build' ||
	die "the build failed: the live source tree and the running site are untouched."

# --- 4. Swap and start ---------------------------------------------------------------------------------

say "Swapping the source tree"
remote '
# app.old without app: a previous swap was cut in the middle.
if [ ! -d app ] && [ -d app.old ]; then mv app.old app; fi
rm -rf app.old
if [ -d app ]; then mv app app.old; fi
if ! mv app.new app; then
	if [ -d app.old ]; then mv app.old app; fi
	exit 1
fi
rm -rf app.old
' || die "the source tree could not be swapped: the running site is untouched."

say "Starting the stack"
# --force-recreate: the Caddyfile is a bind mount, a running caddy would keep the one of the old tree.
if ! remote "compose app up -d --no-build --force-recreate --wait --wait-timeout $UP_TIMEOUT_S"; then
	remote 'compose app ps --all' || true
	die "the stack did not become healthy: commit $short is NOT deployed correctly."
fi

# --- 5. End-to-end check -------------------------------------------------------------------------------

say "Checking /health over HTTPS, from this machine"
deadline=$(($(date +%s) + HTTPS_TIMEOUT_S))
while :; do
	curl_exit=0
	# --ssl-revoke-best-effort: on Windows, an unreachable revocation list is not a broken certificate.
	answer=$(curl --silent --write-out ' %{http_code}' --max-time 10 \
		--ssl-revoke-best-effort "https://$host/health") || curl_exit=$?
	status=${answer##* }
	if [ "$curl_exit" -eq 0 ] && [ "$status" = 200 ]; then break; fi
	if [ "$(date +%s)" -ge "$deadline" ]; then
		remote 'compose app logs --tail 50 caddy' 2>&1 | sed "s/$host/PUBLIC_HOST/g" || true
		die "https://PUBLIC_HOST/health does not answer 200 (HTTP status $status, curl exit code $curl_exit): deploy failed."
	fi
	sleep "$HTTPS_RETRY_S"
done

# --- 6. Clean up and report ----------------------------------------------------------------------------

say "Removing dangling images; free disk space on the server:"
remote 'docker image prune -f; df -h .' || warn "the clean-up failed; the site itself is up."

say "Deployed commit $commit"
