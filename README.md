# RiverTeleport

一个面向 **Paper / Folia** 的 TPA、Home、Warp 传送插件。菜单基于 Paper 原生 **Dialog** 实现，并为基岩版玩家（Geyser + Floodgate）提供原生的 **Cumulus Form** 菜单。

> **版本要求**：服务端 Minecraft **≥ 1.21.11**（本仓库基于 Paper 1.21.11 API 编译）。Dialog 需要较新的客户端，不建议用于仍支持 1.21.6 以下客户端的服务器。

## 功能特性

- **TPA / TPAHere**：请求、接受、拒绝；每个接收者可同时挂起多个请求，互不覆盖。
  - 聊天提示中的按钮会带上发送者名字，精确处理对应请求。
  - 直接输入 `/ta`、`/td` 处理最新一条请求，重复输入可从最新到最旧逐条处理。
  - 支持拒绝后对“同一发送者 → 同一接收者”设置冷却。
- **TPA 菜单**（`/tpmt`）：在线玩家列表、搜索（独立二级界面）、翻页（每页 20 人），点击玩家可发起 TPA / TPAHere。
- **Home（家）**（`/tpmh`、`/homes`）：多住宅、数量上限与绕过权限、家列表 / 详情 / 改名 / 删除，并支持在菜单中直接新建家。
- **Warp（公共传送点）**：管理员设置，玩家随时传送。
- **`/back`**：返回最近一次成功传送前的位置；若玩家复活后尚未传送过，则返回最近一次死亡地点。
- **`/dback`**（别名 `/db`、`/death`）：弹出菜单选择最近 **3 个**死亡地点之一。
- **传送预热**：默认 3 秒，Title / Subtitle 从 N 倒计时到 0（显示 0 时传送），期间移动取消。
- **传送后无敌**：默认 3 秒，期间无法造成或受到伤害。
- **收到 TPA 提示音**：默认铁砧落地音，可配置开关、音效、音量与音高。
- **双端菜单**：Java 玩家使用原生 Dialog；基岩版玩家通过 Floodgate 发送 Cumulus Form（文本在 `form.yml`）。
- **数据持久化**：SQLite 存储家、传送点与死亡记录，重启服务器或玩家下线都不会丢失。
- **Folia 兼容**：只使用 Paper 的分区调度器与 `teleportAsync`。

## 环境要求

| 项目 | 要求 |
| --- | --- |
| 服务端 | Paper 或 Folia 1.21.11（`api-version` 为 1.21.11） |
| Java | 21 |
| 基岩版支持（可选） | Geyser-Spigot + Floodgate；两者均为**可选项** |
| 客户端 | Minecraft ≥ 1.21.6 |

> Floodgate 为**可选依赖**：未安装时插件仍可正常启用，Java 玩家不受影响，基岩版玩家会收到“菜单需要 Floodgate”的提示并可继续使用指令；安装后基岩版玩家使用原生 Form 菜单。

## 构建

编译时需要 **Floodgate 插件 jar**（其中包含 Floodgate API 与 GeyserMC Cumulus；仅编译期使用，不会打包进产物）：

1. 将 `floodgate-spigot.jar` 放入 `libs/`（推荐；`libs/` 已被 `.gitignore` 排除），或放入 `run/plugins/`；
2. 执行：

   ```bash
   ./gradlew build
   ```

3. 产物位于 `build/libs/RiverTeleport-1.0-SNAPSHOT.jar`（已内嵌 `sqlite-jdbc`，无需额外依赖）。

本地调试可直接运行：

```bash
./gradlew runServer
```

## 安装

1. 将构建产物放入服务端 `plugins/` 目录；
2. 启动服务器，插件会生成以下文件：

| 文件 | 用途 |
| --- | --- |
| `config.yml` | 功能配置（预热、无敌、TPA、家、传送点等） |
| `messages.yml` | 消息文本 |
| `dialog.yml` | Java Dialog 菜单文本 |
| `form.yml` | 基岩版 Form 菜单文本（当前与 `dialog.yml` 内容一致，可分别修改） |
| `data.db` | SQLite 数据库（自动创建） |

文本使用 [Adventure MiniMessage](https://docs.advntr.dev/minimessage/format.html) 格式；**占位符采用尖括号形式（如 `<player>`、`<name>`），不是 `{player}`**。

### 聊天前缀

`messages.yml` 顶部的 `prefix` 会自动加在**每条插件聊天消息**前面（指令提示、传送提示、TPA 提示等）：

```yaml
prefix: "<gray>[<aqua>RiverTP</aqua>] "
```

- 想自定义就改这一行（支持 MiniMessage 颜色/格式）；
- 想关闭前缀，设为 `prefix: ""`；
- Dialog / Form 菜单内的文本**不会**加此前缀（它们不是聊天消息）。

修改配置或文案后，可执行 `/riverteleport reload` 热重载。

## 指令

| 指令 | 说明 |
| --- | --- |
| `/tpmt` | 打开 TPA 菜单 |
| `/tpmh` / `/homes` | 打开自己的家菜单 |
| `/homes <玩家>` | 查看/管理他人的家（需要 `riverteleport.admin.viewhomes`） |
| `/sethome [名称]` | 设置家（不填名称则使用默认名） |
| `/home [名称]` | 传送回家（不填则传送至最近设置的家） |
| `/delhome <名称>` | 删除家 |
| `/edithome <名称>` | 编辑家（打开详情菜单） |
| `/tpa <玩家>` | 请求传送到某玩家 |
| `/tpahere <玩家>` | 请求某玩家传送到你这里 |
| `/tpaall` | 向所有可见在线玩家发送 TPAHere 请求 |
| `/ta [玩家]` / `/tpaccept` | 接受最新请求，或接受指定玩家的请求 |
| `/td [玩家]` / `/tpadeny` | 拒绝最新请求，或拒绝指定玩家的请求 |
| `/warp <名称>` | 传送到公共传送点 |
| `/setwarp <名称>` | 设置公共传送点（管理员） |
| `/delwarp <名称>` | 删除公共传送点（管理员） |
| `/back` | 返回上一次传送前的位置（或死亡地点） |
| `/dback` / `/db` / `/death` | 选择并返回最近的死亡地点 |
| `/riverteleport reload` | 重载配置与文案 |

## 权限

| 权限节点 | 默认 | 说明 |
| --- | --- | --- |
| `riverteleport.command.*` | true | 所有玩家指令 |
| `riverteleport.bypasswarmup` | op | 绕过传送预热 |
| `riverteleport.bypasshomelimit` | op | 绕过家数量上限 |
| `riverteleport.admin.viewhomes` | op | `/homes <玩家>` 查看/管理他人住宅 |
| `riverteleport.admin.setwarp` | op | `/setwarp` |
| `riverteleport.admin.delwarp` | op | `/delwarp` |
| `riverteleport.admin.warp` | op | `/warp` 管理节点 |
| `riverteleport.admin.reload` | op | `/riverteleport reload` |
| `riverteleport.admin.tpaall` | **false** | `/tpaall`；默认**不授予任何人**（含 OP），需权限插件显式授予 |
| `riverteleport.admin.*` | op | 上述管理节点（**不含** `tpaall`） |

## 数据结构

SQLite 数据库 `data.db`：

- `homes(owner, name, world, x, y, z, yaw, pitch, created)`
- `warps(name, world, x, y, z, yaw, pitch, created)`
- `deaths(id, owner, world, x, y, z, yaw, pitch, created)` —— 每个玩家仅保留最近 **3** 条

## 行为细节

- **预热**：默认 3 秒；Title/Subtitle 立即开始显示 `3 → 2 → 1 → 0`，显示 `0` 时传送；移动会取消。拥有 `riverteleport.bypasswarmup` 的玩家跳过预热。
- **无敌**：传送落地后默认 3 秒无敌，期间不能攻击其他实体，也不会受到任何伤害。
- **TPA 队列**：每个接收者的请求以“最新在前”排队；同一发送者重复请求只替换自己的旧请求。发送者下线后请求会保留到过期，接收者仍可正常拒绝；若接受时对方不在线，会提示“对方此时并不在线，因此无法传送”。
- **拒绝冷却**：被拒绝后默认 30 秒内无法再次向同一玩家发起请求（`tpa.deny-cooldown-seconds`，0 关闭）。
- **`/back`**：优先返回最近一次成功传送前的位置；若复活后未传送过，则回退到最近一次死亡点。
- **`/dback`**：始终针对死亡点，弹出对话框/Form 选择最近 3 条记录之一。

以上时长、音效、提示等均可在 `config.yml` 中调整。

## 已知限制

- `api-version` 固定为 **1.21.11**；如需支持更早的 Paper 版本，需使用对应版本的 API 重新编译并下调 `api-version`。
- 对“其他插件在 Folia 上通过 `teleportAsync` 进行传送”的识别依赖位置跳变检测（启发式），极少数情况下可能漏判或误判（详见 `BackManager`）。
- 基岩版的文本输入界面使用 Bedrock 客户端自带的提交按钮（无法自定义文案）。

## 项目结构

```
src/main/java/top/tmtec/riverTeleport/
├── RiverTeleport.java        主类 / 生命周期
├── RiverListener.java        事件监听（传送、死亡、伤害、移动等）
├── cmd/RiverCommands.java    指令分发与补全
├── manager/                  BackManager、DeathManager、HomeManager、TeleportManager、TpaManager、WarpManager
├── menu/                     Dialogs（Java）、Forms（基岩版）、Menus（分流）、MenuUtil
├── model/                    Home、Warp、Death
├── storage/Store.java        SQLite 持久化
└── util/                     Lang、Bedrock、Tasks、Names
```
