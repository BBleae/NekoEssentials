# NekoEssentials for NekoCraft · 26.4.1

本目录是基于 [BBleae/NekoEssentials 的 a37ae54](https://github.com/BBleae/NekoEssentials/tree/a37ae54a7c86d7fffd7543b9e60cb95d3f55b8d0) 增加的 **Fabric 专用服务端工程**。版本为 `1.1.0-neko.1+26.4.1`。仓库根目录仍保留 1.21.5 的客户端和构建工程。这个版本复用原来的模组 ID、包名、图标、Carpet 信息栏、F3 品牌轮换与命令习惯，使用 26.4.1 的命令、权限、数据组件和网络 API。

## 构建

在 `server-26.4.1/` 目录中使用 JDK 25 构建。Gradle 9.5.0 的分发包已在 Wrapper 中固定 SHA-256，Kotlin JVM 插件为 2.5.0。需要一份已启动过的 Fabric 26.4.1 服务端目录，包含游戏库、Fabric 解包目录和配套模组。可使用单独的测试实例，无需提供玩家存档或线上配置。

已验证的依赖组合为 Fabric Loader 0.20.1、Fabric API 0.170.1+26.4.1、Fabric Language Kotlin 1.14.4+kotlin.2.5.0、Carpet 26.4.1、HuskHomes 4.11.2-deda09a、LuckPerms 5.5.106 及 Fabric Permissions API v0 0.7.2。

```sh
./gradlew --no-daemon jar
```

本机默认使用 `../../fabric-server`。若只取这个工程，保留父目录的 CC0 LICENSE，使用 `./gradlew jar -PserverDir=/path/to/initialized-server`。可用 `-PprocessedDir=/path/to/.fabric/processedMods` 覆盖嵌套依赖目录。[libraries-26.4.1.txt](libraries-26.4.1.txt) 只列出本版所用的 48 个游戏和 Fabric 库，可以和旧版共存。游戏和依赖都是编译期引用，不会打入成品。构建不会写入运行中的服务器。产物在 `build/libs/`。

组件版本参见 [fabric.mod.json](src/main/resources/fabric.mod.json)。HuskHomes 接口固定到实际测试的 4.11.2-deda09a。下一次升级先在副本验证它的异步家点 API、指令权限以及 [网络处理器注入点](src/main/java/net/nekocraft/mixin/MixinServerPlayNetworkHandler.java)。请勿并装 1.21.5 的原版 jar。

## 对应关系

| 功能 | 本版处理 |
| --- | --- |
| 守则 | `/rules`、`/acceptRule`、`/denyRule`，也接受 `/acceptrules`、`/denyrules`。仅全新账号在接受前限制移动、交互、背包、聊天及无关指令。历史账号免门槛。已接受或已有根进度的玩家不会重复获得 64 个熟牛排。 |
| 传送 | `/home`、`/sethome`、`/back`、`/warp`、`/tpa`、`/tpaccept`、`/tpdeny`、`/tpahere` 全部由 HuskHomes 管理。`/tpadeny` 保留为使用原权限的别名。出生点用 `/huskhomes:spawn`。旧配置示例 zero 的 Y 为 0，不启用。 |
| 交互 | `/hand` 全服展示主手，`/head [玩家]` 获取玩家头，`/hat` 和 `/takeoff` 换装并尊重绑定诅咒，`/ping` 查看延迟。可用 `nekoessentials.指令名` 单独管理权限。 |
| 管理 | `/toggle` 记住并恢复原维度、位置和游戏模式。查看在线玩家用 `/openinv <玩家>`、`/openender <玩家>`，以只读快照避免并发改包。`/ec` 和 `/enderchest` 打开自己的末影箱。以上默认要求 OP 二级，或由 LuckPerms 显式授予 `nekoessentials.toggle`、`nekoessentials.openinv`、`nekoessentials.openender`、`nekoessentials.enderchest`。 |
| 进度 | 同意守则、首次聊天、提及其他在线玩家、¿、离出生点 32 格、实际设置家、饥饿等死亡条件。切石机项判断死亡地点，未给方块添加伤害。 |
| Carpet | 使用原 HUD 和动态品牌。仅为服务端创建的 Carpet 假人预读 LuckPerms 用户数据，真人使用正常登录和权限检查。 |

## 数据

`world/serverconfig/nekocraft-legacy.json` 是停服时生成的私有 UUID 快照，包含历史账号、旧版同意记录及必要的旧家点。**不要在日常启动时重建**，以免把未确认的新玩家误列为老玩家。原始玩家数据不写回旧 NBT。线上身份以登录 UUID 为准，绝不按昵称推测。旧家会在主人上线约 5 秒后按原维度导入为私人 `neko`，用 `/home neko` 返回。重名时跳过并提示。迁移收据、守则确认和旁观返回点放在 `world/serverconfig/nekocraft/`。请把这两个位置和 HuskHomes 库随世界一起备份，不要上传到 GitHub。

本次恢复保留旧坐标，不替用户传送。地形可能变化，首次回家前建议先收好贵重物品。旧的临时传送请求和旁观中的临时状态未导入。
