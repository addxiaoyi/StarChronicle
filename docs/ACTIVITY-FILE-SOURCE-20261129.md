# 无数据库活动存储与独立进程恢复

StarCore `3c1a358` 在数据库明确关闭时使用 `social-simulation/activity-state.json` 保存活动、参与者／申请／邀请、原始时间、类型与 metadata，包括已结束／取消终态。实际异步创建／加入走单线程有界 I/O 队列，提交后发布缓存；关闭后的排队写入不得执行。SQL 恢复失败不会回退到空文件模式。

文件使用严格 JSON、版本、16 MiB 上限、合作文件锁、原文件指纹、备份及原子替换。陈旧写入、缺失主文件但保留创建标记／备份、非法标记与未完成临时文件均拒绝；失败不发布新状态。旧构件无数据库时没有保存活动，不能补回已经消失的内存数据；切换 SQL／文件配置不自动迁移另一存储。

**157 项相关 verify**、七个必需套件通过，零失败／错误／跳过／源码漂移，打包与格式检查通过，244.344 秒。320 MiB heap、192 MiB metaspace、单 CPU、SerialGC、forkCount=0，保留历史测试排除，离线跳过 JaCoCo／SBOM；不是全 StarCore 回归。前一辅助状态检查点的 1,081 项结果单独保留。

精确配对 API、当前类／资源与 **8 个调用夹具**通过。**14 个串行 JVM**验证旧 JAR 确未落盘、新 JAR 异步创建／加入、三组成员和原时间跨进程恢复、两次只读重开不改文件、取消后终态保留，以及八类坏文件／缺失／未完成痕迹的逐文件 SHA-256 不变。申请由实际存储 API 写入，未将其等同于玩家申请流程验收。

StarCore JAR SHA-256 `2317b0b1b80d6050f082d0abcfecbbde8e59e5a83fc4c0a2e9ed58d002c7dc8f`。Chronicle 产品仍沿用 `53562a2` 的 1,195 项完整 verify，JAR `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。前一 Chronicle 文档提交 `6f23ac5` CI 十步通过；对应 StarCore `9a32359` 四个验证任务均 runner_id=0／steps=0，没有远端测试通过证据，见 [CI 记录](verification/activity-auxiliary-ci-20261129.json)。

证据：[摘要](verification/activity-file-source-20261129-summary.json)、[ZIP](verification/activity-file-source-20261129-evidence.zip)，3,953 个成员逐项哈希核对，ZIP SHA-256 `cebfbde5dce287e769f8fe24da8b6c72105b8232a58fb5bb2cb8c505e8697345`。

后续精确提交 CI：[记录](verification/activity-file-ci-20261129.json)显示 Chronicle `a1d3540` 十步成功；StarCore `3c1a358` 四项验证全部 runner_id=0／steps=0，GitHub 明确说明账户付款失败或需提高额度，未运行远端测试。

奖励账本／实际发放与旧 activity_rewards 对账、联盟／文化、领地收益、政策／租赁／军队及叙事 Boss 仍有源码工作。全文件读取和完整终态历史有线性内存／时间成本；超过预算拒绝写入，长期负载未验收。Windows 目录 fsync 不可用时不承诺断电保证。没有启动 Minecraft／Paper／Folia、部署或合并主分支；当前构件的真实玩家、多人／跨区域、MySQL 与第三方组合继续保留实服验收边界。十阶段未完成。
