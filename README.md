# Windy

Windy 是一款开源的一体化研发流程与质量保障平台。它围绕需求的生命周期设计，将需求与缺陷管理、服务与 API 管理、代码变更与 PR、CI/CD 流水线、自动化测试用例、环境管理以及研发效能度量串联在同一个平台中，让团队在多次迭代下依然可以持续保证业务功能的正确性与可追溯性。

Windy 后端基于 Spring Boot 构建，默认使用 SQLite 单机运行，也支持 MySQL 与 Redis（可选）。运行时分为 Console、Master、Client 三个角色，通过 Eureka 相互发现：Console 负责元数据与页面 API，Master 负责调度与分发，Client 作为执行端只依赖 JDK，可直接部署在任意 Linux 服务器上执行任务。

> 系统初始化与详细使用说明（系统配置等）可参考 [Windy 使用文档](https://github.com/languyue/Windy/wiki/Windy-%E4%BD%BF%E7%94%A8%E6%96%87%E6%A1%A3)。

## 功能特性

### 需求与缺陷
- 以空间维度隔离需求与缺陷，支持通过迭代关联具体开发阶段，在迭代中独立维护需求与缺陷
- 需求、缺陷、工作项、工作任务与评论管理，提供个人工作台集中查看与处理本人负责的事项
- 状态流转由领域层统一约束（状态迁移矩阵与终态锁定），保证业务状态一致

### 服务管理与 API 管理
- 服务配置：Git 地址、构建信息（Java/Maven、Go）、部署配置（Kubernetes、SSH）、服务成员与统计
- 支持对接 GitHub、GitLab、Gitea 等 Git 平台，支持按服务单独配置 Git 信息
- API 管理：统一维护服务接口，支持从 Postman、YApi 以及 OpenAPI 3 / Swagger 2 文件导入
- API 模版与 Java 二方包生成，保证 API 定义与业务代码长期一致
- 系统配置：Git 配置、制品仓库（Snapshot/Release）、Maven 配置探测、度量阈值等

### 代码变更与 PR
- 代码分支可关联需求与缺陷，支持分支创建、删除以及分支级别的变更溯源（删除前校验分支占用）
- 接入 GitHub / GitLab / Gitea Webhook，支持 PR 触发流水线
- PR 阶段流水线包含 PR 审核与合并 PR 节点，并对 PR 流水线编排进行合法性校验

### 流水线
- 流水线类型：自定义流水线、定时流水线、发布流水线，以及 PR 阶段、预发/生产阶段流水线
- 内置标准模版：开发阶段、PR 合并、预发发布、生产发布；支持流水线模板管理与从模板复制创建
- 节点能力：代码构建（Maven/Go）、制品上传、代码部署（Kubernetes/SSH）、人工审批、自动化用例、PR 审核、合并 PR、合入主干等；支持并行节点，单节点失败不中断其他节点
- 不可变制品与阶段部署记录：预发/生产阶段流水线基于制品运行，支持回滚、重跑与部署记录删除
- 自定义 Action 节点：通过 HTTP 集成外部系统（如 Jenkins、通知服务等），支持参数映射、结果提取、脚本、轮询等待数据就绪（waitForReady）与连接测试
- 运行历史保存阶段编排快照，支持执行人展示、历史记录查询与批量删除

### 自动化测试用例
- 全 UI 拖拽编写用例，支持服务级用例与端到端（E2E）用例
- 用例生命周期分为前置、执行、清理三个阶段；执行点支持 HTTP、MySQL、Redis、Kafka、等待以及 JS 脚本，并支持循环、条件、线程等编排模板
- 变量与断言：全局变量、用例变量、断言变量（如通过 `$body` 提取响应），以及等值、非空、JSON、数组匹配、枚举、数值大小比较等断言运算符
- 用例模板与任务管理：基于服务 API 生成模版、自定义模版、插件模版；用例任务可按环境维护全局变量，一套用例覆盖多个环境
- 插件扩展：提供 `windy-plugin` 定义的扩展接口，可开发自定义插件 Jar 包满足中间件与协议测试需求
- 执行记录与历史查询，任务记录支持批量删除与运行中保护

### 环境管理
- 支持 Kubernetes（Namespace）与 SSH（独立目录）两类环境资源的准备、回收与健康检查
- 环境变量、成员、续期、归档、过期回收与兜底视图（Nacos、ZooKeeper 注册中心）
- 环境查看与管理权限分别由环境权限点（`env:read`、`env:write`）管控

### 认证与权限
- 认证方式：本地账号密码（BCrypt 存储）与 CAS 单点登录（通过 `windy.sso.providers` 配置）
- 会话与凭证：Web 会话 JWT（默认绝对有效期 7 天、空闲超时 3 天，访问令牌默认 1 小时，重新登录或改密后旧凭证失效），以及用户级 API Token（`wdy_` 前缀、库内仅存 SHA-256 摘要、支持 scope 与吊销）
- 统一鉴权：基于 RBAC 资源模型与接口权限点（`auth`、`demand`、`feature`、`pipeline`、`service`、`env`、`metrics`、`system` 等）
- 内置岗位角色：平台超级管理员、运维管理员、审计员、基础成员、产品经理、开发者、测试工程师、发布管理员、发布审批人、只读访客
- 安全策略：登录失败锁定、密码复杂度与历史校验、临时密码过期、首次登录/管理员重置后强制改密、可选在线泄露口令检测
- 系统审计日志：支持留存天数配置、导出上限与定时清理
- 敏感配置加密：AES-GCM 加密后落库，Console 与 Master 共用 `WINDY_SECRET_KEY`；登录签名密钥与加密密钥支持环境变量、启动参数或密钥文件注入，`prod` profile 下强制外部注入

### 研发效能度量
- 需求统计、缺陷统计、需求延迟、系统健康度等指标分析
- 研发效能看板：概览、交付、质量、稳定、效率、风险

### 任务调度与执行
- Console：页面 API 服务，负责各模块元数据的创建与维护
- Master：内嵌 Eureka 注册中心，负责任务调度与分发、定时流水线、分布式调度锁、任务崩溃重建、Client 失联恢复与事件通知，并提供内置制品存储
- Client：任务的实际执行者（流水线节点、用例任务、工作任务、二方包生成等），不依赖数据库等中间件；支持构建并发槽位与工作区清理

## 系统架构

Windy 在架构上分为 Console、Master、Client 三个部分：

- Console 负责创建和整理所有任务的元数据
- Master 负责调度任务并分发给 Client，同时承担 Eureka 注册中心职责
- Client 负责实际执行任务

三者基于 Eureka 注册中心相互发现，可根据业务体量动态调整实例个数，UI 交互与后端任务执行解耦。后端采用「轻量 DDD + 模块化单体」：应用服务负责用例编排、事务边界与仓储读写；领域层只保留纯业务规则与聚合校验；`windy-contract` 是唯一交互契约层；模块边界由 `windy-arch-test` 的 ArchUnit 规则守护。详细设计见 [整体设计](doc/整体设计.md)。

### 模块说明

| 模块 | 说明 |
| --- | --- |
| `windy-console` | 控制台应用聚合模块：`windy-starter`（启动与静态前端）、`windy-auth`（认证鉴权与审计）、`windy-service`（服务与 API、环境管理）、`windy-pipeline`（流水线、代码变更、Git 与 PR）、`windy-feature`（自动化用例与任务）、`windy-demand`（需求/缺陷/迭代/工作台）、`windy-metrics`（度量统计） |
| `windy-master` | 调度中心：Eureka 注册中心、任务调度与分发、分布式锁、流水线调度与清理任务 |
| `windy-client` | 执行端：代码构建、代码部署（SSH/Kubernetes）、用例执行、二方包生成、插件加载等 |
| `windy-domain` | 领域服务、仓储与 Mapper、SQLite schema 与种子数据 |
| `windy-contract` | 交互契约：交互接口、模型、RPC、事件、错误码与异常 |
| `windy-remote` | 远程调用适配：Eureka 服务发现、Master 命令适配、监控采集与 trace 透传 |
| `windy-common` | 公共工具、并发、ID、权限点、审计与摘要能力 |
| `windy-plugin` | 插件 SDK：自定义用例插件的扩展接口定义 |
| `windy-arch-test` | 架构守卫与兼容性测试（ArchUnit、契约 JSON 兼容、SQLite 迁移等） |

## 快速开始

### 1. 环境要求

- JDK 8 及以上（推荐 11）
- Linux 或 macOS
- 数据库可以不安装：默认使用 SQLite 单机模式，零依赖开箱即用
- 流水线构建 Java 项目需要 Maven（启动脚本会依次尝试参数指定目录、系统 `mvn` 与发布包自带 Maven），构建 Go 项目需本机安装 Go

### 2. 选择存储模式（可选）

> 默认：SQLite 单机模式（零依赖），首次使用推荐

不传数据库参数时，Console 与 Master 会共用本机 `~/.windy/windy.db`，首次启动自动建表并写入默认账号、菜单与默认流水线模板。

- 面向单机体验：Console 与 Master 必须在同一台机器上，且只能有一个 Master
- 数据文件默认位于 `~/.windy/windy.db`
- 可通过 `-Dwindy.db.sqlite.path=/绝对路径/windy.db` 覆盖文件位置，`-Dwindy.db.sqlite.init=false` 可关闭启动时的自动建表

> 可选：MySQL（多机或生产环境）

请自行准备 MySQL 实例，创建数据库 **windy**（字符集 `utf8mb4`），然后下载 [windy.sql](https://github.com/languyue/Windy/blob/master/windy-console/windy-starter/src/main/resources/sql/windy.sql) 并导入：

```shell
mysql -h 数据库IP -P 数据库端口 -u 数据库用户 -p windy < windy.sql
```

### 3. 启动 Windy 服务

Windy 使用 jar 部署（支持 SQLite 与 MySQL），请前往 [Windy 发布页](https://github.com/languyue/Windy/releases) 下载需要的版本。

```shell
# 解压后进入 windy 目录，下面以 1.1.2 版本为例:
cd windy-1.1.2

# 不传参数 = 使用 SQLite 文件库
./start.sh

# 前三个参数 = 使用 MySQL
./start.sh 数据库IP:数据库端口 数据库用户 数据库用户密码
```

`start.sh` 参数依次为：

| 位置 | 参数 | 说明 |
| --- | --- | --- |
| 1 | DB_HOST | `IP:端口`，为空时使用 SQLite |
| 2 | DB_USERNAME | MySQL 用户 |
| 3 | DB_PASSWORD | MySQL 密码 |
| 4 | MAVEN_PATH | Client 流水线使用的 Maven 目录，默认 `/opt/windy-client/maven`，创建失败时回退到执行目录 |
| 5 | EUREKA_ZONE | 默认 `http://localhost:9888/eureka` |
| 6 | TOKEN_SECRET | 登录令牌签名密钥，见下方说明 |
| 7 | WINDY_SECRET_KEY | 敏感配置加密密钥（Console 与 Master 共用），见下方说明 |

同时支持以下环境变量：

| 环境变量 | 说明 |
| --- | --- |
| `TOKEN_SECRET` | 登录令牌签名密钥，与第 6 个参数等价 |
| `WINDY_SECRET_KEY` | 敏感配置加密密钥，与第 7 个参数等价 |
| `WINDY_SECRET_KEY_FILE` | 敏感配置加密密钥文件路径，与 `WINDY_SECRET_KEY` 二选一 |
| `WINDY_JVM_OPTS` | 覆盖默认 JVM 参数（默认 `-XX:TieredStopAtLevel=1 -Xms512m -Xmx512m`） |
| `WINDY_NON_PROXY_HOSTS` | 内网与本机网段绕过系统代理的名单 |

启动后默认端口：Console `9768`、Master `9888`、Client `8070`。

停止服务：

```shell
./shutdown.sh            # 关闭全部服务
./shutdown.sh console    # 只关闭指定服务，可选 console / master / client
```

### 4. 访问 Console

```
http://localhost:9768
```

在浏览器中打开地址即可访问 Windy，默认用户名/密码：`windy/admin`。

> 默认账号首次登录会被强制要求修改密码（数据库只保存 BCrypt 摘要）；管理员重置用户密码后，该用户下次登录同样需要先改密。

### 5. 认证与安全配置（可选）

- **登录凭证**：浏览器会话使用 JWT（带过期时间与服务端会话校验，默认会话绝对有效期 7 天、空闲超时 3 天、访问令牌 1 小时），重新登录或修改密码后旧凭证立即失效；签名密钥 `TOKEN_SECRET` 优先读取环境变量或启动参数（也可用 `TOKEN_SECRET_FILE` 指定密钥文件），未配置时非生产环境自动生成并持久化到 `~/.windy/token.secret`，`prod` profile 下强制外部注入且长度不少于 32 个字符，否则拒绝启动，启动日志会打印密钥指纹。
- **单点登录**：在 `application.yaml` 的 `windy.sso.providers` 下配置 CAS 提供商后，登录页会自动展示对应入口；支持已绑定账号直接登录，以及按配置自动绑定已有账号或自动开户。
- **API Token**：登录后可在「用户详情 → API Token」中创建供脚本或第三方系统调用的凭证（`wdy_` 开头，明文只在创建时展示一次，库内仅保存 SHA-256 摘要）。授权范围可选“跟随我的权限”或“指定资源”，可随时吊销，吊销后立即失效。
- **敏感配置加密**：环境变量、访问令牌等敏感配置使用 AES-GCM 加密后落库，Console 与 Master 必须使用同一份密钥 `WINDY_SECRET_KEY`（可通过环境变量或第 7 个启动参数注入，也可用 `WINDY_SECRET_KEY_FILE` 指定密钥文件）；未配置时非生产环境自动生成并持久化到 `~/.windy/secret.key`，`prod` profile 下强制外部注入且长度不少于 32 个字符。启动日志会打印密钥指纹（SHA-256 前 8 位），可用于核对各节点密钥是否一致，日志不输出密钥明文。
- **缓存**：默认使用内存缓存；配置并连通 Redis 后会自动切换为 Redis 缓存（`windy.cache.type=auto`），多实例部署可通过 Redis 共享会话与计数。

### 6. 从源码构建（可选）

```shell
mvn clean package -DskipTests
```

可执行 jar 分别产出在 `windy-master/target`、`windy-client/target`、`windy-console/windy-starter/target`（启动脚本按 `windy-master*.jar`、`windy-client*.jar`、`windy-starter*.jar` 查找）。控制台前端静态资源内置于 `windy-console/windy-starter/src/main/resources/static/`。

### 7. 性能压测工具（可选）

`scripts/perf/cli.py` 提供测试数据批量生成与接口压测能力（Python 3；SQLite 模式只使用标准库，MySQL 模式需安装 `pymysql`）：

```shell
# 预览按 10 万条需求派生各表数据的计划（不写库）
python3 scripts/perf/cli.py seed --count 100000 --dry-run

# 查看可压测的功能维度
python3 scripts/perf/cli.py bench --list

# 对全部功能维度压测并统计 p80 / p95 / p99
python3 scripts/perf/cli.py bench --concurrency 4 --iterations 30
```

生成的数据主键均以 `perf-` 开头，可安全识别与清理，不会影响业务数据。

## 未来规划

- API 审核机制与 API 文档生成
- 生态集成：
  - 消息通知：对接三方系统消息通知机制（企业微信、钉钉、飞书等）
  - 三方系统对接：对接禅道、JIRA、PingCode 等 API，将三方系统数据同步至 Windy
  - 代码检查与覆盖率校验等
- 研发体系数字化：将组织战略拆分细化，全局查看战略落地情况
- AI 建设：
  - 通过 AI 分析研发体系数据，提供研发效率优化手段、梳理研发流程阻塞点等
  - AI 自动添加测试用例
- Ops 整合：引入监控体系，提供服务运行状态监控能力

## 加群交流

- [QQ 群（点击查看二维码）](https://github.com/user-attachments/assets/fdd78f13-30dd-4753-969d-116bddd0e5a8)
- [QQ 群（点击查看二维码）](https://github.com/user-attachments/assets/f88e5f84-213e-4ae4-ba38-9d4683d8559f)
