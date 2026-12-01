# Source this before building: keeps the JDK, SDK and Gradle caches on /data.
export JAVA_HOME=/data/android/jdk
export ANDROID_HOME=/data/android/sdk
export GRADLE_USER_HOME=/data/android/gradle-home
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"

# Release signing key (kept outside the repo; back it up somewhere safe)
export SAYPURSE_SIGNING=/data/android/keys/kori-signing.properties
