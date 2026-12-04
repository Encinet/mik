# 跨端契约与互通测试

此目录存共享夹具及互通测试的客户端入口。启动真实 `mikd` 的 Java 互通用例及测试后端在 [`src/test/java/org/encinet/mik/integration/mikd/`](../../src/test/java/org/encinet/mik/integration/mikd/)。

- `schema-v1.pb`：protoc 36.1 生成的首版 IPC 描述符，供后续字段和枚举检查。未部署的草案不进入基线。已独立版本化的聊天流不与首版聊天做兼容比较；共享玩家和外部身份类型仍在 v1 检查范围内。
- 自动链接规则及行为用例随 mikd 解析器维护。Paper 的原生链接导入另由组件测试验证。[链接用例](../../services/mikd/src/domains/chat/links/cases.json)
- `hello-v1.textproto`／`hello-v1.bin`：v1 `PAPER_STATE` 握手样例，Java 和 Rust 各自验证 Protobuf 编解码。
- `schema-music-v2.pb` 和 `music-v2.textproto`／`music-v2.hex`：独立音乐契约和媒体打开请求。协议检查保留冻结的 v1 描述符，同时断言退役的音乐消息未重新进入运行时协议。
- `assistant-blocks-v6.textproto`／`assistant-blocks-v6.hex`：用 protoc 36.1 编码的富文本回复，包含标题、嵌套清单、混合样式链接、原位追问、表格与代码块。Java 和 Rust 验证布局、片段顺序、目标和编解码。
- `assistant-tools-ask-v9`／`assistant-tool-call-v9`（各有 `.textproto` 与 `.hex`）：验证随提问声明工具、按名称回调 Paper，以及实例内用于绑定玩家和回合的字段。
- 控制通道以四字节大端长度加 Envelope 分帧；零长度、超过 256 KiB 和无符号溢出前缀在分配正文前拒绝。目录、歌词及媒体租约走[独立音乐通道](../../docs/music-architecture.md#播放会话与媒体传输)，先协商 `MIKM` v2 和输出能力，错版时拒绝，不改变共享 v1。
- 音乐前缀 `4d 49 4b 4d 00 02` 后跟一个能力位图字节：位 0 为 `ENCODED_AUDIO` v1，位 1 为 `NOTE_EVENTS` v1。服务端回送支持的交集；交集为空则关闭连接。新表示或新表示版本分配新位，不改旧位含义。
- `./gradlew mikdInterop`：Java 客户端与真实 `mikd` 互通。控制台测试注册两个提供方，经管理 CLI 提交命令和请求历史页，检查命令与日志查询可并行。音乐测试用管理 CLI 在临时曲库入库和校订多轨歌词，不建立共享 IPC 会话；验证目录翻页、批量查 ID、音符租约，以及重启后精确读取同一媒体版本和歌词修订。

冻结样例用于检查编解码、消息语义及退役字段是否被误用。Java 和 Rust 的 socket 测试验证：业务能力不匹配时拒绝对应请求，基础状态查询仍可用。私网聊天接口的夹具使用临时实例的测试凭据，验证缺失、错误或重复的授权头会在读取正文前被拒绝。进程测试以 `--instance` 启动隔离实例，使用临时数据目录和端口，不登录真实外部服务。真实平台、游戏权限及上线验收见[部署手册](../../deploy/mikd/README.md#部署验收)。

## 网页聊天互通

`./gradlew chatInterop` 用 MikWeb 浏览器客户端经本机 HTTPS 代理连接 mikd。夹具提供网站授权，mikd 验证连接绑定并建立租约。客户端默认取相邻的 `mikweb`，可用 `-PwebChatProject=<路径>` 指定。[网页聊天协议](../../docs/web-chat.md)

在 MikWeb 目录执行 `bun install --frozen-lockfile` 和 `bunx playwright-core install chromium --only-shell`。可用 `MIK_CHAT_CHROMIUM` 指定已有 Chromium。用 `MIK_CHAT_BROWSER=firefox` 改用 Playwright Firefox，`MIK_CHAT_FIREFOX` 可指定 Firefox 可执行文件。代理夹具用 OpenSSL 生成临时证书，Chromium 只信任该证书的公钥指纹，代理通过 HTTP Upgrade 回源到 mikd 的环回端口。

- **握手与登录。** 校验路径、Origin 和版本，拒绝未知或重复票据及无效密钥证明，核对网站登录与通道绑定。独立页面和共享标签页均须等待 WebSocket 与 HTTP 两项授权，关闭其中一页后另一页仍可读历史。退出时验证撤权。
- **实时消息与历史。** 验证公共和管理发言、分页、游标恢复、读取受阻时的实时投递，以及 Wiki 链接和游戏提及跨端呈现。
- **设备与私聊。** 验证网站授权成功后自动登记私聊端点，以及同一账号的两条在线连接接收加密消息。测试在线双向建钥、两名发送者并发向同一账号投递、发送端回显、对端解密回执及第三方隔离，并验证拒绝私聊历史和网页离线时的加密投递。游戏可读投递走绑定游戏登录的一次性密钥，加密投递在游戏内只显示提醒。
- **换钥与断线。** MikWeb 的 `bun run test:chat` 验证登记公钥验签、同时建钥、64 个序号与 10 分钟上限、挂起恢复，以及断线后的发送状态。mikd 的 Rust 测试验证登记受当前租约约束、每条连接只接受一个公钥，以及撤权后停止私聊路由。

用 `MIK_CHAT_NO_DEFLATE=true ./gradlew chatInterop` 验证原文记录。输出 `PRIVATE_SAMPLE` 比较首条和同代后续私聊的上行 JSON 字节数及解密回执时延。
