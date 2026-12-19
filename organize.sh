set -e
mkdir -p app/src/main/java/com/jarvis/assistant app/src/main/res/values app/src/main/res/xml
for f in *.kt; do mv -f "$f" app/src/main/java/com/jarvis/assistant/; done
mv -f AndroidManifest.xml app/src/main/
mv -f strings.xml app/src/main/res/values/
mv -f accessibility_config.xml app/src/main/res/xml/
mv -f app-build.gradle.kts app/build.gradle.kts
mv -f root-build.gradle.kts build.gradle.kts
