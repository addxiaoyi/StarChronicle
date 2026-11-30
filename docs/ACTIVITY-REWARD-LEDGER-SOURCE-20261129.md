# 活动奖励持久计划与分项回执

StarCore `526d2fe` 将参与、主持和排名奖励接入原活动的 SQL 事务／原子文件检查点。首次领取先固定操作 UUID、完成 UUID、玩家、奖励类别、日期、连续天数、倍率结果和每个分项；重复调用沿用原计划，不重新随机金额、奖励物品或增加连续天数。`getRewardClaim` 与每页最多 100 条的 `getRewardClaims` 返回不可变记录，旧 `getRewardHistory` 仍属于旧 YAML 历史，不冒充本账本的新回执。

每个分项先提交 PREPARED → DISPATCHED，再调用声誉、影响力、金币、称号或原玩家物品接口。提供者确认后再提交 CONFIRMED；明确 false 记 REJECTED；异常／空回执记 UNKNOWN。重启留下的 DISPATCHED、UNKNOWN、REJECTED 和已确认分项都不自动重发，尚未派发的 PREPARED 只在再次显式调用时继续。保存派发状态失败不会调用提供者，保存回执失败不会把内存结果冒称持久确认。取消对外 Future 不能取消内部核对或制造成功。

首次保存账本同时将活动完成证据升级到 version 2；此后缺失账本或将版本降回 1 会拒绝完整恢复。旧 `419ad1a` 构件也明确拒绝新 version 2，不能直接拿旧 JAR 覆盖运行；需要回到一致的完整备份及各提供者状态后再人工核对。坏金额／日期／状态／UUID、重复编号、错误玩家资格等拒绝完整候选，保留原文件／SQL 字节。原 `activity_rewards` 历史仍是 `LEGACY_UNVERIFIED`。

物品创建和背包访问只在捕获的原玩家 owner 内发生；重连、离线、退休和关闭会隔离回调。背包完全拒绝记 REJECTED，部分放入记 UNKNOWN，不丢到地上，也不自动补发。重复未决领取只注册一次自动通知。发放最多保留 256 个活动领取、回执 I/O 使用单线程有界队列；关闭发放实例后迟到回执不能重写账本，模块在关闭提供者之前退休发放实例，并保留原兼容数据保存流程。

**242 项相关 verify／17 个必需套件**通过，零失败／错误／跳过／源码漂移，225.140 秒，打包和格式检查通过。首轮 224 项有 11 个 LocalDate 反射序列化错误，已改为显式字段编码；231／240 项中间通过记录和首轮失败均保留，不能相加当去重测试总数。单 JVM、320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、Mockito agent、forkCount=0；保留历史排除，离线跳过 JaCoCo／SBOM，不称全 StarCore 回归。

公开 API／类资源及 **8 个编译夹具**通过；**12 个串行独立 JVM**验证文件／SQLite 的旧完成记录升级、新原始计划与回执、两次只读重开、确认与未决派发不重放、旧构件拒绝 version 2 及损坏副本拒绝。副本实际运行冻结的奖励服务，提供者使用明确的 mock 成功回执；没有实际向玩家发币。只读重开与坏副本拒绝的权威文件 SHA-256 不变。

StarCore JAR `9d5326471502217ad4335d871949be55ec05e23799c2fb693db3b115f7ad2663`，original `f9bf5f0c86fb5640c6d4aae6493ff1f2d2d634aa0be22d2299f5a97a394b17c8`。Chronicle 产品仍为 `53562a2`／1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。证据：[摘要](verification/activity-reward-ledger-source-20261129-summary.json)、[ZIP](verification/activity-reward-ledger-source-20261129-evidence.zip)。前一 Chronicle `680f995` CI 十步成功；StarCore `419ad1a` 四个验证任务 runner_id=0／steps=0，GitHub 明确为付款／额度限制，见[CI 记录](verification/activity-completion-ci-20261129.json)。

CONFIRMED 仅表示对应提供者返回成功且本账本保存了回执，不是跨服务共同事务。声誉存在维度上限，计划金额不一定等于实际增加额；文件模式下声誉／影响力的现有内存实现不保证重启保存。提供者提交后崩溃仍可能留下 DISPATCHED，不能盲目补发；稳定幂等键／独立到账查询与人工核对入口仍需继续。已解锁或不存在的称号返回 false，不会被显示成新解锁成功。

证据 ZIP 含 15,564 个成员，逐项哈希校验通过，SHA-256 `d1bf90d0ee30a0224df7dc77e42b2357ab2216581fd30e9e1248f954fb25e4d0`；没有把失败或中间构件替换为最终结果。

**仍有源码工作**：实际玩家领取与查询命令、原玩家从命令准入到发放的贯通、旧参与／奖励 YAML 的完整严格恢复、配置一致性和实际节日奖励、核对工具及上游持久能力。完成资格是原生最终成员／主持人提交结果，不证明参与时长、反刷活动或自动比赛裁判。联盟／文化、领地收益、政策／租赁／军队、旧调度、叙事 Boss 等也未完成。没有启动 Minecraft／Paper／Folia、部署或合并主分支；MySQL、当前构件真实玩家／跨区域、第三方组合和长期负载仍需实服验收，十阶段未完成。
