#!/usr/bin/env bash
# Starts Paper + GrimAC + the GrimTest plugin locally and runs the test scenarios from a real client.
set -euo pipefail
UA="grimtest-mobile-ci (https://github.com/ranveer197tiger/GrimTest-Mobile)"
rm -rf server && mkdir -p server/plugins/GrimTestBridge
PAPER=$(curl -fsSL -A "$UA" https://fill.papermc.io/v3/projects/paper/versions/1.21.11/builds/latest | jq -r '.downloads."server:default".url')
GRIM=$(curl -fsSL -A "$UA" -G https://api.modrinth.com/v2/project/grimac/version \
  --data-urlencode 'game_versions=["1.21.11"]' --data-urlencode 'loaders=["paper"]' |
  jq -r '.[0] | .files[] | select(.primary) | .url')
echo "paper: $PAPER"
echo "grim: $GRIM"
curl -fsSL -A "$UA" -o server/paper.jar "$PAPER"
curl -fsSL -A "$UA" -o server/plugins/GrimAC.jar "$GRIM"
cp paper-plugin/build/libs/*.jar server/plugins/
echo "authorize-everyone: true" > server/plugins/GrimTestBridge/config.yml
echo "eula=true" > server/eula.txt
cat > server/server.properties <<'PROPS'
online-mode=false
level-type=minecraft\:flat
spawn-protection=0
gamemode=survival
difficulty=easy
spawn-monsters=false
enforce-secure-profile=false
generate-structures=false
view-distance=6
server-port=25565
PROPS
touch server/console.txt
( cd server && tail -f console.txt | java -Xmx2G -jar paper.jar nogui > paper.log 2>&1 ) &
trap 'echo stop >> server/console.txt; sleep 10; cp server/paper.log ci/paper.log 2>/dev/null || true' EXIT
for _ in $(seq 1 90); do
  sleep 2
  grep -q 'Done (' server/paper.log 2>/dev/null && break
done
grep -q 'Done (' server/paper.log || { echo "server did not start"; tail -50 server/paper.log; exit 1; }

mkdir -p build/run/serverTest
printf 'pauseOnLostFocus:false\nonboardAccessibility:false\nskipMultiplayerWarning:true\ntutorialStep:none\nmaxFps:60\nrenderDistance:6\n' > build/run/serverTest/options.txt
xvfb-run -a ./gradlew runGrimServerTest --stacktrace
cp build/run/serverTest/config/grimtest/reports/*.txt ci/report.txt 2>/dev/null || true
