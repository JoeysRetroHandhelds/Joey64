# D1's own count of the rows read and written a report, a log and a day, for the Worker of commit OLD and for this one, and
# the order a rollout takes (migration, new Worker, back to the old one), on wrangler's local database with made-up data.
# sh test/local-reads.sh   (OLD=<commit>, default the one before migrations/0020; WRANGLER=<the wrangler package>)
cd "$(dirname "$0")/.."
OLD=${OLD:-d7cd79fa}
export WRANGLER=${WRANGLER:-C:/GithubProjects/finance/server/node_modules/wrangler} WRANGLER_SEND_METRICS=false
OUT=.wrangler/reads
rm -rf .wrangler/reads
mkdir -p $OUT/old/src
for f in $(git ls-tree --name-only "$OLD" src/); do git show "$OLD:./$f" > $OUT/old/$f; done
git show "$OLD:./schema.sql" > $OUT/old/schema.sql
echo '{ "type": "module" }' > $OUT/old/package.json
# Each on a database of its own, at once.
for s in "old 1" "new 1" "old 10" "new 10" "rollout 1"; do
  n=$(echo $s | tr ' ' '-')
  node test/local-reads.mjs $s > $OUT/$n.txt 2>&1 &
  eval "p_$(echo $n | tr '-' '_')=$!"
done
bad=0
for n in old_1 new_1 old_10 new_10 rollout_1; do eval "wait \$p_$n" || { echo "FAILED: $n"; bad=1; }; done
cat $OUT/*.txt
exit $bad
