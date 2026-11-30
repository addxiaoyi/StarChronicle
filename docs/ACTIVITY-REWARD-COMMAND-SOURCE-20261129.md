# 玩家活动生命周期与领取命令

StarCore `29ff7da` 已接通真实 `/socialsim activity` 路由：`join`、`leave`、`start`、`end`、`cancel`、`rank`、`claim`、`completed` 和 `rewards`。新动作要求 `starcore.social`；主持人开始／结束／取消由服务层复核身份。普通 `end` 不生成比赛名次，`rank` 接收依次排列的完整 UUID，拒绝重复或非最终成员，并在结束比赛时固定结果。排名领取从服务证据读取名次。

存储操作进入有界后台队列，反馈回到原玩家 owner。领奖贯通命令原玩家与奖励服务准入；重连不能改为替换会话。排队命令保留当时的奖励服务实例，旧实例关闭后不会转用重载的新服务。`completed` 和 `rewards` 仅查询本人最终参与／主持资格或本人领取记录，每页 20 条并提供续读位置；公开活动显示 ID、分页和操作说明。领取记录按分项显示申请金额及待发放／已提交待核对／服务已确认／未接收／结果不明，不把计划值说成实际账户增量。

**250 项相关 verify、18 个必需套件**通过，零失败／错误／跳过／源码漂移，228.797 秒；打包与格式检查通过。8 项真实命令路径测试覆盖主持人和成员权限、最终排名、本人分页、重复领取、I/O 前与服务准入处重连、旧服务替换、关闭和未就绪。这里的 owner／提供者是明确的测试夹具，不是实服玩家验证。首轮 249 项中，命令 7 项通过，两个旧模块注册测试因未设置活动服务夹具报空指针；补齐夹具后保留全部原断言，首轮记录完整归档。

冻结 JAR 的公开 API／类资源与 **8 个编译夹具**通过；沿用奖励账本副本工具的 **12 个独立 JVM**通过文件／SQLite 升级、只读重开、已确认与未决派发不重放、坏副本拒绝及旧 `419ad1a` 构件拒绝 version 2。使用 320 MiB heap、192 MiB metaspace、SerialGC、单 CPU、Mockito agent、forkCount=0 串行验证；保留历史排除并离线跳过 JaCoCo／SBOM，不称全 StarCore 回归。

StarCore JAR SHA-256 `a4ea217674ec79b00eaababf53bdfec30cfc844792080e6b423cb7d6daf256bc`，original `a9016457555ded3cf52e767dd7c28033baf85f8d5fffd3bdcd5db3ad8e687d4b`。Chronicle 产品仍为 `53562a2`／1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。证据：[摘要](verification/activity-reward-command-source-20261129-summary.json)、[ZIP](verification/activity-reward-command-source-20261129-evidence.zip)。ZIP 7,826 个成员逐项验证，SHA-256 `f3db78eaedc7966da774997df59bfba62b542d607877cfb79ea68cd99fa85a9e`。上一批 Chronicle `dc64eda` CI 十步成功，StarCore `526d2fe` 因账户付款／额度限制未启动，详见[精确 CI 记录](verification/activity-reward-ledger-ci-20261129.json)，不移用于新提交。

旧奖励 YAML 严格恢复、配置与节日发放、未知派发核对入口及上游持久能力仍需源码工作。完成证据只表示原生最终成员与主持人提交结果，不证明参与时长或自动裁判；端到端严格一次仍缺共同幂等提交和独立账户查询。联盟／文化、领地收益、政策／租赁／军队、旧调度、叙事 Boss 等继续待办。没有启动 Minecraft／Paper／Folia、部署或合并主分支。当前构件真实玩家操作、Folia 跨区域、MySQL 并发、第三方组合和长期负载仍待实服验收，十阶段未完成。
