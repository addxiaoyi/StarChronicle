# 活动申请／邀请持久化与取消终态

StarCore `9a32359485c8b5500570889a6c84a81b42807178` 新增版本化辅助表与共享写入闸门。旧活动逐条迁移为“历史未记录”，不虚构旧邀请／申请；新活动从创建起记录完整集合。活动头、参与者和辅助集合在同一事务内校验与提交。恢复严格拒绝缺行、孤儿行、重复 UUID、非法 JSON、未来版本和不完整表对。取消保留 CANCELLED 终态、原活动与参与者，重开后不再列为当前活动。

**1,081 项相关 verify／95 必需套件**通过，零失败／错误／跳过／源码漂移，打包与格式检查成功；320 MiB heap、192 MiB metaspace、单 CPU、SerialGC、forkCount=0，311.422 秒。保留原有测试排除；离线跳过 JaCoCo／SBOM，不称全 StarCore 回归。

精确配对 JAR 的公开 API、类／资源和 8 个调用夹具通过。13 个串行 JVM 从真实旧 JAR 创建 SQL 数据，检查新 JAR 升级、两次独立重开、取消后恢复及 7 类损坏副本；正常升级原行保持，坏副本 SHA-256 不变。申请字段由实际存储 API 写入，未声称已验证玩家申请流程。Chronicle 产品沿用 `53562a2` 的 1,195 项完整 verify；其最近文档提交 `8f81fb2` 的 [CI 十步通过](verification/activity-sql-chronicle-ci-20261129.json)。

当前 StarCore JAR SHA-256 `cc93c4bb02c6277988894d157673cd06dcc5d87a5163559f50d81349331c8842`；Chronicle JAR SHA-256 `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。证据：[摘要](verification/activity-auxiliary-source-20261129-summary.json)、[ZIP](verification/activity-auxiliary-source-20261129-evidence.zip)，4,095 个成员逐项哈希核对，ZIP SHA-256 `3bffdd532af52971f1d2df2447f6087c900413f540268d77d23871f0d6baeb68`。

扩展表和闸门同时被删除后，原表无法证明其曾经存在；保留整套备份，不删除标记重新初始化或让旧写入者并行操作。文件模式、实际奖励与旧奖励行核对、联盟／文化、领地收益、政策／租赁／军队及叙事 Boss 等仍有源码工作。没有启动 Minecraft、部署或合并主分支；MySQL／MariaDB 的实际锁、当前构件的玩家／跨区域流程、第三方组合与长期负载仍待实服验收。十阶段尚未完成。
