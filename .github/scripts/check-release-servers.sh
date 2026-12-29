#!/usr/bin/env bash
set -euo pipefail

[[ "${GITHUB_ACTIONS:-}" == true ]] || { printf 'Run release server checks in GitHub Actions only.\n' >&2; exit 1; }
shopt -s nullglob
repo=$(pwd)
jars=()
for jar in "$repo"/build/libs/*.jar; do
	[[ "$jar" == *-sources.jar ]] || jars+=("$jar")
done
[[ ${#jars[@]} == 1 ]] || { printf 'Expected exactly one production JAR.\n' >&2; exit 1; }
candidate=${jars[0]}
companion="$repo/build/release-test/psychedelicraft-release-test.jar"
[[ -f "$companion" ]]
root=$(mktemp -d "$RUNNER_TEMP/release-servers.XXXXXX")

fetch() {
	local url=$1 file=$2 algorithm=$3 digest=$4
	curl --fail --silent --show-error --location --retry 3 --connect-timeout 30 --max-time 300 "$url" -o "$file"
	printf '%s  %s\n' "$digest" "$file" | "${algorithm}sum" --check --strict
}

reference="$root/reference.jar"
fetch 'https://github.com/Sollace/Psychedelicraft/releases/download/1.8.9%2B1.21.5/psychedelicraft-1.8.9%2B1.20.1.jar' "$reference" sha256 7e065cb9d01036f54c2ecda3a32a397e582518d238407374dcea7ba34000014e
python3 "$repo/.github/scripts/check-release-jar.py" "$reference" "$candidate"

fetch 'https://maven.fabricmc.net/net/fabricmc/fabric-installer/1.1.0/fabric-installer-1.1.0.jar' "$root/fabric-installer.jar" sha256 c20c407d5ca4b119aae97847eb2fbb1d34c92969b647fbbb1de2fd36ca00738e
fetch 'https://maven.minecraftforge.net/net/minecraftforge/forge/1.20.1-47.4.29/forge-1.20.1-47.4.29-installer.jar' "$root/forge-installer.jar" sha1 5061de68499474cc8eeeede3d794afb063dd3e6d
fetch 'https://cdn.modrinth.com/data/P7dR8mSH/versions/UapVHwiP/fabric-api-0.92.6%2B1.20.1.jar' "$root/fabric-api.jar" sha512 2bd2ed0cee22305b7ff49597c103a57c8fbe5f64be54a906796d48b589862626c951ff4cbf5cb1ed764a4d6479d69c3077594e693b7a291240eeea2bb3132b0c
fetch 'https://cdn.modrinth.com/data/Xbc0uyRg/versions/HAqwA6X1/create-fabric-6.0.8.1%2Bbuild.1744-mc1.20.1.jar' "$root/fabric-create.jar" sha512 6edaddb93bc87bf8204376d3ceddd3e3dfec1d716556a5925802f2ade59ce5a660ded50088fa94188842ff83fc29445363dfa5d423e425b1574092833b6fa896
fetch 'https://github.com/Sinytra/Connector/releases/download/1.0.0-beta.49%2B1.20.1/Connector-1.0.0-beta.49%2B1.20.1.jar' "$root/connector.jar" sha256 dafe9c992899b2a2a10dfa9a33fc23c6382a9932e84684cc3a9127b9581fcb42
fetch 'https://cdn.modrinth.com/data/Aqlf1Shp/versions/g0MxcWXy/fabric-api-0.92.6%2B1.11.15%2B1.20.1.jar' "$root/forgified-fabric-api.jar" sha512 da1e59fa754edb24d8a3b6023ef648d6431a8297a9e873d18bfe866aca9384f491af1b438c2c4b75dbf9bd4b9a11daf717a8d1469e9efaed145e5c53f9cbcf37
fetch 'https://cdn.modrinth.com/data/LNytGWDc/versions/8amzvn9x/create-1.20.1-6.0.8.jar' "$root/forge-create.jar" sha512 5b51f5d31437d9bfbf221b67459abd87260d284874e1e23b7ed1d522b23a48059a3b1d2c1c541428da35dc6be15561b4f3c7f36aac6df3a0e8db6a278f6b0316

mkdir -p "$root/fabric/mods" "$root/forge/mods"
java -jar "$root/fabric-installer.jar" server -mcversion 1.20.1 -loader 0.17.2 -downloadMinecraft -dir "$root/fabric"
(cd "$root/forge" && java -jar "$root/forge-installer.jar" --installServer)
cp "$root/fabric-api.jar" "$root/fabric/mods/"
cp "$root/connector.jar" "$root/forgified-fabric-api.jar" "$root/forge/mods/"

run_server() (
	local loader=$1 create=$2 baseline=$3 mod=$4
	local profile="$loader-create-$create-baseline-$baseline" forge=false
	local -a launch=(-jar fabric-server-launch.jar)
	if [[ "$loader" == forge ]]; then
		forge=true
		launch=(@libraries/net/minecraftforge/forge/1.20.1-47.4.29/unix_args.txt)
	fi
	printf '\n::group::%s\n' "$profile"
	cp -a "$root/$loader" "$root/$profile"
	cd "$root/$profile"
	cp "$mod" mods/psychedelicraft.jar
	cp "$companion" mods/
	if [[ "$create" == true ]]; then
		cp "$root/$loader-create.jar" mods/
	fi
	printf 'eula=true\n' > eula.txt
	printf 'online-mode=false\nserver-ip=127.0.0.1\nview-distance=3\nsimulation-distance=3\nlevel-type=minecraft:flat\n' > server.properties
	timeout --kill-after=30s 10m java -Xmx4G \
		-Dpsychedelicraft.releaseTest.baseline="$baseline" \
		-Dpsychedelicraft.releaseTest.create="$create" \
		-Dpsychedelicraft.releaseTest.forge="$forge" \
		"${launch[@]}" nogui 2>&1 | tee server.log
	grep -F 'Psychedelicraft release checks passed' server.log
	test -s release-snapshot.txt
	printf '::endgroup::\n'
)

for loader in fabric forge; do
	for create in false true; do
		run_server "$loader" "$create" true "$reference"
		run_server "$loader" "$create" false "$candidate"
		diff -u "$root/$loader-create-$create-baseline-true/release-snapshot.txt" \
			"$root/$loader-create-$create-baseline-false/release-snapshot.txt"
		printf 'Release snapshots match: %s, Create=%s\n' "$loader" "$create"
	done
done
