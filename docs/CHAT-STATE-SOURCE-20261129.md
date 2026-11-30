# 私聊关闭终态与聊天格式配置快照

StarCore `7ed517fbf603942f3a7afd8f0d080acad9f79292` 已推送开发分支。私聊服务关闭后永久失效，旧命令或其他捕获引用不能通过 initialize 重新激活；模块每次启用创建新实例，读取原检查点后才发布。新实例保留已有历史、聊天对象和屏蔽状态。公开方法签名保持，但关闭后的调用方必须创建新实例。

聊天格式配置经完整候选校验一次发布，重载失败保留原配置及坏文件原字节；读取大小、UTF-8、重复键、YAML 别名／嵌套、规则数量／长度、类型和范围均有限制。无国家占位符使用已加载配置，渲染不访问磁盘。玩家名、国家名和消息作为纯文本 Component 插入，仅管理员配置模板解析颜色语法。高亮保留每个匹配自己的文字，并应用 bold，且只作用于消息正文；修复此前所有命中被替换成第一个命中的问题。

同玩家重复消息原子准入，500 毫秒边界及时间回退均有测试；气泡过期删除比较原值，关闭后不允许发布新消息、频道或气泡。当前 Java 正则仍由管理员配置，数量与文本预算不等于正则执行超时保证。主聊天监听器、气泡实体生命周期、聊天命令 I/O／所有权及实际命令声明属于下一批源码工作，不能将格式器检查点视为完整聊天系统已完成。

最终 **966 项相关 verify／88 必需套件** 全部通过，零失败、错误、跳过或源码漂移，290.859 秒并完成打包。首轮 965 项中 1 个旧恢复测试仍要求关闭实例复活，且日志测试被历史编译排除；已修正恢复契约并移除这一条排除，第二轮实际执行全部必需套件。其余历史排除保持。资源限制为 320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、forkCount=0，离线跳过 JaCoCo／SBOM；不是全 StarCore 回归。

配对公开 API、当前类／资源、sources JAR 和 8 个调用夹具通过。**11 个串行 JVM** 使用真实旧 JAR 写出三个私聊文件，验证升级、强制进程结束后的两次独立重开、损坏／未来 schema／旧写入器变更／未完成写入拒绝，以及清空后重开。三个原文件及备份逐字节保留。Chronicle 产品保持 `53562a2`／1,195 项完整 verify，JAR SHA-256 `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。

本次 native SHA-256 `176bb2a32c8278aaea014bc53eec0c584f4d1ffcc7888bb08796afea25ae87ec`，original `d16ba22009e51b6053ff7138e0b8f10a5df63a6eb71ca3d230bf8f9d3ff810b7`。证据：[摘要](verification/chat-state-source-20261129-summary.json)、[ZIP](verification/chat-state-source-20261129-evidence.zip)，8,121 成员／19,659,946 bytes，SHA-256 `c15082ebf825c5de2fdaacb8bf28122154474f647182a0fa636a6ae3432dc8a7`，逐成员核验通过。前一 Chronicle `f5cc552` [CI 成功](verification/emote-menu-chronicle-ci-20261129.json)，不能据此推断配套 StarCore CI 通过。

本提交 [StarCore CI](verification/chat-state-native-ci-20261129.json)四项检查均因账户付款／额度问题未启动，runner_id=0、steps=0；CI 未验证。

主聊天、气泡／命令、活动／联盟／文化及其余阶段仍继续源码开发。没有启动 Minecraft／Paper／Folia，没有部署或合并主分支；真实玩家交互、跨区域调度、其他插件事件组合及长期负载仍需当前构件实服验收，十阶段未完成。
