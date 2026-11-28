# 管理员只读奖励核对入口

StarCore `2bd0e41` 接通真实 `/socialsim activity audit <完整玩家UUID> [续读位置]` 与 `pending [续读位置]`，要求 `starcore.social.admin`，保留 `starcore.social` 基础权限。audit 查看指定玩家全部领取分项，pending 只列含 DISPATCHED／UNKNOWN 的记录；两者每页 20 条，后台读取并回复原管理员 owner。显示申请金额、状态、玩家 UUID、完成 UUID、领取操作 UUID 和日期，供独立核对，不调用发奖服务、不更改状态、不自动补发。

服务新增 `getUncertainRewardClaims`，每页最多 100；全局续读位置包含活动 ID、类别、玩家 UUID，避免同一活动多名玩家的相同奖励类别跨页丢失。PREPARED、CONFIRMED、REJECTED 不冒充结果未知；本人原查询权限和范围保持。非法 UUID／超长游标在队列前拒绝，管理员重连后旧 I/O 不向替换会话返回数据。

**335 项相关 verify／22 个必需套件**通过，零失败／错误／跳过／源码漂移，247.594 秒；新增 3 项实际命令路径测试、2 项服务分页／状态测试，打包和格式检查通过。320 MiB heap、192 MiB metaspace、SerialGC、单 CPU、Mockito agent、forkCount=0 串行验证，保留历史排除并离线跳过 JaCoCo／SBOM，不称全 StarCore 回归。

公开 API／类资源与 **8 个编译夹具**通过。**4 个独立 JVM**在上一批冻结构件生成的文件／SQLite 副本各重开两次，验证未决分页、本人记录及原领取操作保持；所有副本文件的 SHA-256 不变，探针没有构造任何奖励提供者。此批只读变更不重复宣称上一批 39 JVM 的全部语义已在新 JAR 重验；其对应 330 项及旧构件指纹仍单独保留。

StarCore JAR `f7205112e5214a9c6413ba58f9ce983012165ddcda2872545908fba48a2939cf`，original `0490089313f442f3ddb40233a3f7a965e373c9d2c7eaed7a44098f0fa508ee51`。Chronicle 产品仍为 `53562a2`／1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。证据：[摘要](verification/activity-reward-audit-source-20261129-summary.json)、[ZIP](verification/activity-reward-audit-source-20261129-evidence.zip)。ZIP 3,929 个成员逐项验证，SHA-256 `548486d5598052d2b3ebffe8457cebb53da2ed53b91e253d4404e18348fb94eb`。前一 Chronicle `11d8e2a` CI 十步成功，StarCore `eeec37f` 四个验证任务因账户付款／额度限制未启动，见[精确 CI](verification/activity-reward-settings-ci-20261129.json)。本检查点随后核对：Chronicle `6bf339a` CI 十步全部成功；StarCore `2bd0e41` 四个验证任务仍因账户付款／额度限制未启动，runner_id=0、steps=0，见[本批精确 CI](verification/activity-reward-audit-ci-20261129.json)。

查询入口提供核对材料，尚无共同操作键的提供者独立到账查询或核对后变更协议。余额变化和已解锁称号不能单独证明某次奖励到账；未知分项继续保持未知。声誉／影响力禁用数据库时的内存实现仍需持久化源码；联盟／文化、领地收益、政策／租赁／军队、旧调度和叙事 Boss 等继续待办。没有启动 Minecraft／Paper／Folia、部署或合并主分支；当前构件实服、Folia 跨区域、MySQL 并发、第三方组合和长期负载仍待验收，十阶段未完成。
