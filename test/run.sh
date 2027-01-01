#!/usr/bin/env bash
# test/run.sh <java> <folder of NetLogo 7> <new folder>: the whole test, with the zip that build.sh made
set -uo pipefail
cd "$(dirname "$0")"
java=$1 netlogo=$2 work=$3 python=$(command -v python3 || command -v python) bad=0
mkdir "$work" "$work/user" "$work/classes" "$netlogo/extensions/automatio" || exit 1
echo test-key > "$work/user/automatio-key.txt"
zip=$(echo "$PWD"/../dist/automatio-*.zip)
(cd "$netlogo/extensions/automatio" && jar xf "$zip") || exit 1
cp Parallel.nlogox "$work/"
javac --release 17 -nowarn -cp "$netlogo/lib/app/*" -d "$work/classes" Test.java 2>&1 | grep -v "bad path"
here=$PWD
(cd "$work" && exec "$python" "$here/stand_in.py" > stand_in.log 2>&1) &
server=$!
trap 'kill $server' EXIT
case "$(uname)" in MINGW*|MSYS*) separator=";" ;; *) separator=":" ;; esac
run() {
  "$java" -Dfile.encoding=UTF-8 -Djava.awt.headless=true "-Duser.home=$work/user" "-Dnetlogo.extensions.dir=$netlogo/extensions" "-Dnetlogo.models.dir=$netlogo/models" \
    --add-exports=java.base/java.lang=ALL-UNNAMED --add-exports=java.desktop/sun.awt=ALL-UNNAMED --add-exports=java.desktop/sun.java2d=ALL-UNNAMED \
    -cp "$netlogo/lib/app/netlogo-7.0.4.jar$separator$work/classes" "$@" || bad=1
}
local=-Dautomatio.server=http://127.0.0.1:9000
run $local Test "$netlogo/extensions/automatio/demo/Countries from the Web.nlogox" "$work/demo.png"
run $local org.nlogo.headless.Main --model "$work/Parallel.nlogox" --experiment parallel --threads 4 --table "$work/table.csv"
run Test
(cd "$work" && "$python" "$here/read.py") || bad=1
exit $bad
