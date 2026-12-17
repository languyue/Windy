# Windy DDD 分层与模块设计原则

本文档约束 Windy 后端所有模块及后续功能修改。Windy 采用「轻量 DDD + 模块化单体」：不追求一次性拆成 COLA 多模块或事件溯源，但必须守住业务边界、依赖方向与分层职责。

## 1. 适用范围

适用于以下模块的全部新增与修改：

- `windy-contract`：唯一交互契约层：交互接口、交互结构体/只读视图、跨域事件、错误码与契约异常
- `windy-common`：公共工具与运行时支撑（通用工具、并发线程池、ID 生成、共享枚举/常量），不依赖 `windy-contract`
- `windy-domain`：领域模型、领域规则、仓储接口及基础设施实现
- `windy-remote`：交互契约的适配实现与运行态支撑（服务发现、远程调用通道、实例就绪判断、监控采集）
- `windy-console/windy-*`：各业务域的入站适配器与应用服务
- `windy-master`、`windy-client`：调度进程与任务执行进程
- `windy-arch-test`：架构守卫与领域规则测试

## 2. 模块边界与依赖方向

核心依赖方向：

```
interfaces（REST、事件入口、RPC）
        ↓
application（应用服务：用例编排、事务、DTO、错误组装）
        ↓
domain（BO/聚合、枚举、领域规则服务、领域事件、仓储接口）
        ↑
infrastructure（仓储实现、PO/Mapper、外部系统及跨上下文适配器）
```

模块级依赖：`windy-contract` 与 `windy-common` 各自独立、互不依赖；`windy-domain`、`windy-remote`、`windy-console/*`、`windy-master`、`windy-client` 依赖二者。`windy-contract` 负责所有交互契约，`windy-common` 只提供公共工具与运行时支撑。

模块职责：

| 模块 | 职责 | 约束 |
|---|---|---|
| `windy-contract` | 唯一交互契约层：交互接口、结构体/视图、跨域事件、错误码与契约异常、JSON 约定 | 顶层按功能分 `interaction`/`model`/`rpc`/`event`/`support` 五组，组内按业务能力分包，交互接口与结构体同包；不得使用 `port`/`adapter` 包名；必须自包含，不得依赖 common/domain/console |
| `windy-common` | 公共工具与运行时支撑：utils、concurrent、id、常量/枚举 | **不得依赖 `windy-contract`**；不承载跨域交互接口、事件或业务 BO；不得引入 Web/Boot/Eureka/Servlet 等 |
| `windy-domain` | `com.zj.domain.entity.bo.*`、`com.zj.domain.repository.*`、`com.zj.domain.service.*` 及基础设施实现 | 领域包不得依赖 `com.zj.infrastructure.*`、MyBatis、Web；持久化细节只能出现在 infrastructure 包 |
| `windy-remote` | 交互契约的适配实现：服务发现、远程调用通道、链路追踪、实例就绪与运行态采集 | 实现 contract 中的交互接口；可依赖 contract 与 common |
| `windy-console/windy-*` | 入站适配器 + 应用服务 | 只依赖仓储接口；不得访问 Mapper/PO；不得直接跨域写仓储 |
| `windy-master` / `windy-client` | 调度与执行 | 遵守表级唯一写 owner：master 不写配置域，console 不写运行态域，client 不连数据库 |
| `windy-arch-test` | ArchUnit 架构守卫、状态矩阵与 SQLite 迁移测试 | 新增分层或跨域依赖前先补/更新守卫规则 |

业务域边界按限界上下文收敛，跨上下文协作只允许通过 `windy-contract` 的交互接口与跨域事件，不得直接依赖其他域的仓储或领域服务。跨域依赖白名单由 `ArchitectureGuardTest` 固化，新增即失败。

### 2.1 契约包命名与放置约定

`windy-contract` 顶层按功能分为五组，避免所有业务包直接平铺在 `com.zj.contract` 下：

| 功能分组 | 包路径 | 内容 |
|---|---|---|
| 跨域交互契约 | `com.zj.contract.interaction.*` | 跨上下文交互接口与配套结构体/视图同包：`auth`、`codechange`、`discover`、`git`、`relation` |
| 共享交互结构体 | `com.zj.contract.model.*` | 跨进程/跨上下文传输的模型、配置与执行上下文：`dispatch`、`feature`（含 `exec`）、`generate`、`monitor`、`pipeline`（含 `node`）、`rpc`（RPC 报文、响应包装、状态视图、插件目录与命令，含 `command`）、`service` |
| 跨进程 RPC 契约 | `com.zj.contract.rpc` | 只放跨进程 RPC 接口（`IClientInvoker`、`IConsoleInvoker`、`IMasterApi`、`IMasterCallback`、`IMasterCommand`）；相关模型统一放在 `com.zj.contract.model.rpc` |
| 跨域事件 | `com.zj.contract.event` | 跨域事件及载荷（`event.payload`），例如 `CodeChangePublishedEvent`、`TaskExecutionNotifyEvent`（client 向 master 上报任务执行记录创建与状态变更） |
| 契约支撑 | `com.zj.contract.support` | 枚举（`support.enums`）、错误码与契约异常（`support.exception`）、JSON 约定（`support.json`）与参数转换 |

- 交互接口与其使用的结构体/视图同包，例如 `com.zj.contract.interaction.auth.IAuthService` 与 `UserDetail`、`com.zj.contract.interaction.git.IGitRepositoryHandler` 与 `GitAccessInfo`/`CommitMessage`、`com.zj.contract.interaction.codechange.ICodeChangeReader` 与 `CodeChangeView`；
- 新增契约先归入对应功能分组，再按业务能力建子包；不得把新包直接平铺在 `com.zj.contract` 根下；
- 不再使用 `port`、`adapter` 作为契约或公共工具包名；接口实现类留在提供方模块，例如 `CodeChangeReader` 在 `windy-pipeline`、`RelationTargetReader` 在 `windy-demand`、`IAuthService` 实现留在 `windy-auth`；
- `windy-common` 使用工具语义的包名：`com.zj.common.utils`、`com.zj.common.concurrent`、`com.zj.common.id` 等，不出现业务 BO、交互接口或事件。

## 3. 分层职责

### 3.1 接口/适配器层

- 负责 HTTP/RPC 协议、事件监听入口、DTO/VO 转换及基础入参校验；
- 不写业务规则、不直接更新状态、不访问 Mapper/PO。

### 3.2 应用服务层（`windy-console/windy-*`）

应用服务以「一个公开方法 = 一个用例」组织，负责：

1. 加载当前聚合/查询业务数据；
2. 调用领域规则服务或聚合行为完成业务校验；
3. 组织面向用户的批量错误信息（如条目名称列表）；
4. 控制 `@Transactional` 事务边界；
5. 调用仓储接口读写聚合；
6. DTO/BO 转换；
7. 事件监听及跨上下文交互接口调用（如 `ICodeChangeReader` 分支完成度判断）。

应用服务禁止：

- 在 Service 内硬编码状态迁移矩阵或终态判断；
- 绕过领域规则直接写状态仓储；
- 把完整用例逻辑和仓储写入继续转发给领域服务，导致应用服务空壳化；
- 把跨上下文交互接口注入领域服务。

### 3.3 领域层（`com.zj.domain.*`）

领域层只保留与用例无关的纯业务规则、状态策略和聚合校验：

- `StatusTransitionDomainService`：维护显式状态迁移矩阵，提供 `canTransit/assertCanTransit`，区分 `USER_UPDATE/BATCH_UPDATE` 与 `SYSTEM_PUSH/SYSTEM_PUBLISH`，同状态视为不变更放行；
- `BusinessStatusDomainService`：基于状态字典 `operate_type >= 2` 判定终态，提供 `isUnchangeable/checkEditable`；
- BO/聚合承载领域数据与可逐步增强的自身行为不变量；
- 领域服务使用纯 Java 编写，由 `com.zj.infrastructure.config.DomainServiceConfiguration` 统一注册为 Spring Bean。

领域服务禁止：

- 负责完整更新用例（查询 → 校验 → 写入仓储一键完成）；
- 直接注入 CommandRepository 写状态仓储；
- 使用 `@Transactional` 或任何 Spring/MyBatis/Web 注解；
- 监听事件或注入跨上下文交互接口（如 `ICodeChangeReader`）；
- 依赖 `com.zj.infrastructure.*`、PO、Mapper。

### 3.4 基础设施层（`com.zj.infrastructure.*`）

- 实现领域仓储接口、PO/Mapper；
- 实现外部系统与跨上下文适配器；
- 提供 Spring 配置、领域服务 Bean 装配；
- 不反向被领域包依赖。

## 4. 领域服务与应用服务的判定规则

修改代码前先判断逻辑归属：

| 问题 | 归属 |
|---|---|
| 这个状态/迁移/终态规则是否允许？ | 领域层（领域服务/聚合方法） |
| 这个用例先查什么、后调谁、如何事务提交？ | 应用服务 |
| 批量操作要返回哪些条目名称、如何拼错误提示？ | 应用服务 |
| 分支是否全部发布完成、调用哪个跨上下文接口？ | 应用服务/适配器层 |
| 数据字典 `operate_type >= 2` 是否终态？ | 领域层 |
| 状态仓储的读写与事务边界？ | 应用服务编排 + 仓储实现 |

核心判断：**领域层回答“业务上是否允许”，应用层回答“这个用例怎么完成”。**

## 5. 状态更新落地范式（现有实现示例）

### 5.1 人工更新（单聚合）

以 `DemandService.updateDemand`、`BugService.updateBug`、`IterationService.updateIteration`、`WorkTaskService.updateWorkTask` 为准：

1. 应用服务转换 DTO 并查询当前记录，不存在则抛对应 `NOT_EXIST` 异常；
2. 调用 `BusinessStatusDomainService.checkEditable` 做终态锁定；
3. 目标状态发生变化时调用 `StatusTransitionDomainService.assertCanTransit(..., USER_UPDATE)`；
4. 应用服务在 `@Transactional` 内调用仓储保存。

### 5.2 批量改状态

以 `WorkItemService.batchUpdateStatus` 为准：

1. 应用服务解析类型、校验参数并校验目标状态是否在状态字典中；
2. 查询条目，调用领域服务 `isUnchangeable`/`canTransit(..., BATCH_UPDATE)` 获取规则判定结果；
3. 应用服务组装不可变更/非法迁移的条目名称并抛出业务异常；
4. 应用服务在事务内调用仓储批量更新。

### 5.3 系统事件推进

以 `PublishEndService` 为准：

1. 事件监听位于应用服务，监听 `CodePushedEvent`/`CodeChangePublishedEvent`；
2. 应用服务使用 `ICodeChangeReader` 判断关联资源分支是否全部发布；
3. 调用 `StatusTransitionDomainService.assertCanTransit(..., SYSTEM_PUSH/SYSTEM_PUBLISH)` 校验系统动作；
4. 应用服务在 `@Transactional` 内批量更新需求、缺陷、工作任务仓储。

## 6. 编码风格与评审清单

- 包结构按业务域收敛；新增跨域依赖必须先通过 `windy-contract` 的交互接口或事件解耦，再登记白名单；契约与公共工具包中不得出现 `port`、`adapter` 命名；
- 领域层保持框架无感知；领域服务命名使用 `XxxDomainService`，仅表达规则/策略；
- 应用服务命名使用 `XxxService`，公开方法对应用例，事务边界在应用服务；
- 错误码与契约异常统一使用 `com.zj.contract.support.exception` 下的定义；单对象规则异常保持领域语义，批量条目错误列表由应用层组装；
- 领域规则变更必须补 `StatusTransitionMatrixTest` 等矩阵/规则单元测试；
- 分层、跨域、持久化边界变更必须通过 `ArchitectureGuardTest`；
- 涉及表结构或种子数据变更必须通过 `SqliteSchemaScriptTest`；
- 评审时重点检查：是否把完整用例搬进领域服务、领域服务是否写仓储、应用服务是否硬编码迁移规则、领域服务是否注入跨上下文接口或监听事件、common 是否反向依赖 contract。

## 7. 演进方向

- 当前保持轻量 DDD：聚合可逐步增强自身状态行为，规则继续集中在领域策略中；
- 跨聚合一致性、审计、异步流程复杂化时，再引入领域事件/Outbox 或 CQRS-lite，不提前引入事件溯源；
- 团队或业务域继续膨胀时，再按限界上下文拆分 Maven 模块或进程，继续由架构测试守护边界；
- 任何重构都遵循「应用服务编排、领域规则下沉、跨上下文契约隔离」的边界，不做一次性大拆大建。
