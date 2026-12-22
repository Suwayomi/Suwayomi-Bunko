#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=devtools/lib.sh
source "$(dirname "$0")/lib.sh"
SERVER=${BUNKO_SERVER:-http://127.0.0.1:4600}
Q=${1:?usage: gql.sh <query> [variables]}
body() { python3 -I -c 'import json, sys; print(json.dumps({"query": sys.argv[1], "variables": json.loads(sys.argv[2])}))' "$@"; }
LOGIN='mutation($u: String!, $p: String!) { login(input: {username: $u, password: $p}) { accessToken } }'
CREDS=$(python3 -I -c 'import json, os; print(json.dumps({"u": os.environ["BUNKO_USER"], "p": os.environ["BUNKO_PASS"]}))')
TOKEN=$(curl -sf "$SERVER/api/graphql" -H 'content-type: application/json' --data-binary "$(body "$LOGIN" "$CREDS")" |
  python3 -I -c 'import json, sys; print(json.load(sys.stdin)["data"]["login"]["accessToken"])')
curl -sf "$SERVER/api/graphql" -H "authorization: Bearer $TOKEN" -H 'content-type: application/json' \
  --data-binary "$(body "$Q" "${2:-$NONE}")"
echo
