# 活动结束证据与真实领奖资格

StarCore `419ad1a` 在原活动 SQL／文件提交内固定新结束证据，包括完成 UUID、结束时间、最终成员和主持人；比赛由主持人身份提交去重的最终排名。普通结束不推测名次。实际奖励三个入口改用结束证据，参与者必须在最终成员内，主持人必须匹配，排名必须等于已提交结果；旧人数参数不再决定主持人金额。此检查点尚未实现持久发放账本，后续批次继续处理重复领取、真实分项回执和原玩家 owner。

仅 ACTIVE 且至少两名成员的活动形成新奖励资格。旧 ENDED、未开始和 CANCELLED 记录仍保留，不自动成为可补发奖励。结束后不得重新排位；快照集合不可修改。格式损坏、重复完成 UUID、未知版本、非法时间／成员／排名使完整恢复失败。读取结束资格前重新检查原 SQL／文件权威，陈旧实例进入待恢复状态。主持人提交的比赛排名是原生服务记录的结果，不是战斗或积分自动裁判，也不证明反刷活动或真实在线参与时长。

**201 项相关 verify／12 个必需套件**通过，零失败／错误／跳过／源码漂移，223.890 秒；打包与格式检查通过。首轮 204 项有四个 H2 夹具错误，原始记录保留：活动存储原先明确拒绝 H2，最终改为显式拒绝用例，没有把 H2 包装为已支持。单 JVM、320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、Mockito agent、forkCount=0；保留历史排除，离线跳过 JaCoCo／SBOM，不能称全 StarCore 回归。

两库公开 API／类资源及 **8 个编译夹具**通过。**10 个串行独立 JVM**验证文件和 SQLite 的旧 JAR 结束记录、新 JAR 完成提交、两次只读重开及坏副本拒绝。新完成编号、原时间、成员和排名一致；只读／拒绝时原权威字节 SHA-256 不变。旧记录不获得新资格。

StarCore JAR `b85fff364dcd3bd62295b309821af2421959d52f00a70dcca6138115ed8b1689`，original `df119da60eb25789c86ae79956961d1b70a5c9ebb786b77799df8df529d88308`。Chronicle 产品仍为 `53562a2` 的 1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。

证据：[摘要](verification/activity-completion-source-20261129-summary.json)、[ZIP](verification/activity-completion-source-20261129-evidence.zip)，7,784 成员逐项核验，ZIP SHA-256 `2c0ceef3e2aab91b97cdcd4daaf5e1db2283692e6393b13ee50b19eceec5656a`。前一 Chronicle `cd7acc9` CI 十步通过；StarCore `c66b41f` 四个验证任务均 runner_id=0／steps=0，明确为账户付款／额度问题，见 [CI 记录](verification/activity-legacy-reward-ci-20261129.json)。不能套用为本提交的远端结果。

没有启动 Minecraft、Paper 或 Folia，没有部署或合并主分支。MySQL、当前构件真实玩家／跨区域、长期负载仍需实服验收。奖励账本／发放／领取、旧奖励文件恢复、联盟／文化、领地收益、政策／租赁／军队、旧调度及叙事 Boss 仍有源码工作；十阶段未完成。
