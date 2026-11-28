# 主聊天接收者、私有频道与原玩家所有权

StarCore `a15eda9234a25b82c633936804f052ce50626699` 已推送开发分支。增强聊天在 HIGHEST 捕获经过前置表情处理的正文及原事件接收者，取消默认投递，再于原发送者 owner 采集名称／位置，分别在原接收者 owner 发送。禁言在准入和投递前复核；发送者或接收者重连、关闭及退休后，旧队列不向新会话发送。

国家／派对／公会频道仅发送给原事件接收者与捕获成员的交集，投递前再次确认双方仍属于同一原组织；缺少服务或成员身份时明确拒绝，不降级公开广播，也不生成公开气泡。国家身份通过成员索引查询，不遍历实时可变的 Nation 成员集合。本地频道先检查同世界，再比较距离，使用不超过一秒的发送者位置快照；这不构成多玩家或跨服务同时事务。

最多 256 个发送者操作和 4,096 个投递／反馈许可，格式化之前为整个选定接收者集合预留容量。完成、拒绝和关闭均释放许可。新玩家替换旧对象时清理旧格式缓存；即使新 join 监听尚未执行，旧 quit 也不能清理服务器已登记的新对象状态。第三方聊天事件优先级、真实区域调度与长期高负载仍需实服验收。

最终 **979 项相关 verify／89 必需套件** 全部通过，零失败、错误、跳过和源码漂移，295.656 秒并完成打包。第一轮 978 项通过后补查到 quit 早于新 join 的顺序边界，增加一项回归并再次验证，两轮证据保留。配置为 320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、forkCount=0，离线跳过 JaCoCo／SBOM及保留既有排除；不是全 StarCore 回归。

配对公开 API／全部当前类和资源、sources JAR 与 8 个调用夹具通过。11 个串行 JVM 再验旧版私聊三文件升级、独立重开及损坏副本拒绝。Chronicle 产品保持 `53562a2`／1,195 项完整 verify，JAR SHA-256 `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。本次 native SHA-256 `772c011ce8a103a11ccb7e2c83a73103e1a4d415576fc325091d05dbd6d1dbf0`，original `fa96baa4689166c16f512dd840095ec82f796fc823a132c2b2c8b598d73e08b3`。

证据：[摘要](verification/chat-owner-source-20261129-summary.json)、[ZIP](verification/chat-owner-source-20261129-evidence.zip)，8,129 成员／19,686,192 bytes，SHA-256 `b199a86dea36a8d7844570abc85d5ba8df345f23fa1f909460a8aaba0d81f0f6`，逐成员核验通过。前一 Chronicle `afd5e2b` [CI 十步成功](verification/chat-state-chronicle-ci-20261129.json)。

本提交 [StarCore CI](verification/chat-owner-native-ci-20261129.json)仍因账户付款／额度问题未启动，四项检查 runner_id=0、steps=0；CI 未验证。

气泡实际显示／实体生命周期、聊天命令后台重载／原发送者及真实声明、活动／联盟／文化及其余阶段仍有源码工作。没有启动 Minecraft／Paper／Folia，没有部署或合并主分支；当前构件的真实交互、插件组合与全栈 Folia 尚未验收，十阶段未完成。
