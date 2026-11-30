# 表情菜单、原窗口会话与实际命令声明

StarCore `5ef778d3661351c9a2f7fa40633a87bc1a1d4129` 已推送开发分支。菜单每页显示 21 项，分类、动作、上一页／下一页和关闭按钮使用独立槽位。每个槽位捕获实际显示的动作定义，执行时复核原玩家、原窗口和同一份定义；动作被替换、窗口关闭、玩家重连或模块停用后，旧点击不能操作新会话。切换与关闭窗口安排到下一 tick；权限、冷却、目标要求和执行结果都有明确反馈。

`/emote menu`／`gui` 已连接菜单，并在实际 `plugin.yml` 中增加 `emote` 命令、`e` 别名与命令权限。模块通过自身 `JavaPlugin.getCommand("emote")` 绑定，避免捕获其他插件的 `/e`。**此前所有权／自定义动作检查点尚未包含该命令声明，其单元测试不能证明真实服务器已注册命令。** 本检查点补齐描述文件并加入实际资源与外部别名隔离测试。

最终 **953 项相关 verify／84 必需套件** 全部通过，零失败、错误、跳过和源码漂移，303.704 秒并完成打包。320 MiB heap／192 MiB metaspace、SerialGC、单 CPU、forkCount=0，离线跳过 JaCoCo／SBOM并保留既有排除；不是全 StarCore 回归。首次 952 项通过后补充别名隔离；第二轮 953 项有 1 个 Mockito 嵌套 stubbing 夹具错误，修复后第三轮通过。三轮原始证据均保留。

配对公开 API、当前类／资源、sources JAR 与 8 个调用夹具通过；9 个串行 JVM 再验旧自定义动作文件升级、重开和损坏副本拒绝。Chronicle 产品保持 `53562a2`／1,195 项完整 verify；冻结 Chronicle SHA-256 为 `3561a787cf02e343778d22e16bbfc05b15ad12e5e1c68f969cb63c818e2726fc`。本次 native 为 `c48931697047b2624b87c58c6e7252c10d08850840f61f3842621da65ba1a110`，original 为 `c08cebde276b63729758e3f02a2df50226abf8397f53b3a74572a184fd578a7d`。

证据：[摘要](verification/emote-menu-source-20261128-summary.json)、[ZIP](verification/emote-menu-source-20261128-evidence.zip)，12,073 成员／28,980,491 bytes，SHA-256 `a11487aa01c829bba88ac346e6b6661deff3f57b0f288ef29ddfe20c555975c1`，逐成员核验通过。前两检查点的补充 [CI 注解](verification/emote-owner-native-ci-annotations-20261128.json)及[自定义动作 CI](verification/custom-emote-ci-20261128.json)确认 StarCore 任务因账户付款／额度问题未启动，runner_id=0、steps=0，不能记作源码测试失败或 CI 通过；Chronicle `dbed5dd` 的 CI 成功。

本检查点 [StarCore CI](verification/emote-menu-ci-20261129.json)同样因账户付款／额度问题未启动，四项检查均 runner_id=0、steps=0；未记作通过。

主聊天、气泡与聊天命令、活动／联盟／文化及其余阶段仍有源码工作；私聊关闭终态和聊天格式器正在后续验证。没有启动 Minecraft／Paper／Folia，没有部署或合并主分支。真实命令注册／客户端窗口交互、跨区域实体、插件组合及长期负载仍需当前构件自己的实服验收，十阶段未完成。
