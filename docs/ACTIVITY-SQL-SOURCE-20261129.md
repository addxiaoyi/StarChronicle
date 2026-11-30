# 活动 SQL 完整恢复、原行身份与提交核对

StarCore `fce64c7e3b469511c2cf2867f83e2fa7557a7aa9` 将活动 SQL 恢复与写入移到独立存储。恢复在同一事务读取所有活动和参与者，包含已结束／取消的历史，全部校验后才发布当前活动和成员索引。坏枚举、UUID、整数、重复成员、孤儿行与坏 JSON 不再被跳过或回退成 PARTY／PREPARING。已有两张表缺失其中一张时明确拒绝，保留原数据库，不能自动创建空表掩盖数据丢失；两表同时不存在仍按全新数据库初始化，无法凭空识别历史已被同时删除。

普通加入、退出、开始和结束只变更实际变化的行。原参与者 id、UUID 拼写、joined_at、主办人 UUID 拼写和未变化的 metadata 原文字节保持。无变化的活动头不发 UPDATE，避免成员操作依赖 MySQL 的更新行数配置。新比赛类型写入 metadata 并可重启恢复；旧构件从未保存的类型保持未记录。嵌套 metadata 递归不可变，严格拒绝重复键、尾随内容、超 1 MiB 文本或超过 32 层。

写入前以完整原表候选比较当前权威，写后校验完整预期结果，再提交。旧实例不能覆盖后来的成员或原字段修改；触发器改变无关行或既有行时间会回滚。提交抛异常后独立读取完整原／新状态：明确原状态才返回失败，明确新状态才发布，无法核对则隔离到恢复；不把 commit 抛错等同回滚。SQLite 的事务副本已测，MySQL／MariaDB 锁与实际并发组合仍待验。

**1,055 项相关 verify／94 必需套件**全部通过，零失败、错误、跳过与源码漂移，273.343 秒并打包。SQL 专项 34 项，生命周期 13 项、既有事务 7 项及相关社交／聊天回归通过。首次 1,052 项通过后，复核新增“缺一张表拒绝”和“无变化头不 UPDATE”三项，第二轮独立保留；没有改写第一轮证据。320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、forkCount=0，离线跳过 JaCoCo／SBOM且保留历史排除；不是全 StarCore 回归。

配对 API、当前类／资源、sources JAR 和 8 个调用夹具通过。12 个串行 JVM 用真实旧 JAR 创建活动数据库，再执行新构件加入／开始／退出／结束、独立重开、旧实例冲突及七种坏副本拒绝。旧行逐字段比较；原 metadata 附加样本单独标为 SQL fixture，没有伪称旧 JAR 保存过 metadata。坏副本逐文件 SHA-256 不变。首个探针尝试通过正常恢复后，在构造坏 UUID 时把两个参与者改成同一值，被 SQLite 唯一约束拒绝；已保留原脚本与结果，改为只破坏一行后用同一 JAR 完整重跑，未将该失败当作产品通过。

Chronicle 产品仍为 `53562a2`／1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。StarCore JAR `8d95caadafc5c7b085964d68f56308b62489024347c02d2b5a571170fe430270`，original `e4ae0a6379459eb6914b953172f01f5d66ff3ffa6b76e4ff7b99a66b53a17401`。前一 Chronicle `be74990` [CI 十步通过](verification/activity-lifecycle-chronicle-ci-20261129.json)。

本提交 [StarCore CI](verification/activity-sql-native-ci-20261129.json)仍因账户付款／额度未启动，四项 runner_id=0、steps=0；远端测试未验证。

证据：[摘要](verification/activity-sql-source-20261129-summary.json)、[ZIP](verification/activity-sql-source-20261129-evidence.zip)，8,148 成员／19,864,221 bytes，SHA-256 `53a0b52660be427c0204fc51d12ec8bdf5515fc84a11cf5962738f100226051f`，逐成员核对通过。

仍需持久化 applicants／invited、文件模式、取消历史及真实奖励账本，并核对旧 activity_rewards 原行；claimed 不构成到账证明，不据此自动补发。全表候选及历史每次比较仍有线性时间／内存成本，长期容量与多进程压力未验收。联盟／文化、领地收益、政策／租赁／军队、叙事 Boss 等仍有源码工作。未启动 Minecraft／Paper／Folia、未部署或合并主分支；真实玩家流程、多人／跨区域、停服／重启、MySQL 和第三方组合保留实服边界，十阶段未完成。
