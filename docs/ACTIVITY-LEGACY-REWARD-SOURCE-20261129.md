# 旧活动奖励完整核对与原行保留

StarCore `c66b41f26287c7fc10c07eca0edddccd1ca5be06` 将已有 `activity_rewards` 纳入活动的完整恢复、写入前后核对和提交异常对账。相同玩家／活动／时间的不同原行不会合并；保留原 ID、UUID 拼写、类型、金额、emoji、earned_at 与可空 claimed 标记。缺失表与已知空表可区分，公开只读查询按原 ID 分页，每页最多 100 条，返回上次完整恢复的观察快照。

全部旧行标为 `LEGACY_UNVERIFIED`。claimed 的 0、1 或 NULL 均不证明实际到账；恢复不会将旧行加入可领取奖励，不调用经济、声誉或称号提供者，也不自动补发。旧活动已被删除时仍保留其奖励证据。无效 UUID、重复原行 ID、非法数值和缺失字段使完整恢复失败，校验发生在辅助表迁移之前。丢失两张原活动表而仍有奖励表时拒绝自动创建空历史。

每次活动写入核对全部旧奖励原字段，触发器修改这些行会导致整个活动事务回滚；外部变更使旧实例进入待恢复状态。提交抛错的独立对账也必须保留这份旧奖励权威。该查询不是实时数据库订阅，外部写入后需重新恢复。

**176 项相关 verify／八个必需套件**全部通过，零失败／错误／跳过／源码漂移，229.250 秒，打包与格式检查成功。320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、forkCount=0；保留历史测试排除，离线跳过 JaCoCo／SBOM，不计为全部 StarCore 回归。

配对公开 API、当前类／资源和 **8 个调用夹具**通过；**12 个串行 JVM**验证 130 条旧格式奖励样本的两页查询、独立重开、加入／开始／取消时原行保持、外部变更后的陈旧写入隔离及六类坏副本拒绝。只读重开与损坏拒绝的数据库 SHA-256 不变。原活动表由真实旧 JAR 创建；V22 声明了奖励表，但所检查历史服务未写入这些行，因此奖励数据明确标为 SQL 夹具，不冒称旧构件曾发放过这些奖励。

StarCore JAR SHA-256 `ab12fab2db928b4770780a10b8495c675f4b92c8b0d370d3944e8d2c0474a228`，original `42ec6a835dd0c543300a413bb799860af9ef26c30d345979e28d691c06a52eb8`。Chronicle 产品继续沿用 `53562a2`／1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。

证据：[摘要](verification/activity-legacy-reward-source-20261129-summary.json)、[ZIP](verification/activity-legacy-reward-source-20261129-evidence.zip)，3,907 成员逐个哈希核对，ZIP SHA-256 `2729ffb93e86d74d87bc706ce894594533e1c447e3405ce7a4a6820280786584`。前一 Chronicle `a1d3540` CI 十步成功；StarCore `3c1a358` 因账户付款／额度未启动任何验证任务，见 [CI 记录](verification/activity-file-ci-20261129.json)。

新的奖励账本、真实发放与幂等凭据、玩家领取流程和 ActivityRewardService 的生命周期／所有权仍是源码工作；联盟／文化、领地收益、政策／租赁／军队、其余旧调度及叙事 Boss 也未完成。全表比较和旧证据缓存仍有线性内存／时间成本。没有启动 Minecraft／Paper／Folia、部署或合并主分支；MySQL、当前构件真实玩家／跨区域、第三方组合和长期负载仍需实服验收。十阶段尚未全部完成。
