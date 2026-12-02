#!/bin/bash

# 数据库参数可选：不传 DB_HOST 时使用本机 SQLite 文件库，传了才连 MySQL
DB_HOST=${1:-}
DB_USERNAME=${2:-}
DB_PASSWORD=${3:-}
MAVEN_PATH_ARG=${4:-}
EUREKA_ZONE=${5:-'http://localhost:9888/eureka'}  # 默认 Eureka 地址
TOKEN_SECRET=${6:-$TOKEN_SECRET}  # 可选,第6个参数或同名环境变量,未提供则自动生成密钥
SCRIPT_DIR=$(cd -P "$(dirname "$0")" && pwd)

# 环境信息先收集、启动前统一打印，避免提示分散夹在启动日志里
DB_SUMMARY=""
DB_HINT=""
MAVEN_SOURCE=""
MAVEN_VERSION=""
MAVEN_NOTE=""
MAVEN_HINT=""

if [ -z "$DB_HOST" ]; then
  DB_SUMMARY="SQLite 文件库 ($HOME/.windy/windy.db)"
  DB_HINT="如需使用 MySQL, 执行: sh start.sh 数据库IP:数据库端口 数据库用户 数据库用户密码"
else
  DB_SUMMARY="MySQL ($DB_HOST)"
fi

# 通过 bin/mvn -v 实际执行一次，确认目录是一份可用的 Maven 安装
is_valid_maven_home() {
  local DIR=$1
  [ -n "$DIR" ] && [ -f "$DIR/bin/mvn" ] && sh "$DIR/bin/mvn" -v >/dev/null 2>&1
}

maven_version_of() {
  sh "$1/bin/mvn" -v 2>/dev/null | sed -n 's/^Apache Maven \([^ ]*\).*/\1/p' | head -n 1
}

set_maven_summary() {
  MAVEN_SOURCE=$1
  MAVEN_VERSION=$(maven_version_of "$MAVEN_PATH")
}

# 查系统 mvn：优先用 mvn -v 输出的 Maven home，老版本不输出该行时从命令路径反推
detect_system_maven_home() {
  command -v mvn >/dev/null 2>&1 || return 1

  local HOME_DIR
  HOME_DIR=$(mvn -v 2>/dev/null | sed -n 's/^Maven home:[[:space:]]*//p' | head -n 1)
  if is_valid_maven_home "$HOME_DIR"; then
    MAVEN_PATH="$HOME_DIR"
    return 0
  fi

  # 逐级解析软链（macOS 无 readlink -f），再由 .../bin/mvn 反推安装目录
  local MVN_BIN LINK_TARGET INFERRED_HOME
  MVN_BIN=$(command -v mvn)
  while [ -L "$MVN_BIN" ]; do
    LINK_TARGET=$(readlink "$MVN_BIN")
    case "$LINK_TARGET" in
      /*) MVN_BIN=$LINK_TARGET ;;
      *) MVN_BIN=$(dirname "$MVN_BIN")/$LINK_TARGET ;;
    esac
  done
  INFERRED_HOME=$(cd "$(dirname "$MVN_BIN")/.." 2>/dev/null && pwd)
  if is_valid_maven_home "$INFERRED_HOME"; then
    MAVEN_PATH="$INFERRED_HOME"
    return 0
  fi
  return 1
}

# 系统没有 Maven 时，把脚本自带的一份落到可写目录：
# 优先 /opt/windy-client/maven，创建失败则用当前执行目录下的 windy-client/maven
install_bundled_maven() {
  local SOURCE_MAVEN_DIR="$SCRIPT_DIR/client/maven"
  [ -d "$SOURCE_MAVEN_DIR" ] || return 1

  local TARGET_MAVEN_DIR="/opt/windy-client/maven"
  if ! mkdir -p "$TARGET_MAVEN_DIR" 2>/dev/null; then
    TARGET_MAVEN_DIR="$PWD/windy-client/maven"
    MAVEN_NOTE="/opt/windy-client/maven 不可写, 已改用 $TARGET_MAVEN_DIR"
    if ! mkdir -p "$TARGET_MAVEN_DIR"; then
      MAVEN_NOTE="创建目录 $TARGET_MAVEN_DIR 失败, 请检查权限或路径问题"
      return 1
    fi
  fi

  # 目录为空时用脚本自带的一份初始化
  if [ -z "$(ls -A "$TARGET_MAVEN_DIR" 2>/dev/null)" ]; then
    cp -r "$SOURCE_MAVEN_DIR"/. "$TARGET_MAVEN_DIR"/
    MAVEN_NOTE="${MAVEN_NOTE:+$MAVEN_NOTE; }已从脚本自带仓库初始化"
  fi

  is_valid_maven_home "$TARGET_MAVEN_DIR" || return 1
  MAVEN_PATH="$TARGET_MAVEN_DIR"
}

# Maven 目录来源优先级：显式参数（校验）> 系统 mvn（校验）> 脚本自带 > 仅提示
if [ -n "$MAVEN_PATH_ARG" ]; then
  if ! is_valid_maven_home "$MAVEN_PATH_ARG"; then
    echo "参数指定的 Maven 目录不可用: $MAVEN_PATH_ARG" >&2
    echo "请确认该目录下存在可执行的 bin/mvn, 可用 sh $MAVEN_PATH_ARG/bin/mvn -v 验证" >&2
    exit 1
  fi
  MAVEN_PATH="$MAVEN_PATH_ARG"
  set_maven_summary "参数指定"
elif detect_system_maven_home; then
  set_maven_summary "系统 mvn"
elif install_bundled_maven; then
  set_maven_summary "脚本自带"
else
  # 没有可用 Maven 不阻塞 client 启动，流水线构建时可在节点上单独配置
  MAVEN_PATH=""
  MAVEN_HINT="请安装 Maven 或执行: sh start.sh 数据库IP:数据库端口 数据库用户 数据库用户密码 Maven安装目录"
fi

# 启动前统一打印环境信息
print_environment_summary() {
  echo "=========================================="
  echo " Windy 启动"
  echo "=========================================="
  echo "数据库 : $DB_SUMMARY"
  [ -n "$DB_HINT" ] && echo "提示   : $DB_HINT"
  if [ -n "$MAVEN_SOURCE" ]; then
    echo "Maven  : $MAVEN_PATH"
    echo "来源   : $MAVEN_SOURCE${MAVEN_VERSION:+, 版本 $MAVEN_VERSION}"
  else
    echo "Maven  : 未检测到可用的 Maven"
  fi
  [ -n "$MAVEN_NOTE" ] && echo "说明   : $MAVEN_NOTE"
  [ -n "$MAVEN_HINT" ] && echo "提示   : $MAVEN_HINT"
  echo "------------------------------------------"
}

print_environment_summary

# 获取当前主机的 IP 地址（适配 macOS 和 Linux）
if [[ "$OSTYPE" == "darwin"* ]]; then
  # macOS: 使用 ifconfig 过滤出 IPv4 地址
  HOST_IP=$(ifconfig en0 | grep inet | awk '$1=="inet" {print $2}' | head -n 1)
else
  # Linux: 使用 hostname -I 获取 IPv4 地址
  HOST_IP=$(hostname -I | awk '{print $1}')
  # 确保排除 IPv6 地址
  HOST_IP=$(echo $HOST_IP | grep -oP '(\d+\.\d+\.\d+\.\d+)')
fi

# 检查端口是否被占用，并停止占用端口的进程
stop_existing_process_by_port() {
  local PORT=$1
  # 只匹配监听该端口的进程，避免误杀连接到该端口的其他服务（如 Eureka 客户端长连接）
  local PIDS=$(lsof -nP -t -iTCP:$PORT -sTCP:LISTEN)

  if [ -n "$PIDS" ]; then
    for PID in $PIDS; do
      kill -9 "$PID"
      if [ $? -eq 0 ]; then
        echo "检测到端口 $PORT 被占用, 已停止进程 PID: $PID"
      else
        echo "停止进程 PID: $PID 失败"
      fi
    done
  fi
}

# 启动 windy-starter
stop_existing_process_by_port 9768
echo "[1/3] 启动windy-console ..."
# 参数必须加引号: 密码为空时未加引号会被 shell 丢弃, 导致后续参数整体左移
sh ./console/start-console.sh "$DB_HOST" "$DB_USERNAME" "$DB_PASSWORD" "$EUREKA_ZONE" "$TOKEN_SECRET"

# 启动 windy-master
stop_existing_process_by_port 9888
echo "[2/3] 启动 windy-master ..."
sh ./master/start-master.sh "$DB_HOST" "$DB_USERNAME" "$DB_PASSWORD" "$EUREKA_ZONE"

# 启动 windy-client
stop_existing_process_by_port 8070
echo "[3/3] 启动 windy-client ..."
sh ./client/start-client.sh "$MAVEN_PATH" "$EUREKA_ZONE"

# 等待服务启动的函数
wait_for_service() {
  local HOST=$1
  local PORT=$2
  local TIMEOUT=120
  local INTERVAL=2
  local ELAPSED_TIME=0

  echo "等待 Windy 服务启动..."

  while true; do
    # -f: HTTP 错误码视为失败; -m 3: 单次请求最多 3 秒
    RESPONSE=$(curl -sf -m 3 http://$HOST:$PORT/v1/devops/system/version)

    if [ $? -eq 0 ]; then
      # 用 sed 提取 data.consoleVersion，macOS/Linux 均自带，无需安装 jq
      CONSOLE_VERSION=$(printf '%s' "$RESPONSE" | sed -n 's/.*"consoleVersion"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p')
      if [ -n "$CONSOLE_VERSION" ]; then
        echo "=========================================="
        echo ""
        echo "Windy 服务启动成功，版本: $CONSOLE_VERSION"
        echo ""
        echo "=========================================="
        break
      fi
    fi

    if [ $ELAPSED_TIME -ge $TIMEOUT ]; then
      echo "在 $TIMEOUT 秒内未能探测成功，退出脚本"
      exit 1
    fi

    sleep $INTERVAL
    ELAPSED_TIME=$((ELAPSED_TIME + INTERVAL))
  done
}

# 等待 Windy 启动
wait_for_service $HOST_IP 9768

# 最后提示
echo "Windy 已安装完成，请访问: http://localhost:9768"
echo "或者访问当前主机的 IP 地址: http://$HOST_IP:9768"
