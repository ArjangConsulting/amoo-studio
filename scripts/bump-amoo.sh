#!/usr/bin/env bash
# Pins amooVersion in gradle.properties to the newest Amoo release (or the given one) and runs the
# protocol smoke test against it. A failing run keeps the new pin, so Studio can be fixed with it.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
repo="ArjangConsulting/mobile-testing"
version="${1:-$(gh release view --repo "$repo" --json tagName --jq .tagName)}"

case "$(uname -s)" in
  Darwin) flavor="macos-universal" ;;
  Linux) flavor="linux-static" ;;
  *) echo "Unsupported host: $(uname -s)" >&2; exit 1 ;;
esac

dir="$(mktemp -d)"
trap 'rm -rf "$dir"' EXIT
asset="amoo-$version-$flavor.tar.gz"
gh release download "$version" --repo "$repo" --pattern "$asset" --pattern "$asset.sha256" --dir "$dir"
(cd "$dir" && shasum -a 256 -c "$asset.sha256" && tar -xzf "$asset")

properties="$root/gradle.properties"
sed "s/^amooVersion=.*/amooVersion=$version/" "$properties" > "$dir/gradle.properties"
cat "$dir/gradle.properties" > "$properties"
echo "Pinned amooVersion=$version"

python3 "$root/scripts/studio-protocol-smoke.py" --amoo "$dir/amoo"
