#!/bin/bash

DB_HOST=${1:-}
DB_USERNAME=${2:-}
DB_PASSWORD=${3:-}
EUREKA_ZONE=$4
# 可选，未传入时由 windy-console 自动生成并持久化到 ~/.windy/token.secret
TOKEN_SECRET=$5
# 可选，敏感配置加密密钥，console 与 master 必须一致；也可用环境变量 WINDY_SECRET_KEY_FILE 指定密钥文件
WINDY_SECRET_KEY=${6:-$WINDY_SECRET_KEY}
SCRIPT_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)

# 密钥通过环境变量传递给 JVM，避免出现在 java -D 启动参数中（ps 可见）
if [ -n "$WINDY_SECRET_KEY" ]; then
  export WINDY_SECRET_KEY
fi
if [ -n "$WINDY_SECRET_KEY_FILE" ]; then
  export WINDY_SECRET_KEY_FILE
fi

find_jar_file() {
  local DIR=$1
  local PATTERN=$2
  local JAR_FILE=$(find "$DIR" -name "$PATTERN" | head -n 1)
  if [ -z "$JAR_FILE" ]; then
    echo "未找到可执行的jar, 跳过执行"
    exit 1
  fi
  echo "$JAR_FILE"
}

# 获取JDK主版本号
get_java_version() {
  local version
  version=$(java -version 2>&1 | awk -F '"' '/version/{print $2}')
  if [[ "$version" == "1."* ]]; then
    echo "$version" | awk -F '.' '{print $2}'
  else
    echo "$version" | awk -F '.' '{print $1}'
  fi
}

mkdir -p "$SCRIPT_DIR/console_log"

WINDY_STARTER_JAR=$(find_jar_file "$SCRIPT_DIR" 'windy-starter*.jar')

# 本地快速启动参数: 仅 C1 编译 + 固定堆大小, 明显加快启动
# WINDY_JVM_OPTS 未设置时使用默认值; 已设置(含空串)则完全以设置值为准
JAVA_OPTS="${WINDY_JVM_OPTS--XX:TieredStopAtLevel=1 -Xms512m -Xmx512m} -DEUREKA_ZONE=$EUREKA_ZONE"
# 服务间调用走注册到 Eureka 的本机 IP; 该 IP 不在系统代理绕过名单时, JVM 请求会被送进本地代理导致超时
# 显式声明内网与本机网段绕过代理, 不依赖各机器的系统代理例外配置
NON_PROXY_HOSTS="${WINDY_NON_PROXY_HOSTS-localhost|127.*|10.*|172.*|192.168.*|30.*|*.local}"
# 未配置数据库地址时由应用回退到 SQLite 文件库
if [ -n "$DB_HOST" ]; then
  JAVA_OPTS="-DDB_HOST=$DB_HOST -DDB_USERNAME=$DB_USERNAME -DDB_PASSWORD=$DB_PASSWORD $JAVA_OPTS"
fi
if [ -n "$TOKEN_SECRET" ]; then
  JAVA_OPTS="$JAVA_OPTS -DTOKEN_SECRET=$TOKEN_SECRET"
fi
if (( $(get_java_version) >= 9 )); then
  JAVA_OPTS="--add-opens java.base/java.lang=ALL-UNNAMED $JAVA_OPTS"
fi

cd "$SCRIPT_DIR"

# 启动 console 服务
nohup java $JAVA_OPTS "-Dhttp.nonProxyHosts=$NON_PROXY_HOSTS"   -jar "$WINDY_STARTER_JAR" > "$SCRIPT_DIR/console_log/console.log" 2>&1 &
