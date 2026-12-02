# Windy 前端视觉改造需求 · Phase 1（暗色科技风）

> 使用方式：在 `windy-ui` 工作区的会话里整份贴上本文档，指令「按文档实施 Phase 1，完成后跑 npm run build 验证」。
> 本文档是决策完整的：令牌取值、布局尺寸、文件清单、验收标准都已确定，实施方不需要再做设计决策。

---

## 一、背景

`windy-ui` 当前视觉停留在 Element UI 官方 demo 水平，观感"内部工具"而非"平台产品"。根因不是组件库，是缺了三层东西：设计令牌、布局范式、页面范式组件。

已量化的现状：

| 问题 | 数据 |
|---|---|
| 顶部横向菜单，配色 `#545c64` + `#ffd04b`（Element 官方示例配色），宽度写死 900px | `src/views/layout.vue` |
| 无全局样式体系，`html/body` 重置寄生在 layout.vue（登录页不在 Layout 内，拿不到） | 项目无 `src/styles/` 目录 |
| 信息密度过低，控件全用最小尺寸 | `size="mini"` 出现 343 次 |
| 页面无容器，表格表单裸贴白底 | `.el-main { padding: 0 }` |
| 详情类页面用 70% 宽弹窗 | `el-dialog` 55 处，`el-drawer` 仅 3 处 |

本次目标：用**纯 CSS 变量**建立设计系统，把视觉拉到"科技感平台"档位。不换组件库、不升 Vue 3、不新增 npm 依赖。

---

## 二、本期范围

**做：**
1. 新增 `src/styles/` 设计令牌 + 全局基础样式 + Element UI 暗色覆盖层
2. 重构 `layout.vue`：顶部横向菜单 → 左侧可折叠导航 + 顶栏面包屑
3. 重做登录页：暗色玻璃拟态
4. 新增 3 个范式组件：`page-header`、`data-card`、菜单配置 `lib/menu.js`
5. 服务列表页改造为样板页（模板 + 样式，业务逻辑零改动）

**不做：**
- 不改任何业务逻辑、接口调用、路由、权限码
- 不新增 npm 依赖，不改 webpack / babel 配置
- 不改造其余 20+ 页面（它们会自动继承暗色全局样式，观感统一但细节待 P1 优化）
- 不做暗色/亮色切换（本期只有暗色，但令牌结构预留）

---

## 三、硬性约束

1. **技术栈冻结**：Vue 2.6.11 + Element UI 2.15.6 + vue-cli 4 + less 4.2。禁止升级依赖。
2. **颜色零硬编码**：所有色值必须来自 `tokens.less` 的 CSS 变量。组件、页面样式里不允许出现 `#xxx` / `rgba()` 字面量（`tokens.less` 本身和阴影除外）。
3. **必须用 CSS 变量而非 SCSS/Less 变量**：将来迁移 Vue 3 时，`tokens.less` 要能原样搬走。Less 变量只在编译期生效，无法跨库复用。
4. **不得覆盖用户已有改动**：`src/views/user/login.vue` 当前有未提交修改（含 SSO 登录逻辑），只允许改 `<template>` 和 `<style>`，`<script>` 一行不动。
5. **权限指令保留**：`v-auth` 指令（`src/lib/direction.js`）不修改；其他页面继续用它。

---

## 四、设计令牌

新建 `src/styles/tokens.less`，内容如下（**完整照抄**）：

```less
/*
 * 设计令牌（暗色科技风）
 * 全站视觉取值的唯一来源。组件与页面只引用变量，不写死色值。
 */
:root {
  /* 背景：层级越靠上越亮，靠明度差制造"浮起" */
  --wd-bg-root: #060a12;
  --wd-bg: #0a101c;
  --wd-surface: #101a2b;
  --wd-surface-2: #16233a;
  --wd-surface-3: #1c2c48;

  /* 描边 */
  --wd-border: #1c2942;
  --wd-border-strong: #2a3d61;

  /* 品牌色：主蓝 + 辅助青 */
  --wd-brand: #3b82f6;
  --wd-brand-hover: #60a5fa;
  --wd-brand-cyan: #22d3ee;
  --wd-brand-soft: rgba(59, 130, 246, 0.14);
  --wd-brand-glow: rgba(59, 130, 246, 0.35);

  /* 语义色 */
  --wd-success: #34d399;
  --wd-warning: #fbbf24;
  --wd-danger: #f87171;
  --wd-info: #94a3b8;

  /* 文本层级 */
  --wd-text-1: #e6edf9;
  --wd-text-2: #9fb0cc;
  --wd-text-3: #6b7f9e;

  /* 圆角 */
  --wd-radius: 14px;
  --wd-radius-sm: 8px;
  --wd-radius-xs: 6px;

  /* 间距梯度（4px 栅格） */
  --wd-s1: 4px;
  --wd-s2: 8px;
  --wd-s3: 12px;
  --wd-s4: 16px;
  --wd-s5: 24px;
  --wd-s6: 32px;

  /* 阴影 */
  --wd-shadow: 0 1px 2px rgba(0, 0, 0, 0.3), 0 16px 32px -20px rgba(0, 0, 0, 0.9);
  --wd-shadow-pop: 0 12px 32px -8px rgba(0, 0, 0, 0.75);

  /* 布局骨架 */
  --wd-aside-width: 232px;
  --wd-aside-width-collapsed: 68px;
  --wd-topbar-height: 56px;

  /* 等宽字体：ID / 版本号 / 代码 */
  --wd-font-mono: 'SFMono-Regular', 'JetBrains Mono', Consolas,
    'Liberation Mono', Menlo, monospace;
}
```

---

## 五、文件变更清单

**新增：**

```
src/styles/tokens.less          设计令牌
src/styles/base.less            重置 + 背景 + 滚动条 + 页面骨架 + 路由过渡
src/styles/element.less         Element UI 暗色覆盖层
src/styles/index.less           统一入口
src/lib/menu.js                 侧边栏菜单配置
src/components/page-header.vue  页面标题区
src/components/data-card.vue    卡片容器
```

> 注意：`src/styles/tokens.less` 目前已存在一个 9 字节的占位文件，直接覆盖。

**修改：**

```
src/main.js                     引入 styles + ElementUI 默认 size 改 small
src/views/layout.vue            整体重构（保留 el-drawer 监控抽屉与 handleSelect 行为）
src/views/user/login.vue        仅改 template + style
src/views/service/service.vue   仅改 template 顶部区域 + style + 注册两个组件
```

---

## 六、全局基础样式

新建 `src/styles/base.less`，内容如下（**完整照抄**）：

```less
*,
*::before,
*::after {
  box-sizing: border-box;
}

html,
body,
#app {
  height: 100%;
  margin: 0;
  padding: 0;
}

body {
  color: var(--wd-text-1);
  font-family: 'Helvetica Neue', Helvetica, 'PingFang SC', 'Hiragino Sans GB',
    'Microsoft YaHei', '微软雅黑', Arial, sans-serif;
  font-size: 14px;
  line-height: 1.55;
  background-color: var(--wd-bg);
  /* 极光背景：低透明度径向渐变，替代背景图，不拖慢首屏 */
  background-image: radial-gradient(
      1100px 520px at 12% -8%,
      rgba(59, 130, 246, 0.16),
      transparent 62%
    ),
    radial-gradient(900px 480px at 88% -6%, rgba(34, 211, 238, 0.1), transparent 58%),
    radial-gradient(700px 420px at 50% 110%, rgba(99, 102, 241, 0.1), transparent 60%);
  background-attachment: fixed;
  background-repeat: no-repeat;
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
}

::selection {
  color: #fff;
  background: rgba(59, 130, 246, 0.45);
}

::-webkit-scrollbar {
  width: 8px;
  height: 8px;
}
::-webkit-scrollbar-track {
  background: transparent;
}
::-webkit-scrollbar-thumb {
  background: var(--wd-surface-3);
  border-radius: 8px;
}
::-webkit-scrollbar-thumb:hover {
  background: var(--wd-border-strong);
}
::-webkit-scrollbar-corner {
  background: transparent;
}

/* 页面骨架：所有业务页统一放在 .page 里 */
.page {
  display: flex;
  flex-direction: column;
  gap: var(--wd-s4);
  padding: var(--wd-s5);
  min-height: 100%;
}

/* 卡片内的工具条（查询条件、批量操作） */
.toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--wd-s3);
  padding: var(--wd-s3) var(--wd-s5);
  border-bottom: 1px solid var(--wd-border);
}

.toolbar__form {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--wd-s3);
}
.toolbar__form .el-form-item {
  margin: 0;
}

/* 表格底部分页区 */
.pager {
  display: flex;
  justify-content: flex-end;
  padding: var(--wd-s3) var(--wd-s5);
}

.text-mono {
  font-family: var(--wd-font-mono);
}
.text-muted {
  color: var(--wd-text-3);
}

/* 路由切换过渡 */
.page-fade-enter-active,
.page-fade-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
}
.page-fade-enter {
  opacity: 0;
  transform: translateY(6px);
}
.page-fade-leave-to {
  opacity: 0;
}

@media (prefers-reduced-motion: reduce) {
  .page-fade-enter-active,
  .page-fade-leave-active {
    transition: none;
  }
}
```

新建 `src/styles/index.less`：

```less
@import './tokens.less';
@import './base.less';
@import './element.less';
```

---

## 七、Element UI 暗色覆盖层

新建 `src/styles/element.less`。原则：**只覆盖项目实际用到的组件**，**全局生效（不加 scoped）**，因为 `el-select` 下拉、`el-dropdown-menu`、`el-picker-panel`、`el-tooltip` 等都挂在 `body` 上。

### 7.1 必须覆盖的组件清单

| 组件 | 关键选择器 | 目标值 |
|---|---|---|
| 按钮 | `.el-button` | 默认底色 `--wd-surface-2`、描边 `--wd-border-strong`、文字 `--wd-text-2`、圆角 `--wd-radius-sm`；hover 文字转 `--wd-text-1`、描边 `--wd-brand` |
| 主按钮 | `.el-button--primary` | `linear-gradient(135deg,#3b82f6,#2563eb)`、无描边、`box-shadow: 0 4px 14px -6px var(--wd-brand-glow)`；hover 提亮到 `--wd-brand-hover` |
| 危险按钮 | `.el-button--danger` | 同结构，`--wd-danger` |
| plain 按钮 | `.is-plain` | 透明底 + 语义色描边 + 语义色文字 |
| 禁用态 | `.el-button.is-disabled` | `opacity: .45` |
| 输入框 | `.el-input__inner`、`.el-textarea__inner` | 底色 `--wd-surface-2`、描边 `--wd-border-strong`、文字 `--wd-text-1`、placeholder `--wd-text-3`；focus 描边 `--wd-brand` + `box-shadow: 0 0 0 3px var(--wd-brand-soft)` |
| 输入框图标 | `.el-input__icon`、`.el-input__prefix`、`.el-input__suffix` | 颜色 `--wd-text-3` |
| 表单标签 | `.el-form-item__label` | `--wd-text-2`、13px |
| 下拉面板 | `.el-select-dropdown`、`.el-select-dropdown__item` | 底色 `--wd-surface`、描边 `--wd-border`、阴影 `--wd-shadow-pop`；item hover `--wd-surface-2`，选中 `--wd-brand-soft` + `--wd-brand-hover` |
| 日期面板 | `.el-picker-panel`、`.el-date-table td` | 同下拉面板；今天/选中 `--wd-brand` |
| 自动补全 | `.el-autocomplete-suggestion li` | 同下拉 item |
| 表格 | `.el-table` | 底色透明、文字 `--wd-text-1`；`::before` 线改 `--wd-border` |
| 表头 | `.el-table th.el-table__cell` | 底色 `--wd-surface-2`、文字 `--wd-text-2`、`font-weight: 500`、下边线 `--wd-border` |
| 单元格 | `.el-table td.el-table__cell` | 下边线 `--wd-border` |
| 行悬停 | `.el-table__body tr:hover > td.el-table__cell` | `--wd-surface-2 !important` |
| 斑马纹 | `.el-table--striped .el-table__row--striped td` | `rgba(255,255,255,.02)` |
| 空数据 | `.el-table__empty-text` | `--wd-text-3` |
| 固定列 | `.el-table__fixed-right::before`、`.el-table__fixed::before` | `--wd-border` |
| 分页 | `.el-pagination` | 按钮底色 `--wd-surface-2`、文字 `--wd-text-2`；`.is-active` 用 `--wd-brand`；`.el-pagination__total` 用 `--wd-text-3` |
| 标签页 | `.el-tabs__item` | `--wd-text-2`；`.is-active` 用 `--wd-brand-hover`；`.el-tabs__nav-wrap::after` 改 `--wd-border`；`.el-tabs--border-card` 去白底、改 `--wd-surface` + `--wd-border` |
| 标签 | `.el-tag` | 底 `--wd-brand-soft`、描边 `rgba(59,130,246,.3)`、文字 `--wd-brand-hover`；`--success/--danger/--warning/--info` 各按语义色做同结构暗底 |
| 对话框 | `.el-dialog` | 底 `--wd-surface`、描边 `--wd-border`、圆角 `--wd-radius`、阴影 `--wd-shadow-pop`；`.el-dialog__title` 用 `--wd-text-1`；`.el-dialog__wrapper` 遮罩 `rgba(3,7,14,.72)` |
| 抽屉 | `.el-drawer` | 同对话框；`.el-drawer__header` 底 `--wd-surface`、文字 `--wd-text-1`、下边线 `--wd-border` |
| 下拉菜单 | `.el-dropdown-menu` | 底 `--wd-surface`、描边 `--wd-border`；`.el-dropdown-menu__item:hover` 底 `--wd-surface-2`、文字 `--wd-text-1`；`.divided::before` 线改 `--wd-border` |
| 提示气泡 | `.el-tooltip__popper.is-dark` | 底 `#1c2c48`、文字 `--wd-text-1` |
| 弹出框 | `.el-popover` | 底 `--wd-surface`、描边 `--wd-border`、阴影 `--wd-shadow-pop` |
| 消息 | `.el-message`、`.el-message-box`、`.el-notification` | 底 `--wd-surface`、描边 `--wd-border`、文字 `--wd-text-1`；`.el-message-box__title`、`__content` 同步 |
| 面包屑 | `.el-breadcrumb__inner`、`__separator` | `--wd-text-3`；最后一项 `--wd-text-2` |
| 分割线 | `.el-divider`、`.el-divider__text` | 线 `--wd-border`；文字底 `--wd-bg` + `--wd-text-3` |
| 折叠面板 | `.el-collapse`、`.el-collapse-item__header` | 底透明；header 底 `--wd-surface-2`、文字 `--wd-text-2`、线 `--wd-border` |
| 树 | `.el-tree` | 底透明、文字 `--wd-text-2`；`.is-current > .el-tree-node__content` 用 `--wd-brand-soft` |
| 描述列表 | `.el-descriptions__body`、`.el-descriptions-item__label` | 底 `--wd-surface`、label `--wd-surface-2` + `--wd-text-3`，content `--wd-text-1` |
| 单选/复选 | `.el-radio__label`、`.el-checkbox__label` | `--wd-text-2`；未选中描边 `--wd-border-strong`；选中 `--wd-brand` |
| 开关 | `.el-switch` | 关闭态底色 `--wd-surface-3` |
| 评分 | `.el-rate__icon` | 未选中 `--wd-surface-3` |
| 上传 | `.el-upload-dragger` | 底 `--wd-surface-2`、虚线边 `--wd-border-strong` |
| 加载遮罩 | `.el-loading-mask` | 底 `rgba(10,16,28,.72)`；`.el-loading-spinner .path` 描边 `--wd-brand` |
| 空状态 | `.el-empty` | `.el-empty__image` 用 `opacity:.45; filter: grayscale(1) brightness(1.6)`；description `--wd-text-3` |
| 徽标 | `.el-badge__content` | 底 `--wd-danger`、无描边 |
| 链接 | `.el-link` | `--wd-brand-hover` |

### 7.2 写法示例（照这个模式写其余组件）

```less
.el-button {
  border-radius: var(--wd-radius-sm);
  background: var(--wd-surface-2);
  border-color: var(--wd-border-strong);
  color: var(--wd-text-2);

  &:hover,
  &:focus {
    background: var(--wd-surface-3);
    border-color: var(--wd-brand);
    color: var(--wd-text-1);
  }
}

.el-button--primary {
  background: linear-gradient(135deg, #3b82f6, #2563eb);
  border-color: transparent;
  color: #fff;
  box-shadow: 0 4px 14px -6px var(--wd-brand-glow);

  &:hover,
  &:focus {
    background: linear-gradient(135deg, #60a5fa, #3b82f6);
    border-color: transparent;
    color: #fff;
  }
}

.el-input__inner,
.el-textarea__inner {
  background-color: var(--wd-surface-2);
  border-color: var(--wd-border-strong);
  color: var(--wd-text-1);

  &::placeholder {
    color: var(--wd-text-3);
  }

  &:hover {
    border-color: var(--wd-border-strong);
  }

  &:focus {
    border-color: var(--wd-brand);
    box-shadow: 0 0 0 3px var(--wd-brand-soft);
  }
}

.el-table {
  background-color: transparent;
  color: var(--wd-text-1);

  &::before {
    background-color: var(--wd-border);
  }

  th.el-table__cell {
    background-color: var(--wd-surface-2);
    color: var(--wd-text-2);
    font-weight: 500;
    border-bottom-color: var(--wd-border);
  }

  td.el-table__cell {
    border-bottom-color: var(--wd-border);
  }

  .el-table__body tr:hover > td.el-table__cell {
    background-color: var(--wd-surface-2) !important;
  }

  &__empty-text {
    color: var(--wd-text-3);
  }
}

.el-dialog {
  background: var(--wd-surface);
  border: 1px solid var(--wd-border);
  border-radius: var(--wd-radius);
  box-shadow: var(--wd-shadow-pop);

  &__title {
    color: var(--wd-text-1);
  }
}

.el-dialog__wrapper {
  background: rgba(3, 7, 14, 0.72);
}
```

**注意两个坑：**
1. `el-table` 的 `th` 在 2.15 里有 `.el-table__cell` 类，选择器要带上，否则底色覆盖不掉。
2. 表格行悬停必须加 `!important`，因为 theme-chalk 用了内联级别的高优先级组合。

---

## 八、逐文件实施说明

### 8.1 `src/main.js`

```js
import Vue from 'vue'
import App from './App.vue'
import ElementUI from 'element-ui'
import 'element-ui/lib/theme-chalk/index.css'
import './styles/index.less'          // 必须放在 element css 之后，否则被覆盖
import store from './store/index'
import router from './router/index'
import utils from './lib/utils'
import VuePipeline from 'vue-pipeline'
import './lib/filter'
import Contextmenu from 'vue-contextmenujs'
import './lib/direction'

Vue.use(Contextmenu)
Vue.prototype.$utils = utils
Vue.use(ElementUI, { size: 'small' })   // 全局默认密度 mini → small
Vue.use(VuePipeline)
// ... 其余不变
```

说明：`Vue.use(ElementUI, { size: 'small' })` 把全局默认控件尺寸从 `mini`（28px）提到 `small`（32px）。**已显式写 `size="mini"` 的 343 处不受影响**，本期不批量替换。

### 8.2 `src/lib/menu.js`

新建，内容如下（**完整照抄**，权限码与现状严格一致）：

```js
/*
 * 侧边栏菜单配置。
 * auth 与 router/index.js 中的 auth 码保持一致；权限的最终裁决仍在后端，
 * 这里只负责渲染，避免 17 个菜单项在模板里重复手写。
 */
export default [
  {
    key: 'workspace',
    title: '工作空间',
    auth: 'm10015',
    items: [
      { key: 'workbench', label: '个人工作台', icon: 'el-icon-s-home', path: '/workbench', auth: 'm10000' },
      { key: 'space', label: '空间', icon: 'el-icon-suitcase', path: '/space', auth: 'm10001' },
      {
        key: 'plugin',
        label: 'IDEA 插件',
        icon: 'el-icon-download',
        external: 'https://plugins.jetbrains.com/plugin/25539-windy/versions?noRedirect=true',
      },
    ],
  },
  {
    key: 'service',
    title: '服务管理',
    auth: 'm10016',
    items: [
      { key: 'service-list', label: '服务列表', icon: 'el-icon-s-platform', path: '/', auth: 'm10002' },
      { key: 'service-api', label: 'API 管理', icon: 'el-icon-connection', path: '/service/resource', auth: 'm10003' },
    ],
  },
  {
    key: 'pipeline',
    title: '流水线管理',
    auth: 'm10017',
    items: [
      { key: 'code-change', label: '变更列表', icon: 'el-icon-s-order', path: '/code/change', auth: 'm10004' },
      { key: 'pipeline-list', label: '流水线', icon: 'el-icon-share', path: '/pipeline', auth: 'm10005' },
      { key: 'pipe-action', label: '流水线节点', icon: 'el-icon-coin', path: '/pipe/action', auth: 'm10006' },
    ],
  },
  {
    key: 'case',
    title: '用例管理',
    auth: 'm10018',
    items: [
      { key: 'case', label: '功能用例', icon: 'el-icon-document-checked', path: '/case', auth: 'm10007' },
      { key: 'e2e', label: 'E2E 测试', icon: 'el-icon-guide', path: '/e2e', auth: 'm10008' },
      { key: 'template', label: '模版管理', icon: 'el-icon-tickets', path: '/template', auth: 'm10009' },
      { key: 'task', label: '任务管理', icon: 'el-icon-s-order', path: '/task', auth: 'm10010' },
    ],
  },
  {
    key: 'system',
    title: '系统管理',
    auth: 'm10019',
    items: [
      { key: 'system', label: '系统配置', icon: 'el-icon-s-tools', path: '/system', auth: 'm10011' },
      { key: 'rbac', label: '组织权限管理', icon: 'el-icon-s-check', path: '/rbac', auth: 'm10012' },
      { key: 'env', label: '环境管理', icon: 'el-icon-place', path: '/env', auth: 'm10013' },
      { key: 'monitor', label: '监控', icon: 'el-icon-monitor', path: '/monitor', auth: 'm10014', drawer: 'monitor' },
    ],
  },
  {
    key: 'metrics',
    title: '',
    items: [
      { key: 'metrics-demand', label: '效能', icon: 'el-icon-data-line', path: '/metrics/demand', auth: 'm10011' },
    ],
  },
]
```

> 说明：`/metrics/demand` 的权限码现状就是 `m10011`（与系统配置相同），疑似历史笔误，**本期保持原样**，不要擅自改成 `m10015`，否则会改变现有可见性。

### 8.3 `src/components/page-header.vue`

新建。结构：

```vue
<template>
  <div class="page-header">
    <div class="page-header__main">
      <div class="page-header__title-row">
        <h1 class="page-header__title">{{ title }}</h1>
        <slot name="title-extra"></slot>
      </div>
      <p v-if="description" class="page-header__desc">{{ description }}</p>
    </div>
    <div v-if="$slots.actions" class="page-header__actions">
      <slot name="actions"></slot>
    </div>
  </div>
</template>

<script>
export default {
  name: 'PageHeader',
  props: {
    title: { type: String, required: true },
    description: { type: String, default: '' },
  },
}
</script>
```

样式要求（scoped）：
- 容器 `display:flex; justify-content:space-between; align-items:flex-end; gap:16px;`
- 标题 `20px / 600 / --wd-text-1`，`margin:0`，`letter-spacing:.2px`
- 描述 `13px / --wd-text-3`，`margin:6px 0 0`
- 操作区 `display:flex; gap:8px; flex-shrink:0`

### 8.4 `src/components/data-card.vue`

新建。结构：

```vue
<template>
  <section class="data-card" :class="{ 'is-flush': flush }">
    <header v-if="title || $slots.header || $slots.actions" class="data-card__head">
      <div class="data-card__title-wrap">
        <slot name="header">
          <span class="data-card__title">{{ title }}</span>
          <span v-if="subtitle" class="data-card__subtitle">{{ subtitle }}</span>
        </slot>
      </div>
      <div v-if="$slots.actions" class="data-card__actions">
        <slot name="actions"></slot>
      </div>
    </header>
    <div class="data-card__body"><slot></slot></div>
  </section>
</template>

<script>
export default {
  name: 'DataCard',
  props: {
    title: { type: String, default: '' },
    subtitle: { type: String, default: '' },
    // flush: 内容贴边（表格类），body 不加内边距
    flush: { type: Boolean, default: false },
  },
}
</script>
```

样式要求（scoped）：
- 容器：`background: var(--wd-surface); border: 1px solid var(--wd-border); border-radius: var(--wd-radius); box-shadow: var(--wd-shadow); overflow: hidden;`
- 头部：`height:52px; padding:0 20px; display:flex; align-items:center; justify-content:space-between; border-bottom:1px solid var(--wd-border);`
- 标题 `14px/600/--wd-text-1`，副标题 `12px/--wd-text-3`，与标题间距 8px
- body 默认 `padding: 20px`；`.is-flush .data-card__body { padding: 0 }`

### 8.5 `src/views/layout.vue`（重构）

**保留不动：** `getUserMenus()`、`handleSelect()` 的 plugin 外链与 `/monitor` 抽屉逻辑、`handleClick()` 的登出/个人信息、`el-drawer` + `monitor` 组件。

**结构改为：**

```vue
<template>
  <div class="app-shell" :class="{ 'is-collapsed': collapsed }">
    <!-- 左侧导航 -->
    <aside class="app-aside">
      <div class="app-brand">
        <img class="app-brand__logo" :src="logoUrl" alt="Windy" />
        <span v-show="!collapsed" class="app-brand__text">Windy<span class="app-brand__dot">.</span></span>
      </div>

      <nav class="app-nav">
        <div v-for="group in menuGroups" :key="group.key" class="app-nav__group">
          <p v-if="group.title && !collapsed" class="app-nav__caption">{{ group.title }}</p>
          <span v-else-if="!group.title && !collapsed" class="app-nav__gap"></span>
          <el-tooltip
            v-for="item in group.items"
            :key="item.key"
            :content="item.label"
            placement="right"
            :disabled="!collapsed"
          >
            <a class="app-nav__item" :class="{ 'is-active': isActive(item) }" @click="handleSelect(item)">
              <i class="app-nav__icon" :class="item.icon"></i>
              <span v-show="!collapsed" class="app-nav__label">{{ item.label }}</span>
            </a>
          </el-tooltip>
        </div>
      </nav>

      <div class="app-aside__footer" @click="collapsed = !collapsed">
        <i :class="collapsed ? 'el-icon-s-unfold' : 'el-icon-s-fold'"></i>
        <span v-show="!collapsed">收起菜单</span>
      </div>
    </aside>

    <!-- 主区域 -->
    <div class="app-body">
      <header class="app-topbar">
        <el-breadcrumb separator="/" class="app-breadcrumb">
          <el-breadcrumb-item :to="{ path: '/' }">
            <i class="el-icon-s-home"></i>
          </el-breadcrumb-item>
          <el-breadcrumb-item v-for="(crumb, i) in breadcrumb" :key="i">{{ crumb }}</el-breadcrumb-item>
        </el-breadcrumb>

        <div class="app-topbar__actions">
          <a class="app-topbar__link" href="https://github.com/languyue/Windy" target="_blank" rel="noopener">
            <img src="../assets/github-mark.svg" width="18" height="18" alt="GitHub" />
          </a>
          <el-divider direction="vertical"></el-divider>
          <el-dropdown trigger="click" @command="handleClick">
            <span class="app-user">
              <span class="app-user__avatar">{{ avatarText }}</span>
              <span class="app-user__name">{{ user.nickName || user.userName || '未登录' }}</span>
              <i class="el-icon-arrow-down app-user__caret"></i>
            </span>
            <el-dropdown-menu slot="dropdown">
              <el-dropdown-item command="profile" icon="el-icon-user">个人信息</el-dropdown-item>
              <el-dropdown-item command="logout" icon="el-icon-switch-button" divided>退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </el-dropdown>
        </div>
      </header>

      <main class="app-main">
        <transition name="page-fade" mode="out-in">
          <router-view></router-view>
        </transition>
      </main>
    </div>

    <el-drawer title="节点监控" :visible.sync="showDrawer" direction="rtl" size="72%" custom-class="app-drawer">
      <monitor />
    </el-drawer>
  </div>
</template>
```

**新增 data：** `collapsed: false`

**新增 computed：**

```js
menuGroups() {
  const rbac = this.$store.state.rbacList || []
  // rbac 为空（尚未加载）时全部展示，与 v-auth 指令的既有行为保持一致
  const allow = (code) => rbac.length === 0 || !code || rbac.includes(code)
  return menuList
    .filter((g) => allow(g.auth))
    .map((g) => ({ ...g, items: g.items.filter((i) => allow(i.auth)) }))
    .filter((g) => g.items.length > 0)
},
breadcrumb() {
  const hit = menuList
    .flatMap((g) => (g.title ? g.items.map((i) => ({ ...i, group: g.title })) : g.items.map((i) => ({ ...i, group: '' }))))
    .find((i) => i.path === this.$route.path)
  if (!hit) return this.$route.name ? [this.$route.name] : []
  return hit.group ? [hit.group, hit.label] : [hit.label]
},
avatarText() {
  const name = this.user.nickName || this.user.userName || ''
  return name ? name.charAt(0).toUpperCase() : 'U'
},
```

**新增 methods：**

```js
isActive(item) {
  return item.path === this.$route.path
},
```

**`handleSelect` 改为接收 item：**

```js
handleSelect(item) {
  if (item.external) {
    window.open(item.external, '_blank')
    return
  }
  if (item.drawer === 'monitor') {
    this.showDrawer = true
    return
  }
  if (item.path === this.$route.path) return   // 避免重复导航报错
  this.$router.push({ path: item.path })
},
```

**尺寸规范（scoped 样式）：**

| 元素 | 规范 |
|---|---|
| `.app-shell` | `display:flex; height:100vh; overflow:hidden;` |
| `.app-aside` | 宽 `var(--wd-aside-width)`，折叠时 `var(--wd-aside-width-collapsed)`；`background:linear-gradient(180deg,#0b1322,#080e19)`；`border-right:1px solid var(--wd-border)`；`transition:width .22s ease`；`flex-shrink:0; display:flex; flex-direction:column;` |
| `.app-brand` | 高 `var(--wd-topbar-height)`；`padding:0 16px`；flex 居中；logo `height:26px`；文字 `16px/600`，`letter-spacing:.5px`；`.app-brand__dot` 用 `--wd-brand-cyan` |
| `.app-nav` | `flex:1; overflow-y:auto; padding:8px 0;` |
| `.app-nav__caption` | `11px`、`letter-spacing:.08em`、`--wd-text-3`、`padding:12px 20px 6px`、`margin:0` |
| `.app-nav__item` | 高 `38px`；`margin:2px 10px`；`border-radius:var(--wd-radius-sm)`；`padding:0 12px`；`display:flex; align-items:center; gap:10px`；`font-size:13.5px`；`color:var(--wd-text-2)`；`cursor:pointer`；`user-select:none`；`transition:background .16s ease,color .16s ease` |
| `.app-nav__item:hover` | `background:rgba(255,255,255,.045)`；文字 `--wd-text-1` |
| `.app-nav__item.is-active` | 文字 `#fff`；`background:linear-gradient(90deg,rgba(59,130,246,.24),rgba(34,211,238,.08))`；`box-shadow:inset 0 0 0 1px rgba(59,130,246,.28)` |
| `.is-active::before` | `content:''`；`position:absolute; left:-10px; top:50%; transform:translateY(-50%)`；宽 `3px` 高 `18px`；`border-radius:0 3px 3px 0`；`background:linear-gradient(180deg,var(--wd-brand),var(--wd-brand-cyan))`；`box-shadow:0 0 12px var(--wd-brand-glow)` |
| `.app-nav__icon` | `font-size:16px`；默认 `--wd-text-3`；`.is-active` 内 `--wd-brand-hover` |
| `.app-aside__footer` | 高 `44px`；`border-top:1px solid var(--wd-border)`；`color:var(--wd-text-3)`；`font-size:12px`；`cursor:pointer`；flex 居中 gap 8px；hover 文字 `--wd-text-1` |
| `.app-body` | `flex:1; display:flex; flex-direction:column; min-width:0;` |
| `.app-topbar` | 高 `var(--wd-topbar-height)`；`padding:0 24px`；`display:flex; align-items:center; justify-content:space-between`；`background:rgba(10,16,28,.72)`；`backdrop-filter:blur(10px)`；`border-bottom:1px solid var(--wd-border)`；`flex-shrink:0` |
| `.app-breadcrumb` | `font-size:13px` |
| `.app-user` | `display:flex; align-items:center; gap:8px; cursor:pointer; font-size:13px; color:var(--wd-text-2)` |
| `.app-user__avatar` | `26px` 圆形；`background:linear-gradient(135deg,var(--wd-brand),var(--wd-brand-cyan))`；`color:#fff`；`font-size:12px`；居中 |
| `.app-main` | `flex:1; overflow-y:auto; min-height:0;` |

**删除** 原 `.el-container/.el-main/.title-menu/.header/.logo-box/.user-icon/.github-icon` 等样式，以及原 `<style>` 里对 `html/body/#app` 的重置（已移入 `base.less`）。

### 8.6 `src/views/user/login.vue`（仅 template + style）

**`<script>` 完全不动**，必须保留：`loginForm`、`login()`、`ssoProviders`、`ssoLogin()`、`consoleVersion`、`@keyup.enter.native="login"`、`show-password`、`:loading="isLoading"`。

**布局：左右分栏**
- 全屏容器：`min-height:100vh; display:flex; background:var(--wd-bg)`，叠加与 body 一致的极光渐变 + 一层细网格（`background-image: linear-gradient(rgba(255,255,255,.03) 1px, transparent 1px), linear-gradient(90deg, rgba(255,255,255,.03) 1px, transparent 1px); background-size:44px 44px;`）
- 左栏（`flex:1`，`≥1100px` 才显示）：品牌区。`windy-white.png` 120px + 标题「Windy」32px/600 + 副标题「一站式 DevOps 平台」+ 三行能力点（需求·流水线·用例 一体化 / 多环境部署与监控 / 效能度量），每行左侧 6px 品牌色圆点
- 右栏：`width:420px; margin:auto` 的玻璃卡片
  - `background: rgba(17,26,44,.72)`；`backdrop-filter: blur(20px)`；`border: 1px solid rgba(255,255,255,.08)`；`border-radius: 20px`；`padding: 40px 36px`；`box-shadow: 0 24px 64px -24px rgba(0,0,0,.9)`
- 卡片内：logo 72px 居中 → 标题「登录 Windy」18px/600 → 副标题「使用你的账号继续」12px `--wd-text-3` → 表单 → 主按钮 → SSO 区 → 底部版本信息
- 输入框加 `prefix-icon`（`el-icon-user` / `el-icon-lock`），`size="large"`
- 主按钮：`width:100%; height:42px`，渐变底，`letter-spacing:.05em`
- SSO 按钮：`plain` 风格，居中排列
- 底部：`版本:{{ consoleVersion }} · 便捷一站式 Devops 平台`，11px，`--wd-text-3`，绝对定位底部居中
- 响应式：`@media (max-width: 1100px)` 隐藏左栏，卡片 `width: 100%; max-width: 420px; margin: auto 24px`
- 删除旧样式：`.login-div` 绝对定位、`.background` 背景图、`margin-left:60px` 的按钮偏移

### 8.7 `src/views/service/service.vue`（样板页）

**`<script>` 完全不动**（含 `getServices`、`startQuery`、`startCreate` 等）。只新增两个组件注册：

```js
import PageHeader from '../../components/page-header.vue'
import DataCard from '../../components/data-card.vue'
// 在 components 里追加：PageHeader, DataCard
```

**模板改动（仅文件开头 78 行区域）：**

```vue
<template>
  <div class="page">
    <page-header title="服务列表" description="管理平台纳管的服务、部署配置与成员关系">
      <template #actions>
        <el-button type="primary" icon="el-icon-circle-plus-outline" @click="startCreate">新增服务</el-button>
      </template>
    </page-header>

    <data-card flush>
      <div class="toolbar">
        <el-form :inline="true" size="small" class="toolbar__form" @submit.native.prevent>
          <el-form-item label="服务名称">
            <el-input
              v-model="queryName"
              @input="startQuery"
              placeholder="请输入服务名称"
              prefix-icon="el-icon-search"
              clearable
            ></el-input>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" icon="el-icon-search" @click="startQuery">查询</el-button>
          </el-form-item>
        </el-form>
      </div>

      <el-table :data="serviceData">
        <!-- 列定义保持不变，仅去掉 size="mini" -->
      </el-table>

      <div class="pager">
        <el-pagination
          background
          layout="total, prev, pager, next"
          :page-size="10"
          :current-page="currentPage"
          :total="totalSize"
          @current-change="pageChange"
        ></el-pagination>
      </div>
    </data-card>

    <!-- 下面的 el-dialog 及其内容全部保持不变 -->
  </div>
</template>
```

要点：
- 原「新增服务」按钮从查询区移到 PageHeader 的 actions 槽
- 表格去掉 `size="mini"`，其余列、`slot-scope`、`textView` 一律不动
- 分页改为 `background` 风格 + 右侧对齐，包在 `.pager` 里
- 根节点 `class="all"` 改 `class="page"`

**样式改动：**
- 删除 `.all { margin: 10px }`（由 `.page` 统一承担）
- `.btn-add` 的 `border: 1px dashed #ccc` 改 `var(--wd-border-strong)`，文字色补 `var(--wd-text-2)`
- `.add { color: #409eff }` 改 `var(--wd-brand-hover)`
- `.del { color: #f56c6c }` 改 `var(--wd-danger)`
- 其余样式保留

---

## 九、验收标准

**构建与运行**
- [ ] `npm run build` 通过，无新增 warning（`less` 编译无报错）
- [ ] `npm run serve` 启动后控制台无 Vue 报错、无 404
- [ ] 刷新任意页面，`html/body` 重置生效（登录页同样生效）

**布局**
- [ ] 左侧导航常驻，宽度 232px；点底部「收起菜单」变 68px，仅剩图标，鼠标悬停出 tooltip
- [ ] 当前路由对应菜单项高亮（品牌色发光竖条 + 渐变底）
- [ ] 顶栏面包屑正确：`/pipeline` → `流水线管理 / 流水线`
- [ ] 主内容区独立滚动，顶栏与侧边栏不跟随滚动，**不出现双滚动条**
- [ ] 窗口宽度 1280px 时，顶栏右侧 GitHub 图标与用户区不重叠

**登录页**
- [ ] 玻璃卡片可见，背景极光与网格生效
- [ ] 用户名/密码输入 → 回车能登录（`@keyup.enter.native` 生效）
- [ ] 登录成功后跳转正常，`token` 写入 cookie
- [ ] 配置了 SSO 时「其他登录方式」区域正常显示并可跳转
- [ ] 底部版本号正常显示
- [ ] 窗口宽度 1000px 时左栏隐藏，卡片居中不溢出

**服务列表页**
- [ ] PageHeader 显示标题/描述，「新增服务」在右上角
- [ ] 查询、输入即搜、分页、编辑、删除、新增全部正常
- [ ] 表格暗色适配：表头 `#16233a`、行悬停下划线不突兀、无白底残留
- [ ] 新增/编辑弹窗暗色适配，表单校验红字可见

**权限**
- [ ] 用缺少某菜单码的账号登录，对应菜单项与分组不渲染（不留空分组）
- [ ] 直接输入无权限路由 URL，仍跳转 `/permission`（路由守卫未受影响）

**全局回归（重点检查，这些页面会被全局覆盖影响）**
- [ ] `/feature`、`/pipeline`、`/case`、`/system` 至少各打开一次，无白底残留、无黑字黑底不可读
- [ ] 三处已知硬编码浅色需修正：`service.vue` 的 `.btn-add` 边框、`.add`/`.del` 色值

---

## 十、风险与回滚

**已知风险**

1. **全局覆盖会影响全部 25 个页面**。本期只精细调了服务列表，其余页面可能出现个别组件对比度不足（典型：硬编码 `#fff` 背景的局部容器、`el-descriptions` 的浅色斑马纹）。处理原则：遇到一个修一个，不要为了单页去改全局令牌。
2. **`el-table` 固定列 + 暗色**是本项目最容易出问题的地方（`api.vue` 1786 行里用了大量固定列），固定列的 `::before` 阴影线需单独覆盖。
3. **`Vue.use(ElementUI, { size: 'small' })` 会改变全局默认尺寸**，弹窗内表单布局可能有 2-4px 位移。这是预期内的，不要回退成 mini。
4. **路由过渡 `mode="out-in"`** 会让每页多 160ms 切场；若发现某页有依赖 `mounted` 时机的副作用异常，先把 `<transition>` 去掉验证。

**回滚方式**

```bash
cd windy-ui
git checkout -- src/main.js src/views/layout.vue src/views/user/login.vue src/views/service/service.vue
rm -rf src/styles src/components/page-header.vue src/components/data-card.vue src/lib/menu.js
```

**发布注意**：本项目 `dist` 产物是直接提交进后端仓库的
`Windy/windy-console/windy-starter/src/main/resources/static/`。
改完前端后需：

```bash
cd windy-ui && npm run build
rsync -a --delete dist/ ../Windy/windy-console/windy-starter/src/main/resources/static/
```

（`--delete` 会清掉旧 hash 的 css/js，避免残留文件；执行前确认 `static/` 下没有手工放置的其他资源。）

---

## 十一、Phase 2 预留（本期不做）

令牌结构已为此预留，后续只需新增样式、不动令牌：

1. `el-dialog` → `el-drawer` 详情化（55 处弹窗里挑详情类）
2. 落地页 Dashboard（`echarts@5.6` 已在依赖里）
3. 全局命令面板 `Cmd/Ctrl+K`
4. 骨架屏替代 `v-loading`
5. 其余页面逐个套 `page-header` + `data-card`
