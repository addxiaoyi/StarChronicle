# 禁用数据库时的声誉完整持久化

StarCore `674bf19` 已推送。`ReputationServiceImpl` 在未启用数据库时使用 `social-simulation/reputation-state.yml`，将四维余额与完整实际变更历史作为一个原子检查点提交，写入成功后才发布余额、返回成功和派发事件。SQLite／MySQL 仍使用原事务存储；本批不提供数据库与文件模式之间的自动迁移。

恢复严格核对字段、整数、规范 UUID、递增时间、原因维度与实际 delta，并从零逐项重放历史，核对最终维度、总值和最后时间。重复键、未知字段、空文件、未来版本、不配对的余额／历史、损坏数据、未完成临时文件和遗留证据下的缺失文件均整体拒绝。写入使用同进程锁、跨进程文件锁、原文件 SHA-256、保留上版原字节的备份与原子替换。失败实例持续隔离；恢复失败会中止真实模块启用，不能注册空的可写服务。

普通查询读取实例最后成功接受的内存快照，不为每次玩法查询扫描磁盘。其他实例提交后，本实例可继续看到旧快照；下一次写入会检查指纹、拒绝覆盖并隔离该实例。每玩家查询仍最多返回 1,000 条，但不删除旧历史。文件模式的明确容量为全库 10,000 条变更、4,194,304 个 Unicode 码点和 16 MiB 字节，任何预算耗尽都拒绝新提交，不裁剪证据。序列化输出逐段限长，控制字符以转义文本保留，避免 YAML 二进制标记和转义膨胀绕过检查。

**404 项相关 verify／28 个必需套件**通过，零失败／错误／跳过／源码漂移，243.297 秒；包含实际奖励提供者成功、封顶和写入失败后 UNKNOWN 的回执，以及独立服务重开后不重放。打包和格式检查通过。320 MiB heap、192 MiB metaspace、SerialGC、单 CPU、Mockito agent、forkCount=0 串行运行；离线跳过 JaCoCo／SBOM，保留仓库原有排除，不称全 StarCore 回归。`ReputationEventTriggerDiagnosticsTest` 在原 pom 的编译和运行排除项中，本批未执行、不计为通过。

首轮 404 项／1 failure／1 error 的源码和报告完整保留：新增控制字符容量用例暴露默认 YAML 二进制序列化问题；另一个是新增模块夹具在 Mockito `thenReturn` 内再次设定 mock。最终修复包括转义文本序列化、真实控制字符恢复断言和夹具初始化顺序。首轮把历史排除的诊断类列入必需套件而未执行的记录也保留；最终必需套件列表明确为 28 项。

公开 API／类资源与 **8 个编译夹具**通过。**29 个独立 JVM**验证冻结旧／新 JAR：四维值、零和封顶实际 delta、完整历史与时间重开，后续追加和原字节备份，陈旧写入、独立进程持锁、失败隔离，十类坏副本整体拒绝及字节不变，以及真实 ActivityRewardService 与提供者重开后不重复应用。旧 `2bd0e41` 文件模式只写内存，新版没有可迁移的旧余额；旧版也会忽略新文件并从零运行，不能据此宣称旧历史恢复或安全降级。

StarCore JAR `c504af095e46ba141bab335078363bba1a93102340a69a4e595f4706ec00b478`，original `e5072bd34fceb0d5cbd825ede552ae92563c3bcb4792daa38ef9eca0fd1cd131`。Chronicle 产品源码仍为 `53562a2`／1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。证据：[摘要](verification/reputation-file-source-20261129-summary.json)、[ZIP](verification/reputation-file-source-20261129-evidence.zip)。ZIP 7,977 个成员逐项核验，SHA-256 `a8771047ac9ce69301857a4670e931f6bda905ce5b739a8f76f9e37d0d6bb3a7`。上一批 Chronicle `6bf339a` CI 十步成功；StarCore `2bd0e41` 因账户付款／额度未启动，见[精确 CI](verification/activity-reward-audit-ci-20261129.json)。本检查点随后核对：Chronicle `136fb85` CI 十步全部成功；StarCore `674bf19` 四个验证任务因账户付款／额度限制未启动，runner_id=0、steps=0，见[本批精确 CI](verification/reputation-file-ci-20261129.json)。

声誉封顶后，奖励计划的申请金额仍可能大于实际增加值；CONFIRMED 表示提供者成功与奖励账本回执保存，仍不等于共同事务或操作 ID 对账。影响力文件持久化、提供者独立到账查询／幂等及核对后状态变更仍需源码；关系网络、联盟／文化、领地收益、政策／租赁／军队、旧调度和叙事 Boss 等继续核对推进。Windows 目录 fsync 不可用，不能声称硬件断电耐久已验收。没有启动 Minecraft／Paper／Folia、部署或合并主分支；当前构件实服、Folia 跨区域、MySQL 并发、第三方组合和长期负载仍待验收，十阶段未完成。
