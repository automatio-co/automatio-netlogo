#!/usr/bin/env bash
# build.sh <folder lib/app of NetLogo 7>: makes dist/automatio-1.0.0.zip
set -euo pipefail
cd "$(dirname "$0")"
version=$(sed -n 's/.*VERSION = "\(.*\)".*/\1/p' src/ai/automatio/netlogo/AutomatioExtension.java)
mkdir -p dist/classes dist/automatio
javac --release 17 -Xlint:all,-classfile -cp "$1/*" -d dist/classes src/ai/automatio/netlogo/*.java
printf 'Extension-Name: automatio\nClass-Manager: ai.automatio.netlogo.AutomatioExtension\nNetLogo-Extension-API-Version: 7.0\nImplementation-Title: automatio\nImplementation-Version: %s\n' "$version" > dist/manifest.txt
jar cfm dist/automatio/automatio.jar dist/manifest.txt -C dist/classes .
cp -r demo README.md LICENSE dist/automatio/
(cd dist/automatio && jar cfM "../automatio-$version.zip" *)
