# 活动服务关闭、数据库准入与原玩家通知

StarCore `392ffbc4c21a6ad3d31f8f25c67d6c483d70f108` 新增永久关闭终态，重复初始化与关闭后的业务变更明确拒绝。SocialSimulationModule 关闭实际持有的活动服务，SocialModule 只关闭自己创建的独立实例；共享服务的使用者退出不会误关权威。

活动最多保留 256 个待处理写入。关闭拒绝尚未准入的数据库任务，等待已准入 SQL 返回；已提交但尚未回包的任务保留数据库结果，旧缓存不再发布，并明确提示恢复后再试，不能解释为已回滚。执行器 future 被取消时，正在运行的 SQL 仍占用对应活动；回包丢失后实例要求恢复，禁止后续变更。调用方取消自己拿到的 future 也不会撤销已经准入的写入。纯活动状态发布使用服务锁，不再依赖旧 Bukkit 全局主线程任务。

关闭中五秒等待只覆盖取得服务锁后跟踪的异步 SQL；同步 SQL、通知回调与整个模块停用不具备总计五秒上限。超时或中断保持终态并报告可能仍有提交，不宣称回滚或新实例可以立即接管。数据库事务完整性、跨进程并发和全部持久字段仍见后续待办。

通知最多 4,096 个玩家操作，在数据库准入前捕获原玩家，名称采样与消息发送回到该实体 owner，重连替代实例收不到旧回包。邀请人须是活动已有参与者；提示改为打开已有社交活动菜单。活动奖励提示明确“待处理／尚未确认到账”，旧 claimReward 只是删除内存确认项，不能作为声誉到账凭据。读取活动、参与者、申请／邀请集合及索引返回独立只读快照；当前内部 metadata 值为比赛类型字符串，未来接入嵌套 JSON 时仍需递归隔离。

**1,021 项相关 verify／93 必需套件**全部通过，零失败、错误、跳过和源码漂移，280.141 秒并打包。包含 13 项新增生命周期／SQLite／owner 竞态测试、7 项既有事务测试及模块所有权断言。使用 320 MiB heap、192 MiB metaspace、SerialGC、单 CPU、forkCount=0，离线跳过 JaCoCo／SBOM，保留历史排除；不是全 StarCore 回归。

首轮 1,021 项出现 1 failure／3 errors，原日志和完整快照保留：Mockito 可变参数展开错误导致恢复查询失败，重新 stubbing 时调用旧 answer 打开 SQLite 连接，造成临时目录清理错误。第二轮修正 getRawArguments 与 doAnswer 后通过，没有删除失败证据。

配对公开 API、当前类／资源、sources JAR 和 8 个调用夹具通过；五个独立 JVM 使用真实旧 JAR 写入 SQLite，再验证新 JAR 读取、排队关闭、已提交迟到回包及独立重开。原活动字段、参与者 id 与 joined_at 逐值保持。此处仅验证新增活动与只读／关闭路径，**没有证明既有活动修改时保留参与者原行**；该旧写法仍待替换。

Chronicle 产品保持 `53562a2`／1,195 项完整 verify，JAR SHA-256 `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。StarCore JAR SHA-256 `43d060072ed2da6f3c14fd6145e6f14d6e46b96ac92761eb0b216e1feb153cf9`，original `876c911f2ec89af812cc6af0595bf80afeddd39dee5405d2c3ddbf676c626f4b`。前一 Chronicle `2371faa` [CI 十步成功](verification/chat-bubble-chronicle-ci-20261129.json)。

本提交 [StarCore CI](verification/activity-lifecycle-native-ci-20261129.json) 因账户付款／额度问题未启动，四项检查 runner_id=0、steps=0；这不是远端测试执行后的源码失败，也不是通过。

证据：[摘要](verification/activity-lifecycle-source-20261129-summary.json)、[ZIP](verification/activity-lifecycle-source-20261129-evidence.zip)。归档保留两次源码快照、测试报告、构件指纹、配对结果、探针与数据库副本；8,076 成员、19,813,620 bytes，SHA-256 `f062d562c30a606a193330266ab9e8aa97f67f6c091bc36e2f4e16ec23c1f3e4`，逐成员核验通过。

活动仍需严格完整恢复、metadata／申请／邀请持久化、原参与者身份与时间保留、文件存储、旧奖励表核验和真实奖励凭据。旧 `activity_rewards` 存在 claimed 列，但它不是实际到账证明，不能据此自动补发。联盟／文化、领地收益、政策／租赁／军队、叙事 Boss 等仍有源码待办。未启动 Minecraft／Paper／Folia，未部署或合并主分支；真实命令与玩家流转、停服／重启、多区域、第三方组合、MySQL 和长期负载仍需当前构件实服验收。十阶段未完成。
