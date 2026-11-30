# 声望持久操作回执与活动奖励核对

StarCore `5aca93e` 已推送到 `codex/plugin-all-stages-20261125`。可选 `ReputationOperations` 能力将操作编号、原请求、实际封顶变化与余额／历史共同提交；相同请求重试返回原回执，编号冲突拒绝。原 `ReputationService` 公开签名和实现类直接接口声明保留，旧提供者继续使用原调用路径。

文件 v1 原历史可读，首次带编号写入原子升级到 v2 并保留原字节备份；回执严格关联玩家与原历史时间。SQL 的 `reputation_operations` 与余额／历史在同一事务提交，操作编号与历史行分别唯一。独立查询不可用或证据不一致时抛错；缺少回执不能证明旧无编号调用未到账。请求数量与实际变化分开记录，达到声望上限时可有成功回执但实际变化为零。

活动声望分项从固定领取编号派生稳定操作 UUID。管理员可用 `/socialsim activity reputation-receipt <玩家UUID> <活动ID> <participation|host|ranking>` 查询提供者原回执，用 `reconcile-reputation` 核对 UNKNOWN／DISPATCHED。核对只在请求完全匹配时确认原账本，不再次发奖；晚到失败回包不能覆盖已核对的确认。原 `starcore.social`／`starcore.social.admin` 权限、原玩家会话和后台 I/O 约束保留。

最终 **536 项相关 verify／39 个必需套件**通过，零失败／错误／跳过／源码漂移，281.468 秒，打包及格式检查通过。首轮同样 536 项测试通过，但配对 API 检查发现原直接接口声明被改变；恢复声明后完整重跑并通过，失败证据保留。使用单 JVM、320 MiB heap、192 MiB metaspace、SerialGC、单 CPU、Mockito agent、forkCount=0；离线跳过 JaCoCo／SBOM，保留历史排除，不称全 StarCore 回归。

配对 API／类资源及 **8 个编译夹具**通过。**30 个独立 JVM／12 项检查**覆盖冻结旧／新 JAR 的原始历史保留、文件及 SQLite 提供者回执、重复请求字节不变、冲突及损坏拒绝、提交后丢失回包和文件活动账本核对。另 **8 个独立 JVM／2 项检查**覆盖文件／SQLite 提供者与真实 SQLite 活动账本的同类故障、独立核对及两次再重启；两种活动存储均未重复发奖。补充探针首轮因数据库 mock 未接 `getConnection` 而失败，修正夹具后通过；原失败目录保留。上述 JVM 数量不是单元测试数量。

StarCore JAR SHA-256：`84e9f3b26c53b101dfbfba839e4a388ba7bb146ca236d380b1db879ca5ebcde7`。Chronicle 产品源码仍为 `53562a2`／1,195 项完整 verify，JAR 为 `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。最终验证目录为 `run/native-reputation-operations-focused-2-20261129`、`run/reputation-operations-pair-artifacts-2-20261129`、`run/reputation-operations-replicas-1-20261129` 和 `run/reputation-operations-sql-activity-replicas-2-20261129`；冻结目录 `run/reputation-operations-frozen-pair-2-20261129`。

证据：[摘要](verification/reputation-operations-source-20261129-summary.json)、[ZIP](verification/reputation-operations-source-20261129-evidence.zip)。ZIP 8,066 个成员已逐项核验，SHA-256 `56e8294e547434ebf9a8a8efd697cbedfda81bc0946bd4bde449041bc776c0f5`。前一关系文件检查点的[精确 CI](verification/relationship-file-ci-20261129.json)中 Chronicle 十步通过，StarCore 因 GitHub 付款／额度未分配 runner，不套用于本批新提交。

旧文件二进制拒绝 v2；旧 SQL 二进制仍能执行普通无编号写入，不能宣称安全降级或旧调用获得幂等能力。文件和 SQL 不自动互迁。影响力、经济、称号／物品等提供者的独立操作回执与核对，以及联盟／文化、领地收益、政策／租赁／军队、旧调度、叙事 Boss 和容量维护仍有源码工作。当前构件实服玩家流程、Folia 全栈所有权、第三方组合、MySQL 并发、长期负载与硬件断电仍待实服验收；没有启动 Minecraft／Paper／Folia，没有部署或合并主分支，十阶段未完成。
