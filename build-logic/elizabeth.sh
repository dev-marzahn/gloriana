set -eu
pin=build-logic/elizabeth.version
compared_files=$(dirname "$0")/elizabeth.files
source_url=${ELIZABETH_SOURCE:-https://github.com/dev-marzahn/elizabeth-design.git}
case "$#" in
  0) version=$(< "$pin") origin=$pin ;;
  1) version=$1 origin='the argument' ;;
  *) exit 2 ;;
esac
[[ $version =~ ^(v[0-9]+\.[0-9]+\.[0-9]+|[0-9a-f]{40})$ ]] || {
  printf "Elizabeth Design version '%s' from %s is neither v<major>.<minor>.<patch> nor a full commit hash\n" \
    "$version" "$origin" >&2
  exit 2
}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
git init -q --bare "$work/upstream"
git -C "$work/upstream" fetch -q --depth=1 "$source_url" "$version"
staged=$work/staged
upstream_file() {
  git -C "$work/upstream" show "FETCH_HEAD:$1"
}
with_launch_canvases() {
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
  ' - "$1" || {
    printf 'Elizabeth Design %s: no light and dark bg for the launch canvases in %s\n' "$version" "$1" >&2
    return 1
  }
}
targets=()
while read -r source target || [[ -n $source ]]; do
  mkdir -p "$staged/$(dirname "$target")"
  case "$target" in
    */colors.xml) upstream_file "$source" | with_launch_canvases "$target" > "$staged/$target" ;;
    *) upstream_file "$source" > "$staged/$target" ;;
  esac
  targets+=("$target")
done < "$compared_files"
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
