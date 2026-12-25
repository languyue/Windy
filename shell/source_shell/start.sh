#!/bin/bash

# 数据库参数可选：不传 DB_HOST 时使用本机 SQLite 文件库，传了才连 MySQL
DB_HOST=${1:-}
DB_USERNAME=${2:-}
DB_PASSWORD=${3:-}
MAVEN_PATH_ARG=${4:-}
EUREKA_ZONE=${5:-'http://localhost:9888/eureka'}  # 默认 Eureka 地址
TOKEN_SECRET=${6:-$TOKEN_SECRET}  # 可选,第6个参数或同名环境变量,未提供则自动生成密钥
WINDY_SECRET_KEY=${7:-$WINDY_SECRET_KEY}  # 可选,第7个参数或同名环境变量,敏感配置加密密钥(console与master共用)
WINDY_SECRET_KEY_FILE=${WINDY_SECRET_KEY_FILE:-}  # 可选,密钥文件路径,与 WINDY_SECRET_KEY 二选一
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
  if [ -n "$TOKEN_SECRET" ]; then
    echo "登录密钥 : 已通过参数或环境变量注入"
  else
    echo "登录密钥 : 未配置, 非 prod 环境将自动生成到 ~/.windy/token.secret"
  fi
  if [ -n "$WINDY_SECRET_KEY" ]; then
    echo "加密密钥 : 已通过参数或环境变量注入"
  elif [ -n "$WINDY_SECRET_KEY_FILE" ]; then
    echo "加密密钥 : 从密钥文件加载 ($WINDY_SECRET_KEY_FILE)"
  else
    echo "加密密钥 : 未配置, 非 prod 环境将自动生成到 ~/.windy/secret.key"
  fi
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

# 通过环境变量传给 console/master 子进程, 避免密钥出现在启动参数里(ps 可见)
[ -n "$WINDY_SECRET_KEY" ] && export WINDY_SECRET_KEY
[ -n "$WINDY_SECRET_KEY_FILE" ] && export WINDY_SECRET_KEY_FILE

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
      kill -9 "$PID" || echo "停止进程 PID: $PID 失败"
    done
  fi
}

# ---------------- 服务就绪等待 ----------------

# 查询动画: 探测期间在后台原地刷新一行, 避免等待看起来像卡住
# 仅在终端下启用; 输出重定向 / nohup 场景没有动画, 由调用方按时打点日志
SPINNER_PID=""

start_spinner() {
  [ -t 1 ] || return 0
  (
    # 每帧 0.2 秒, 5 帧约 1 秒, 用帧数近似已等待时长
    FRAMES_TOTAL=0
    while :; do
      for FRAME in '|' '/' '-' '\'; do
        printf '\r[%s] 正在探测服务状态, 已等待 %s 秒 ' "$FRAME" "$((FRAMES_TOTAL / 5))"
        sleep 0.2
        FRAMES_TOTAL=$((FRAMES_TOTAL + 1))
      done
    done
  ) &
  SPINNER_PID=$!
}

stop_spinner() {
  [ -n "$SPINNER_PID" ] || return 0
  kill "$SPINNER_PID" 2>/dev/null
  wait "$SPINNER_PID" 2>/dev/null
  SPINNER_PID=""
  # 清除动画所在行, 让后续提示从干净的行首开始
  [ -t 1 ] && printf '\r\033[K'
}

# Ctrl+C / 被终止时同样清理动画行, 避免终端残留半行
trap 'stop_spinner; exit 130' INT
trap 'stop_spinner; exit 143' TERM
trap 'stop_spinner' EXIT

# 本机探测地址: 取不到网卡 IP 时回退 localhost
PROBE_HOST=${HOST_IP:-localhost}

# 探测 Eureka 注册中心: /eureka/apps 能拿到响应即视为 master 的注册中心已就绪
probe_eureka_ready() {
  curl -sf -m 3 "http://$PROBE_HOST:9888/eureka/apps" >/dev/null
}

# 探测 console 是否就绪, 就绪时把版本号写入 PROBED_VERSION
PROBED_VERSION=""
probe_console_version() {
  local RESPONSE

  # -f: HTTP 错误码视为失败; -m 3: 单次请求最多 3 秒
  RESPONSE=$(curl -sf -m 3 "http://$PROBE_HOST:9768/v1/devops/system/version")
  [ $? -eq 0 ] || return 1

  # 用 sed 提取 data.consoleVersion，macOS/Linux 均自带，无需安装 jq
  PROBED_VERSION=$(printf '%s' "$RESPONSE" | sed -n 's/.*"consoleVersion"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p')
  [ -n "$PROBED_VERSION" ]
}

# 探测 client 是否就绪: /v1/devops/client/instance 能拿到响应即视为 client 已就绪
probe_client_ready() {
  curl -sf -m 3 "http://$PROBE_HOST:8070/v1/devops/client/instance" >/dev/null
}

# 统计从指定时间点(秒级时间戳)到当前时刻的耗时, 用于打印各服务启动等待时间
elapsed_seconds() {
  echo $(( $(date +%s) - $1 ))
}

# 通用就绪等待: 每轮最长 ROUND_SECONDS 秒, PROBE_FUNC 探测成功即返回 0, 超时后询问是否续查
wait_until_ready() {
  local NAME=$1
  local PROBE_FUNC=$2
  local ROUND_SECONDS=120
  local INTERVAL=2
  local ROUND=1

  while true; do
    start_spinner

    local ELAPSED_TIME=0
    while [ $ELAPSED_TIME -lt $ROUND_SECONDS ]; do
      if $PROBE_FUNC; then
        stop_spinner
        return 0
      fi

      # 非终端场景没有动画, 每 10 秒输出一行进度, 便于在日志里追踪
      if [ ! -t 1 ] && [ $ELAPSED_TIME -gt 0 ] && [ $((ELAPSED_TIME % 10)) -eq 0 ]; then
        echo "仍在等待 $NAME... (已等待 $ELAPSED_TIME 秒)"
      fi

      sleep $INTERVAL
      ELAPSED_TIME=$((ELAPSED_TIME + INTERVAL))
    done
    stop_spinner

    # 非交互环境(如 nohup / 重定向运行)无法确认, 保持原行为直接退出
    if [ ! -t 0 ]; then
      echo "在 $ROUND_SECONDS 秒内未能等到 $NAME，退出脚本"
      exit 1
    fi

    local ANSWER
    printf '已等待 %s 秒仍未就绪: %s, 是否继续检查 %s 秒? [Y/n] ' "$ROUND_SECONDS" "$NAME" "$ROUND_SECONDS"
    if ! read -r ANSWER; then
      echo ""
      echo "未读取到确认输入，退出脚本"
      exit 1
    fi

    case "$ANSWER" in
      n|N|no|NO|No)
        echo "已取消继续检查，退出脚本"
        exit 1
        ;;
    esac
    ROUND=$((ROUND + 1))
  done
}

# ---------------- 启动服务 ----------------
# 启动顺序: 先起 master(Eureka 注册中心), 就绪后再拉起 console 与 client,
# 避免三个 JVM 同时做类加载相互争抢 CPU, 也避免注册中心未就绪时的连接重试
ALL_START_AT=$(date +%s)

echo ""
stop_existing_process_by_port 9888
echo "[1/3] 启动 windy-master ..."
MASTER_START_AT=$(date +%s)
sh ./master/start-master.sh "$DB_HOST" "$DB_USERNAME" "$DB_PASSWORD" "$EUREKA_ZONE" "$WINDY_SECRET_KEY"

wait_until_ready "Eureka 注册中心" probe_eureka_ready
MASTER_WAIT_SECONDS=$(elapsed_seconds "$MASTER_START_AT")
echo "Eureka 注册中心已就绪, windy-master 启动等待 ${MASTER_WAIT_SECONDS} 秒"

echo ""
# 参数必须加引号: 密码为空时未加引号会被 shell 丢弃, 导致后续参数整体左移
stop_existing_process_by_port 9768
echo "[2/3] 启动 windy-console ..."
CONSOLE_START_AT=$(date +%s)
sh ./console/start-console.sh "$DB_HOST" "$DB_USERNAME" "$DB_PASSWORD" "$EUREKA_ZONE" "$TOKEN_SECRET" "$WINDY_SECRET_KEY"

echo ""
stop_existing_process_by_port 8070
echo "[3/3] 启动 windy-client ..."
CLIENT_START_AT=$(date +%s)
sh ./client/start-client.sh "$MAVEN_PATH" "$EUREKA_ZONE"

echo ""
# 等待 console 就绪, 即用户入口可用
wait_until_ready "console 服务" probe_console_version
CONSOLE_WAIT_SECONDS=$(elapsed_seconds "$CONSOLE_START_AT")
echo "console 服务已就绪, windy-console 启动等待 ${CONSOLE_WAIT_SECONDS} 秒"

echo ""
# 等待 client 就绪, 确保任务执行节点已可接收调度
wait_until_ready "client 服务" probe_client_ready
CLIENT_WAIT_SECONDS=$(elapsed_seconds "$CLIENT_START_AT")
echo "client 服务已就绪, windy-client 启动等待 ${CLIENT_WAIT_SECONDS} 秒"

ALL_WAIT_SECONDS=$(elapsed_seconds "$ALL_START_AT")

echo ""
echo "=========================================="
echo ""
echo "Windy 服务启动成功，版本: $PROBED_VERSION"
echo ""
echo "各服务启动等待时间:"
echo "  windy-master  : ${MASTER_WAIT_SECONDS} 秒"
echo "  windy-console : ${CONSOLE_WAIT_SECONDS} 秒"
echo "  windy-client  : ${CLIENT_WAIT_SECONDS} 秒"
echo "  启动总耗时     : ${ALL_WAIT_SECONDS} 秒"
echo ""
echo "=========================================="

# 最后提示
echo "Windy 已安装完成，请访问: http://localhost:9768"
echo "或者访问当前主机的 IP 地址: http://$HOST_IP:9768"
