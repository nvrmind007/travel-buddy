#!/usr/bin/env bash
# Cross-checks this working copy against the GitHub repo (origin = nvrmind007/travel-buddy). Read-only: it changes nothing.
# Usage: bash scripts/repo-crosscheck.sh
set -u
cd "$(dirname "$0")/.."
ok=0; bad=0
pass() { echo "PASS  $1"; ok=$((ok+1)); }
fail() { echo "FAIL  $1"; bad=$((bad+1)); }

url=$(git remote get-url origin); case "$url" in *nvrmind007/travel-buddy*) pass "origin is $url";; *) fail "origin is $url (expected nvrmind007/travel-buddy)";; esac
git fetch origin --prune --tags -q 2>/dev/null || fail "cannot reach origin"

# 1 branches: every local branch has the same commit on origin
miss=0
while read -r b sha; do
  r=$(git rev-parse -q --verify "refs/remotes/origin/$b" 2>/dev/null || true)
  [ "$r" = "$sha" ] || { echo "      differs: $b (local ${sha:0:7}, origin ${r:0:7})"; miss=1; }
done < <(git for-each-ref --format='%(refname:short) %(objectname)' refs/heads)
[ $miss = 0 ] && pass "all local branches match origin" || fail "some branches differ (push or pull)"

# 2 tags
diff <(git tag | sort) <(git ls-remote --tags origin | sed 's#.*refs/tags/##;/\^{}$/d' | sort) >/dev/null && pass "tags match origin" || fail "tags differ"

# 3 clean tree
[ -z "$(git status --porcelain)" ] && pass "working tree clean" || fail "uncommitted changes: $(git status --porcelain | wc -l) file(s)"

# 4 no references to the old repo or secrets
n=$(git grep -n "agrilens0-ux" -- . ':!docs/audit/00-BASELINE.md' ':!docs/benchmarking' ':!scripts' | wc -l)
[ "$n" = 0 ] && pass "no stray references to the old repo" || fail "$n reference(s) to the old repo"
git ls-files | grep -qiE "keystore\.properties|\.jks$|local\.properties|\.env$" && fail "a secret-like file is tracked" || pass "no keystore, local.properties or .env tracked"

# 5 version consistency: build file vs latest release tag vs release APK
name=$(grep -m1 'versionName = ' app/build.gradle.kts | sed 's/.*"\(.*\)".*/\1/')
code=$(grep -m1 'versionCode = ' app/build.gradle.kts | sed 's/.*?: *\([0-9]*\).*/\1/')
echo "      build file says $name ($code)"
if command -v gh >/dev/null; then
  tag=$(gh release view --repo nvrmind007/travel-buddy --json tagName --jq .tagName 2>/dev/null || echo none)
  [ "$tag" = "v$name-$code" ] && pass "latest release $tag matches the build file" || fail "latest release is '$tag', build file is v$name-$code (publish a release or bump the version)"
  apk="release/TravelBuddy-$name-FINAL.apk"
  if [ -f "$apk" ]; then
    local_sha=$(sha256sum "$apk" | cut -d' ' -f1)
    rel_sha=$(gh release view "$tag" --repo nvrmind007/travel-buddy --json assets --jq '.assets[0].digest' 2>/dev/null | sed 's/sha256://')
    [ "$local_sha" = "$rel_sha" ] && pass "local APK equals the published release asset (sha256)" || fail "local APK differs from the release asset"
  else echo "      (no local $apk to compare)"; fi
  st=$(gh run list --repo nvrmind007/travel-buddy --branch "$(git branch --show-current)" --workflow "Android build and unit tests" --limit 1 --json status,conclusion,headSha --jq '.[0] | .headSha[0:7]+" "+.status+" "+(.conclusion//"")' 2>/dev/null)
  head7=$(git rev-parse --short=7 HEAD)
  case "$st" in "$head7 completed success") pass "CI green on the current commit ($head7)";; "$head7 "*) fail "CI on the current commit: $st";; *) fail "CI has not run on $head7 yet (last: $st)";; esac
else echo "      (gh not installed: release and CI checks skipped)"; fi

# 6 repo is public so the in-app update check can read releases without a login
if command -v gh >/dev/null; then
  v=$(gh repo view nvrmind007/travel-buddy --json visibility --jq .visibility 2>/dev/null)
  [ "$v" = "PUBLIC" ] && pass "repository is public (update notice can read releases)" || fail "repository visibility is '$v': the update notice needs PUBLIC"
fi
echo; echo "$ok passed, $bad failed"; [ $bad = 0 ]
