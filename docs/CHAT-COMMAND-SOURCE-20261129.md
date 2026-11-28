# 聊天命令实际注册、原发送者与后台重载

StarCore `4bb4a9bb0720eee44581337e5a9cc7fcac8f6a67` 已推送开发分支。实际 `plugin.yml` 声明 `/chat` 和默认 `starcore.chat` 权限；模块通过本插件命令绑定，关闭时撤销旧执行器／补全器并恢复原处理器，保留后来接管的处理器。此前的聊天代码有执行器而缺少真实声明，本检查点补齐。

命令复制原参数，在原玩家 owner 或控制台全局 owner 检查权限和反馈；频道切换、气泡／高亮状态保持可用，空参数补全与 Locale.ROOT 匹配不读取玩家状态。管理员重载使用有界 I/O 队列，一次只准入一个请求；重连或关闭拒绝尚未开始的操作，保存成功后才报告成功，坏配置明确保留原设置。已经准入的 I/O 可能在玩家断线后完成，结果不会发送到新会话。

格式器使用独立配置锁串行读取和解析文件，消息渲染／关闭不再等待该锁；发布候选时再次检查关闭状态。关闭后排队的重载不能恢复旧实例。文件读取和 YAML／规则预算保持；管理员 Java 正则的运行时间仍无超时保证。

**991 项相关 verify／90 必需套件** 全部通过，零失败、错误、跳过或源码漂移，302.578 秒并完成打包。新增 9 项命令、2 项绑定生命周期及 1 项配置锁隔离测试。320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、forkCount=0，离线跳过 JaCoCo／SBOM并保留历史排除；不是全 StarCore 回归。

配对公开 API／当前类和资源、sources JAR 和 8 个调用夹具通过；11 个串行 JVM 再验旧版私聊三文件升级、独立重开及损坏副本拒绝。Chronicle 产品保持 `53562a2`／1,195 项完整 verify，冻结 JAR SHA-256 `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。本次 native SHA-256 `b317bd12cabbbd27540fa420f9dde27f273f18c423768246215aedb8e93a8e72`，original `a7bddb8a8019bb9a086390928373108d4bd2b50af2de55e69f79198992fcd183`。

证据：[摘要](verification/chat-command-source-20261129-summary.json)、[ZIP](verification/chat-command-source-20261129-evidence.zip)，4,119 成员／10,274,261 bytes，SHA-256 `48dfe35b5ecc2b8678fb14663eef94009458f1a1fbfefd346e01c08e84dd65c4`，逐成员核验通过。前一 Chronicle `1a34524` [CI 十步成功](verification/chat-owner-chronicle-ci-20261129.json)。

本提交 [StarCore CI](verification/chat-command-native-ci-20261129.json)四项检查仍因账户付款／额度问题未启动，runner_id=0、steps=0；CI 未验证。

气泡实际显示／实体生命周期正在下一批源码验证；活动／联盟／文化、领地收益、政策／租赁、叙事 Boss 等仍有源码工作。没有启动 Minecraft／Paper／Folia，没有部署或合并主分支，当前构件实际命令注册、多人操作、跨区域实体、其他插件组合及长期负载仍待实服验收；十阶段未完成。
