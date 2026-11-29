# 影响力持久操作回执与整批传播核对

StarCore `022be4e` 已推送到 `codex/plugin-all-stages-20261125`。可选 `SocialInfluenceOperations` 能力把操作编号、原玩家／数量／来源、原提交时间和完整传播批次共同持久化。每个受影响玩家的原值与新值独立保留；完全相同的重试返回原回执，不重新查询已改变的关系图，不重复传播。编号对应不同请求时拒绝。原公开接口、实现类的直接接口声明和旧提供者调用路径保留。

文件 v1 的完整历史可读，首个带编号的批次原子升级为 v2；操作编号严格关联唯一原批次，原字节备份及原有锁／容量／损坏隔离约束保留。SQL 新增操作及分项表，唯一来源行和分项数量共同验证完整性，余额、来源与全部分项在同一事务中提交。恢复严格拒绝非法 UUID、空值、负余额、小数截断、无效时间及损坏／不完整操作。新写入逐个按稳定顺序锁定受影响玩家，核对原余额与衰减时间，拒绝旧实例覆盖新状态，提交前回读实际写入值；SQL 衰减整批提交。原来源行不重写，无编号旧历史不自动生成回执。

活动影响力分项从固定领取编号派生操作 UUID。管理员可用 `/socialsim activity influence-receipt <玩家UUID> <活动ID> <participation|host|ranking>` 查询独立回执，用 `reconcile-influence` 核对 UNKNOWN／DISPATCHED。只有完全匹配的原请求允许确认，核对不重新发奖。命令保留原管理员权限、玩家会话、服务实例与后台 I/O；回执给出请求量、主体实际变化和原余额，API 另保留完整传播图。未知／无能力与未找到回执分别处理，缺少回执不能证明旧调用未到账。

最终 **563 项相关 verify／41 个必需套件**通过，零失败／错误／跳过／源码漂移，302.219 秒，打包及格式检查通过。首轮 563 项有两处有向图期望错误、一处故障注入误落只读查询，修正夹具后重跑，原失败完整保留。采用单 JVM、320 MiB heap、192 MiB metaspace、SerialGC、单 CPU、Mockito agent、forkCount=0；离线跳过 JaCoCo／SBOM并保留历史排除，不称全 StarCore 回归。MySQL 集成夹具改为外部准备数据后重新加载提供者；其源码已编译，但本轮未运行 MySQL 集成。

配对公开 API／类资源及 **8 个编译夹具**通过。**42 个独立 JVM／16 项检查**验证冻结旧／新 JAR 的原始历史与来源字段、完整传播批次和原时间、字节不变的查询／重试、冲突、旧实例、损坏及旧版本边界。文件／SQLite 提供者与文件／SQLite 活动账本四种组合均完成实际提供者提交后丢失回包、独立进程核对、两次再重启和重复领取；提供者与已核对账本字节保持，不重复传播。有向探针 A→B→C 的原传播为 20／10／5；之前关系文件报告的对称实际关系图为 20／10／2，两种夹具不可混用。

StarCore JAR SHA-256：`fedd062314dc0d4c5412d0f93b2db538a09238844bf6eac230ab6322cfd7df50`；original：`5319f2aaa8a63977db7b632031c49d79d3ce29556ffad6654018fe43cf40a2d6`。Chronicle 产品仍为 `53562a2`／1,195 项完整 verify，JAR 为 `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。目录：`run/native-influence-operations-focused-2-20261129`、`run/influence-operations-pair-artifacts-1-20261129`、`run/influence-operations-replicas-1-20261129`；冻结目录 `run/influence-operations-frozen-pair-1-20261129`。

证据：[摘要](verification/influence-operations-source-20261129-summary.json)、[ZIP](verification/influence-operations-source-20261129-evidence.zip)。ZIP 8,075 个成员已逐项核验，SHA-256 `97cf1f3c7093f954e3ca9eb8969ee731dd787b9a2164547f02b795228fabd9aa`。前一声望提交的[精确 CI](verification/reputation-operations-ci-20261129.json)确认 Chronicle `339926d` 十步通过；StarCore `5aca93e` 四个任务因 GitHub 付款／额度未启动，不套用于本批新提交。

旧文件二进制拒绝 v2；旧 SQL 二进制仍可进行无编号写入，并保留新操作表，不能宣称安全降级或旧调用幂等。文件与 SQL 不自动互迁。金币／称号／物品的提供者回执、联盟／文化、领地收益、政策／租赁／军队、旧调度、叙事 Boss 及容量维护仍需源码。当前构件真实玩家流程、全栈 Folia、第三方组合、MySQL 并发、长期负载和硬件断电仍需实服验收。没有启动 Minecraft／Paper／Folia，没有部署或合并主分支，十阶段未完成。
