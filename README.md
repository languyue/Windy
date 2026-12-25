
# **Windy**

Windy是一款研发流程体系平台工具,支持服务代码变更管理，代码部署、用例编写、代码测试、流水线CI/CD扩展等特性。使用Windy你可以在最简化的资源的情况下，保证业务功能的正确性以及延续性(多次迭代的情况下，依然可以保证历史业务不受影响)。简单来说，windy覆盖了日常开发的整个生命周期，从代码构建、部署、测试、发布、上线都支持。

## 系统初始化
请参考使用文档完成系统初始化,主要完成系统配置即可, 详细内容请参考： [Windy使用文档](https://github.com/zhijianfree/Windy/wiki/Windy-%E4%BD%BF%E7%94%A8%E6%96%87%E6%A1%A3)

## 系统介绍视频
系统使用介绍视频列表: [前往B站查看视频](https://b23.tv/VfmGbSO)

视频中介绍以下操作步骤:
- Windy安装全过程
- 初始化
- 自动化用例使用
- 部署环境管理
- 流水线
- API管理
- 需求/缺陷管理

## 快速开始

快速开始只需 JDK 8 及以上（推荐 11）与 Linux/macOS 环境，数据库可以不安装。

### 1 选择存储模式（可选）

> 默认：SQLite 单机模式（零依赖）-首次使用推荐

不传数据库参数时，console 与 master 会共用本机 `~/.windy/windy.db`，首次启动自动建表并写入默认账号、菜单与默认流水线配置

- 面向单机体验：console 与 master 必须在同一台机器上，且只能有一个 master
- 数据文件为 `~/.windy/windy.db`
- `-Dwindy.db.sqlite.path=/绝对路径/windy.db` 可覆盖文件位置，`-Dwindy.db.sqlite.init=false` 可关闭启动时的自动建表

> 可选：MySQL（多机或生产环境）

请自行准备 MySQL 实例，创建数据库 **windy**（字符集 `utf8mb4`），然后下载 [windy.sql](https://github.com/languyue/Windy/blob/master/windy-console/windy-starter/src/main/resources/sql/windy.sql) 并导入：

```shell
mysql -h 数据库IP -P 数据库端口 -u 数据库用户 -p windy < windy.sql
```

### 2 启动Windy服务

Windy 使用 jar 部署（支持 SQLite 与 MySQL）：

请前往 [Windy发布页](https://github.com/languyue/Windy/releases) 下载需要的版本。

```shell
# 解压后进入windy目录，下面以 1.1.2 版本为例:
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
| 4 | MAVEN_PATH | client 流水线使用的 Maven 目录，默认 `/opt/windy-client/maven`，创建失败时回退到执行目录 |
| 5 | EUREKA_ZONE | 默认 `http://localhost:9888/eureka` |
| 6 | TOKEN_SECRET | 登录令牌密钥，见下方说明 |
| 7 | WINDY_SECRET_KEY | 敏感配置加密密钥（console 与 master 共用），见下方说明 |

启动后默认端口：console `9768`、master `9888`、client `8070`。


### 3 用浏览器打开console
```
http://localhost:9768
```
在浏览器中输入地址即可访问Windy，默认用户名/密码: windy/admin

> 默认账号首次登录会被强制要求修改密码（数据库只保存 BCrypt 摘要）。管理员重置用户密码后，该用户下次登录同样需要先改密。

![登录页](./doc/images/login.png)

### 4 认证与安全（可选）

- **登录凭证**：浏览器会话使用内置 JWT（`typ=WEB`，带过期时间与服务端会话校验），重新登录或修改密码后旧凭证立即失效；签名密钥 `TOKEN_SECRET` 优先读取环境变量或启动参数（也可用 `TOKEN_SECRET_FILE` 指定密钥文件），未配置时非生产环境自动生成并持久化到 `~/.windy/token.secret`，`prod` profile 下强制外部注入且长度不少于 32 个字符，否则拒绝启动，启动日志打印密钥指纹。升级后旧版本签发的 token 会全部失效，所有用户需重新登录一次。
- **单点登录**：在 `application.yaml` 的 `windy.sso.providers` 下配置 CAS 提供商后，登录页会自动展示对应入口；支持已绑定账号直接登录，以及按用户名自动绑定或自动开户。
- **API Token**：登录后可在「用户详情 → API Token」中创建供脚本或第三方系统调用的凭证（`wdy_` 开头，明文只在创建时展示一次，库内仅保存 SHA-256 摘要）。授权范围可选“跟随我的权限”或“指定资源”，并可随时吊销，吊销后立即失效。
- **敏感配置加密**：环境变量、访问令牌等敏感配置使用 AES-GCM 加密后落库，console 与 master 必须使用同一份密钥 `WINDY_SECRET_KEY`（可通过环境变量或第 7 个启动参数注入，也可用 `WINDY_SECRET_KEY_FILE` 指定密钥文件）；未配置时非生产环境自动生成并持久化到 `~/.windy/secret.key`，`prod` profile 下强制外部注入且长度不少于 32 个字符，否则拒绝启动。启动日志会打印密钥指纹（SHA-256 前 8 位），可用于核对各节点密钥是否一致，日志不输出密钥明文。

## 已支持功能
- 服务管理：
  - 服务配置管理，以及支持对接不同git平台(Github、gitlab、gitea)
  - api管理：管理业务所有的api、支持api生成二方包(jar)、支持第三方文件导入(postman、yapi)
- 流水线管理：
  - 支持变更分支管理: 代码分支可关联需求与缺陷，支持代码分支级别溯源。
  - 流水线:
    - 流水线默认集成了代码构建、人工审核、自动化用例、代码合并、代码部署等节点支撑研发质量功能。
    - 支持三种不同的流水线，根据实际情况使用: 自定义流水线(日常开发使用)，定时流水线(长运环境测试)、代码发布流水线(开发分支合入Master的功能)
  - 自定义流水线节点: 除了默认节点外，Windy流水线还支持通过HTTP的方式集成公司内部系统任务提高很大的扩展性，支持通过自定义节点的方式集成jenkins、触发内部的邮件服务等。
- 自动化用例管理：
  - 基于UI编排模版完成自动化测试，降低使用测试门槛和成本
  - 除常规Rest接口功能测试外，还可支持自定义插件完成中间件(mysql、redis、http、kafka等)数据校验
  - 支持服务级别用例以及e2e(端到端)的测试方式
  - 支持统一套测试用例覆盖不同的环境
- 需求缺陷管理：支持创建需求、缺陷以及迭代。
- 认证与权限：本地账号密码（BCrypt）、SSO（CAS）、用户级 API Token（scope 控制）与基于 RBAC 资源的统一鉴权。
- 支持SSH和Kubernetes部署
- 研发工具插件开发：提供研发工具(Idea、Vscode)的插件，面向开发者更友好。
- 指标体系：支持查看需求、缺陷、研发整体健康度指标分析

## 未来计划
- 支持api审核机制、支持api生成文档
- 生态集成:
    - 消息通知: 对接三方系统消息通知机制(企业微信、钉钉、飞书等)
    - 三方系统对接: 对接阐道、JIRA、PingCode等api，将三方系统数据同步至Windy中。
    - 代码检查、以及覆盖率校验等
- 战略规划：通过研发体系数据化能力，将组织战略拆分细化能全局查看战略落地情况
- AI建设:
    - 通过AI分析研发体系数据，提供优化研发效率手段、梳理研发流程阻塞点等
    - AI自动添加测试用例

## 架构设计
![整体设计](./doc/images/design.png)

## 加群交流
<img src="https://github.com/user-attachments/assets/fdd78f13-30dd-4753-969d-116bddd0e5a8" alt="QQ群" width="220px" />

<img src="https://github.com/user-attachments/assets/f88e5f84-213e-4ae4-ba38-9d4683d8559f" alt="QQ群" width="220px" />


