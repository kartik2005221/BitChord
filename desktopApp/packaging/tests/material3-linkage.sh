#!/usr/bin/env bash
# Compare the shared player's tooltip call site against the packaged runtime.
set -euo pipefail
app_jars="${1:?Pass the packaged lib/app directory}"
shopt -s nullglob
ui=("$app_jars"/sharedUi-jvm*.jar)
material=("$app_jars"/material3-desktop*.jar)
[[ ${#ui[@]} == 1 && ${#material[@]} == 1 ]]

expected=$(javap -p -c -classpath "${ui[0]}" com.music.bitchord.ui.player.PlayerControlsKt |
    sed -n 's/.*TooltipKt\."\(PlainTooltip-[^"]*\)":\(.*\)/\1 \2/p' | sort -u)
provided=$(javap -s -classpath "${material[0]}" androidx.compose.material3.TooltipKt |
    awk '/void PlainTooltip-/ { name = $5; sub(/\(.*/, "", name); next }
         name && /descriptor:/ { print name, $2; name = "" }')
[[ -n $expected && -n $provided ]]
while IFS= read -r symbol; do
    if ! grep -Fxq -- "$symbol" <<< "$provided"; then
        printf 'Missing player tooltip symbol in %s: %s\n' "${material[0]}" "$symbol" >&2
        exit 1
    fi
done <<< "$expected"
printf 'Player tooltip linkage verified in %s\n' "${material[0]}"
