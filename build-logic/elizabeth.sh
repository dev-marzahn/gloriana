set -eu
pin=build-logic/elizabeth.version
source_url=${ELIZABETH_SOURCE:-https://github.com/dev-marzahn/elizabeth-design.git}
case "$#" in
  0) read -r version < "$pin" ;;
  1) version=$1 ;;
  *) exit 2 ;;
esac
[[ $version =~ ^(v[0-9]+\.[0-9]+\.[0-9]+|[0-9a-f]{40})$ ]] || exit 2
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
git init -q --bare "$work/upstream"
git -C "$work/upstream" fetch -q --depth=1 "$source_url" "$version"
staged=$work/staged
targets=()
stage() {
  mkdir -p "$staged/$(dirname "$2")"
  git -C "$work/upstream" show "FETCH_HEAD:$1" > "$staged/$2"
  targets+=("$2")
}
tokens=sharedUI/src/commonMain/kotlin/dev/marzahn/gloriana/ui/theme/ElizabethTokens.kt
resources=sharedUI/src/commonMain/composeResources
colors=androidApp/src/main/res/values/colors.xml
stage dist/ElizabethTokens.kt "$tokens"
for face in inter/compose/inter_{regular,medium,semibold}.ttf \
  literata/compose/literata_{regular,italic,bold,bold_italic}.ttf jetbrains-mono/compose/jetbrains_mono_regular.ttf; do
  stage "fonts/$face" "$resources/font/${face##*/}"
done
stage fonts/inter/OFL.txt "$resources/files/licenses/Inter-LICENSE.txt"
stage fonts/literata/OFL.txt "$resources/files/licenses/Literata-OFL.txt"
stage fonts/jetbrains-mono/OFL.txt "$resources/files/licenses/JetBrainsMono-OFL.txt"
mkdir -p "$staged/$(dirname "$colors")"
awk '
  NR == FNR {
    if ($2 == "ElizabethLight:") mode = "light"
    if ($2 == "ElizabethDark:") mode = "dark"
    if ($1 == "bg" && $3 ~ /^Color\(0xFF[0-9A-F]{6}\),$/) canvas[mode] = substr($3, 11, 6)
    next
  }
  /name="canvas_light"/ { replaced += sub(/#[0-9A-F]+/, "#" canvas["light"]) }
  /name="canvas_dark"/ { replaced += sub(/#[0-9A-F]+/, "#" canvas["dark"]) }
  { print }
  END { if (!canvas["light"] || !canvas["dark"] || replaced != 2) exit 1 }
' "$staged/$tokens" "$colors" > "$staged/$colors" || {
  printf 'Elizabeth Design %s: no light and dark bg for the launch canvases in %s\n' "$version" "$colors" >&2
  exit 1
}
targets+=("$colors")
if [[ $# == 0 ]]; then
  for target in "${targets[@]}"; do
    diff -u "$staged/$target" "$target" || {
      printf 'Elizabeth Design %s: %s differs from the pinned upstream\n' "$version" "$target" >&2
      exit 1
    }
  done
else
  for target in "${targets[@]}"; do
    cp "$staged/$target" "$target"
  done
  printf '%s\n' "$version" > "$pin"
fi
