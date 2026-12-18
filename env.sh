# Kala derleme ortamı (isteğe bağlı). Kullanım:  source ./env.sh
# Tüm araçlar ve önbellekler repo içindeki tools/ altında tutulur; ev dizinine ve /tmp'ye yazılmaz.
# Yol, betiğin kendi konumundan türetilir (mutlak yol yok).

if [ -n "${BASH_SOURCE[0]:-}" ]; then
  _ezan_src="${BASH_SOURCE[0]}"
elif [ -n "${ZSH_VERSION:-}" ]; then
  _ezan_src="${(%):-%x}"
else
  _ezan_src="$0"
fi
EZAN_ROOT="$(cd "$(dirname "$_ezan_src")" && pwd)"
unset _ezan_src
export EZAN_ROOT

_t="$EZAN_ROOT/tools"
mkdir -p "$_t/home" "$_t/tmp" "$_t/android-user" "$_t/avd" "$_t/gradle-home"

export JAVA_HOME="$_t/jdk"
export ANDROID_HOME="$_t/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export ANDROID_USER_HOME="$_t/android-user"
export ANDROID_AVD_HOME="$_t/avd"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export GRADLE_USER_HOME="$_t/gradle-home"
export TMPDIR="$_t/tmp"
# JVM'ler (Gradle, sdkmanager, avdmanager): ev dizini, geçici dizin ve /tmp/hsperfdata dışarı taşmasın.
export JAVA_TOOL_OPTIONS="-Duser.home=$_t/home -Djava.util.prefs.userRoot=$_t/home/.java -Djava.io.tmpdir=$_t/tmp -XX:-UsePerfData"
export EZAN_TOOL_HOME="$_t/home"

_bt="$(ls -d "$ANDROID_HOME"/build-tools/* 2>/dev/null | sort -V | tail -n 1)"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator${_bt:+:$_bt}:$PATH"
unset _t _bt

# SDK araçlarının bir kısmı (sdkmanager'ın çağırdığı yerel "android" ikili dosyası gibi) JVM ayarlarını değil
# doğrudan $HOME'u kullanır; bunları sahte bir ev dizini ile çalıştır.
sdkmanager() { HOME="$EZAN_TOOL_HOME" command sdkmanager "$@"; }
avdmanager() { HOME="$EZAN_TOOL_HOME" command avdmanager "$@"; }
emulator()   { HOME="$EZAN_TOOL_HOME" command emulator "$@"; }
adb()        { HOME="$EZAN_TOOL_HOME" command adb "$@"; }
