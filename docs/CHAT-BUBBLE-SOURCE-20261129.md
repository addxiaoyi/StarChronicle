# 聊天气泡消息版本、实体所有权与可见性

StarCore `458121b89027a3b29b1c702c8eccf8f98f12cd1f` 已推送开发分支。主聊天在接受公开／本地消息后实际触发气泡显示，保留这一条消息、原发送者及原事件接收者。旧显示任务不能把后来的消息显示给上一条消息的接收者；私有频道不生成公开气泡。

气泡在原玩家 owner 创建，ArmorStand 默认对所有玩家隐藏、不持久保存，文字按纯文本设置；Unicode 截断保留完整码点。每个捕获查看者在自己的 owner 按世界、距离、可见性及原消息重新判断 show／hide，不通过共享 customNameVisible 改变其他人的显示。移动使用实体自己的 owner 与异步传送，位置快照最多一秒；这不是跨区域同时事务。

最多 512 个气泡会话、256 个等待创建操作和 4,096 个查看者操作，每会话最多一个在途移动与一批查看者刷新。过期、停用、消息替换、玩家重连或准入失效后，旧会话退休并调度实体清理；传送中的迟到完成再次尝试最终 owner 清理。插件已禁用或实体调度器已停止时可能拒绝清理，此边界仍需当前构件实服验证，不以 nonpersistent 或单元测试宣称停服清理可靠性已经验收。

**1,001 项相关 verify／91 必需套件** 全部通过，零失败、错误、跳过或源码漂移，295.437 秒并打包。新增 9 项气泡所有权／消息与 1 项主聊天接线测试，覆盖初次显示、接收者排除、跨世界、共享可见性隔离、异步移动、迟到清理、重连、坏调度／生成及 Unicode。320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、forkCount=0，离线跳过 JaCoCo／SBOM并保留历史排除；不是全 StarCore 回归。

配对公开 API、当前类／资源、sources JAR及 8 个调用夹具通过；11 个串行 JVM 再验旧版私聊三文件升级、独立重开及损坏副本拒绝。Chronicle 产品保持 `53562a2`／1,195 项完整 verify，冻结 JAR SHA-256 `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。本次 native SHA-256 `a66f3e227e55043a6404736ea6d953f0281300eef755c24f9aa18417a670fd64`，original `602a30a83d0901965d2e2cb54bbacc6c4f7e417a71622ba2329332c8172d0f88`。

证据：[摘要](verification/chat-bubble-source-20261129-summary.json)、[ZIP](verification/chat-bubble-source-20261129-evidence.zip)，4,122 成员／10,288,115 bytes，SHA-256 `15ee395f90c9c742bd8ddca9e1446f53bb0c7465a1837a76cf575a9f0bf446d2`，逐成员核验通过。前一 Chronicle `7e245ce` [CI 十步成功](verification/chat-command-chronicle-ci-20261129.json)。

本提交 [StarCore CI](verification/chat-bubble-native-ci-20261129.json)仍因账户付款／额度问题未启动，四项检查 runner_id=0、steps=0；CI 未验证。

活动服务仍有关闭终态、持久字段、严格完整恢复、原行身份与实际奖励凭据缺口；联盟／文化、领地收益、政策／租赁／军队、叙事 Boss 等继续源码开发。没有启动 Minecraft／Paper／Folia，没有部署或合并主分支；客户端显示、多人／跨区域、插件事件组合、停服与长期负载仍待实服验收，十阶段未完成。
