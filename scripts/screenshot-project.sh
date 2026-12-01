#!/bin/bash
# The sample project the README's screenshots show, made in screenshot-server.py's
# container as `deploy` (see that file): the shell's prompt, /srv/apps/api with its git
# history, releases and four days of logs. It starts over each time.
#
#   docker exec -i -u deploy shellrs-demo bash < scripts/screenshot-project.sh
set -e

if ! grep -q '# screenshots' ~/.bashrc; then
    cat >> ~/.bashrc <<'EOF'
# screenshots
PS1='\[\e[1;32m\]\u@\h\[\e[0m\]:\[\e[1;34m\]\W\[\e[0m\]\$ '
alias ls='ls --color=auto'
export LESS=-FRX
export LS_COLORS='di=01;34:ln=01;36:ex=01;32:ow=01;34:tw=01;34:*.md=00;33:*.yaml=00;35'
EOF
fi

rm -rf /srv/apps/api
mkdir -p /srv/apps/api
cd /srv/apps/api
mkdir -p src/handlers src/store releases/2.8.0 releases/2.8.1 logs shared/config
cat > README.md <<'EOF'
# api

The public API behind app.example.com: accounts, billing and webhooks.

    docker compose up -d     # run it
    ./deploy.sh check        # what runs, and how it is
EOF
cat > compose.yaml <<'EOF'
services:
  api:
    image: registry.example.com/api:2.8.1
    ports: ["8080:8080"]
    env_file: shared/config/api.env
    depends_on: [redis]
  worker:
    image: registry.example.com/api:2.8.1
    command: ["worker", "--queues", "webhooks,billing"]
  redis:
    image: redis:7.4-alpine
EOF
cat > src/main.go <<'EOF'
package main

func main() { serve(":8080") }
EOF
echo 'package handlers' > src/handlers/health.go
echo 'package handlers' > src/handlers/webhooks.go
echo 'package store' > src/store/postgres.go
echo 'API_REGION=eu-west-1' > shared/config/api.env
head -c 4200000 /dev/urandom > releases/2.8.1/api
head -c 4100000 /dev/urandom > releases/2.8.0/api
ln -sfn releases/2.8.1 current

# A day's log: requests, and the payment webhooks. Before 2.8.1 (out on the 28th at
# 18:03) a 502 from billing fails a delivery; after it, the retry delivers it.
log() {
    awk -v day="$1" -v failed="$2" -v retried="$3" -v release="$4" 'BEGIN {
        srand(day)
        lines = 2000
        split("GET /health/ready 200|GET /v1/accounts/me 200|POST /v1/payments 201|GET /v1/invoices 200|POST /v1/sessions 201|GET /v1/payments/pay_x 200", requests, "|")
        split("payment.succeeded|invoice.paid|payment.refunded", events, "|")
        # The line of the release: the failures spread over the day before it, the retries after.
        at = int(release * lines / 86400)
        for (k = 1; k <= failed; k++) fails[int(k * at / (failed + 1)) + 3] = 1
        for (k = 1; k <= retried; k++) retries[at + int(k * (lines - at) / (retried + 1))] = 1
        for (i = 0; i < lines; i++) {
            t = int(i * 86400 / lines) + int(rand() * 40)
            time = sprintf("%02d:%02d:%02d", int(t / 3600), int(t % 3600 / 60), t % 60)
            event = events[1 + int(rand() * 3)]
            if (i in fails) {
                printf "%s ERROR webhook %s failed: 502 from billing\n", time, event
            } else if (i in retries) {
                printf "%s WARN  webhook %s: 502 from billing, delivered on retry 1\n", time, event
            } else if (i % 9 == 0) {
                printf "%s INFO  webhook %s delivered %dms\n", time, event, 120 + int(rand() * 200)
            } else {
                printf "%s INFO  %s %dms\n", time, requests[1 + int(rand() * 6)], 2 + int(rand() * 90)
            }
        }
    }' > "logs/api-2026-11-$1.log"
}
log 27 17 0 86400
log 28 9 4 65000
log 29 0 6 0
log 30 0 8 0

cat > deploy.sh <<'EOF'
#!/bin/bash
# What runs, and how it is: the release, its config, the disk and the logs.
ok=$'\e[32m✔\e[0m'; warn=$'\e[33m▲\e[0m'; dim=$'\e[2m'; bold=$'\e[1m'; cyan=$'\e[36m'; off=$'\e[0m'
release=$(basename "$(readlink current)")
echo "${bold}api${off} ${dim}·${off} release ${cyan}${release}${off}"
echo "$ok current      → releases/${release} ${dim}($(du -sh "releases/${release}" | cut -f1))${off}"
echo "$ok config       $(wc -l < shared/config/api.env) setting(s) in shared/config/api.env"
echo "$ok compose      $(grep -c 'image:' compose.yaml) services: $(grep -oE '^  [a-z]+' compose.yaml | xargs | tr ' ' ',')"
used=$(df -P / | awk 'NR==2 {print $5}')
echo "$ok disk         ${used} of / used"
size=$(du -sh logs | cut -f1)
echo "$warn logs        ${size} in logs/ ${dim}(rotate after 7 days)${off}"
echo "$ok releases     $(ls releases | wc -l) kept, rollback to $(ls releases | sort -V | tail -n 2 | head -n 1)"
EOF
chmod +x deploy.sh

git init -q -b main
git config user.name "Deploy Bot"
git config user.email deploy@example.com
printf 'releases/\nlogs/\nshared/\ncurrent\n' > .gitignore
commit() { GIT_AUTHOR_DATE="$1" GIT_COMMITTER_DATE="$1" git commit -q -m "$2"; }
git add README.md .gitignore && commit "2026-11-03T10:12:00" "Start the api"
git add src/main.go && commit "2026-11-10T16:40:00" "Serve on :8080"
git add src/handlers/health.go && commit "2026-11-18T11:05:00" "Add /health/ready for the load balancer"
git add src/store && commit "2026-11-21T09:30:00" "Keep accounts in Postgres"
git tag v2.8.0
git add src/handlers/webhooks.go && commit "2026-11-26T14:22:00" "Retry the payment webhook twice"
git add compose.yaml deploy.sh && commit "2026-11-28T18:03:00" "Add the deploy.sh check"
git tag v2.8.1
git log --oneline -1
