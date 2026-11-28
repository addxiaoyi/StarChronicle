# 旧奖励数据完整恢复与倍率提交

StarCore `915b834` 把 `activity_participation.yml` 与 `reward_history.yml` 作为一个候选完整校验；合法旧文件保持原字节，并在首次写入前生成带原 SHA-256 的备份。新 `social-simulation/activity-reward-state.yml` 统一保存连续参与天数／日期、旧今日记录／日期、全局倍率、旧历史及原保存时间。旧 `loadStreaks`／`loadRewardHistory` 和对应 save 入口均处理完整候选，避免部分加载或独立覆盖另一半数据。

恢复拒绝重复 YAML 键、非法 UUID、非整数或溢出计数、未配对的连续天数／日期、非法日期／倍率、非列表历史、坏条目、未知字段及历史总数不匹配。读取失败不会跳过行继续发奖；加载／提交失败的服务实例永久隔离，只有修复完整证据后创建新实例才能恢复。模块仅在完整加载成功后发布奖励服务，失败候选会关闭。首次实际 grant 也保证旧数据已加载，不会在模块显式加载前按默认倍率发放。

全局倍率修改和每日旧记录重置先提交完整候选再发布；各旧保存入口统一合作文件锁、原文件指纹、原子替换与上次文件备份。陈旧实例、外部改写、未完成 `.tmp`／`.bak.tmp`／`.delete` 及有迁移证据却缺失主文件时均拒绝继续覆盖或发奖。关闭与同步状态操作串行，旧实例不能重新打开。旧历史只表示旧申请记录，不转为到账证明；新领取仍使用活动账本。历史汇总遇到整数溢出明确失败。连续参与展示按当前日期判断过期，不擦除原证据日期。

**275 项相关 verify／19 个必需套件**通过，零失败／错误／跳过／源码漂移，236.813 秒；打包、格式检查与公开 API／类资源／**8 个编译夹具**通过。新增 24 项状态测试及一个模块候选失败测试覆盖迁移、完整读取、真实 grant 的旧倍率、坏行拒绝、陈旧写入、来源改写、缺失文件、未完成证据、写锁竞争和失败后隔离。单 JVM、320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、Mockito agent、forkCount=0；保留历史排除，离线跳过 JaCoCo／SBOM，不称全 StarCore 回归。

**25 个串行独立 JVM**通过：12 个验证原奖励账本文件／SQLite 和旧 `419ad1a` 拒绝 version 2；13 个用旧 `29ff7da` 的真实序列化器生成两份旧 YAML，再用新 JAR 迁移、两次只读重开、旧实例覆盖拒绝、旧版本改写检测及五种坏副本拒绝。只读和拒绝过程逐项核对所有保留文件的 SHA-256；没有 Minecraft 进程或真实经济提供者。

StarCore JAR `0bf3b0ac279f55c0d7bcb922316bbbb7219249758c4c97fccd2be20b8b96ebdb`，original `64d89b4864dc7560297348a8d7bd46365b28c35c8ab1aaf8c4bbc20c4955516c`。Chronicle 产品仍为 `53562a2`／1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。证据：[摘要](verification/activity-reward-state-source-20261129-summary.json)、[ZIP](verification/activity-reward-state-source-20261129-evidence.zip)。ZIP 4,048 个成员逐项验证，SHA-256 `4d73b75727bf6bb9121c88ecaf4fbc9d0db374ef3f1da8a4e4144ee7d627475f`。前一 Chronicle `b02a6ff` CI 十步成功；StarCore `29ff7da` 因账户付款／额度限制未启动，见[对应 CI](verification/activity-reward-command-ci-20261129.json)。新提交须独立核对 CI。

旧 JAR 不理解新的统一 YAML 文件，仍可读取并改写原两份旧文件；探针验证新 JAR 随后检测指纹变化并拒绝恢复，**不代表旧 JAR 被阻止或支持安全降级**。回退需要一致的完整备份及奖励提供者核对。主文件和原来源均须保留；修复不自动选用 `.bak`。单文件上限 16 MiB、解析上限 4M code points，超限明确拒绝；未认证硬件掉电后的目录持久化、跨主机文件系统或无限历史容量。

奖励配置的严格读取、实际周年日期／节日分项、未知派发核对入口、上游幂等与持久能力，以及联盟／文化、领地收益、政策／租赁／军队、旧调度和叙事 Boss 仍是源码工作。没有启动 Minecraft／Paper／Folia、部署或合并主分支；当前构件真实玩家／跨区域、MySQL、第三方组合和长期负载仍待实服验收。十阶段未完成。
