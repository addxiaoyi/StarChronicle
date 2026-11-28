# 奖励配置、节日日历与独立称号回执

StarCore `eeec37f` 已将活动奖励配置严格读取为实例快照。重复 YAML 键、错误字段／类型、非有限数字、超界倍率／概率／波动、非整数金额、非法节日日历、重复或不支持的 bonus 类型均在构造时明确拒绝，不使用 Bukkit 宽松 getter 将错误当默认值。文件最多 1 MiB、解析最多 256K code points，缺失时使用随构件打包的默认资源；不改写已有管理员配置。

任一节日可配置公历 `month`、`day`、`duration`、`enabled`；周年不再固定忽略配置。窗口支持跨月和跨年，2 月 29 日只在闰年开始，重叠按奖励服务 `HolidayType` 的声明顺序选择第一个。春节仍是公历配置窗口，需要按当年设置，不宣称自动农历换算。日期取服务器时区的首次领取日，单次准备只取一次日期，重复领取沿用已存计划。

`bonus_rewards` 支持 REPUTATION、INFLUENCE、MONEY，各一条。新计划数值为 `floor(基础及连续加成 × 节日倍率 × 全局倍率) + floor(节日额外金额 × 全局倍率)`；主持和排名仍使用原有各自基础规则。配置中的节日称号通过独立 HOLIDAY_TITLE 分项发放，与主持／排名／连续称号分别记录回执；相同称号 ID 仅派发一次。拒绝或未知分项不覆盖其他已确认结果，也不自动重试。已存在的旧计划不补加新节日奖励，不重新计算或随机。

首次出现 HOLIDAY_TITLE 时，**奖励账本**升级到 version 2；没有该分项的旧计划保留 version 1。完成证据的 version 2 是另一层既有协议，二者不可混同。旧 `915b834` 能读旧奖励账本，但明确拒绝新奖励账本 version 2。新版拒绝带节日称号却降为 version 1、或 version 2 中已无节日称号的副本。不能直接用旧构件覆盖运行新数据。

**330 项相关 verify／21 个必需套件**通过，零失败／错误／跳过／源码漂移，233.453 秒；含 22 项新配置／发放测试和 33 项启动配置测试，打包与格式检查通过。前两轮各有 330 项、2 failures：仓库已有同包 `HolidayType` 与 `ActivityRewardService.HolidayType`，通配导入使解析器／测试误用前者；最终显式导入奖励服务枚举。第一轮 Optional 比较和第二轮枚举身份断言的失败原样保留；独立诊断 JVM 只证明显式导入时正常，不代表当时聚合测试已通过。320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、Mockito agent、forkCount=0；保留历史排除，离线跳过 JaCoCo／SBOM，不称全 StarCore 回归。

公开 API／类资源与 **8 个编译夹具**通过。**39 个串行独立 JVM**全部通过：12 个原奖励账本、13 个旧 YAML 完整恢复、14 个节日文件／SQLite 副本。节日探针用旧 JAR 先保存原计划，新 JAR 保存独立双称号与金额，修改配置后两次重开仍保留计划且不调用提供者；旧构件和两种损坏副本拒绝，权威文件哈希保持。提供者均为明确的 mock 回执，没有实际发币或服务器。

StarCore JAR `8a56499d62225e737ba6eae4e8ea1dcf6842f590c2b1163ca77765a15b3953f4`，original `598b5a72d85075ea5c82c59bbddceb72a8994a4c9ee05f87ab67a9586409cf54`。Chronicle 产品仍为 `53562a2`／1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。证据：[摘要](verification/activity-reward-settings-source-20261129-summary.json)、[ZIP](verification/activity-reward-settings-source-20261129-evidence.zip)。ZIP 11,952 个成员逐项验证，SHA-256 `6e003fcbaa65003592529dfa11b81c376a942c639da4821fb3e4215c9d61afb5`。前一 Chronicle `4b167e5` CI 十步成功；StarCore `915b834` 因账户付款／额度限制未启动，见[对应 CI](verification/activity-reward-state-ci-20261129.json)，新提交另行核对。

称号 ID 必须由实际 TitleService 配置；不存在或已解锁返回拒绝，不伪造新称号。提供者确认仍非跨服务共同持久事务；声誉／影响力禁用数据库时的内存实现、独立到账回执／幂等与未知结果核对仍需源码。管理员只读查询正在下一批开发，不能当作已完成自动对账。联盟／文化、领地收益、政策／租赁／军队、旧调度和叙事 Boss 等继续待办。没有启动 Minecraft／Paper／Folia、部署或合并主分支；当前构件实服、MySQL、Folia 跨区域、第三方组合及长期负载仍待验收，十阶段未完成。
