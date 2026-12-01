# Enterprise AI Workspace 后端

后端使用 Java 21、Spring Boot 4.1.3 和 Spring MVC。Maven Wrapper 3.3.4 固定使用 Maven 3.10.2。当前后端位于工作区根目录，以下命令在包含 `pom.xml` 和 Maven Wrapper 的目录运行。

## 目录

| 路径 | 用途 |
| --- | --- |
| `src/main/java/com/workspace/backend/` | 应用入口和 HTTP 接口 |
| `src/main/resources/application.properties` | 应用配置 |
| `src/test/java/com/workspace/backend/` | Spring 上下文和 MVC 测试 |
| `.mvn/wrapper/` | Maven 3.10.2 发行版配置 |

## 运行和测试

IDEA 打开后端的 `pom.xml` 作为 Maven 项目，将项目 SDK 和 Maven Runner 的 JRE 选为 JDK 21。CI 作业也应先选用 JDK 21，再调用项目 Wrapper。

Windows PowerShell 示例使用本机的 `F:\jdk`。这些设置只作用于当前会话，可与本机的 Java 11 并存。

```powershell
$env:JAVA_HOME = 'F:\jdk'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd -v
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

macOS 或 Linux 示例中的 JDK 路径需替换为实际安装路径。

```sh
export JAVA_HOME=/path/to/jdk-21
export PATH="$JAVA_HOME/bin:$PATH"
sh ./mvnw -v
sh ./mvnw clean verify
sh ./mvnw spring-boot:run
```

## 健康检查

应用启动后访问 `GET /api/health`。本工程端口为 `8081`。该接口反映应用存活，返回 HTTP `200 OK`，`Content-Type` 为 `application/json`。

```sh
curl -i http://localhost:8081/api/health
```

```json
{
  "status": "UP",
  "application": "enterprise-ai-workspace"
}
```

已有的 `GET /health` 继续返回 HTTP `200 OK` 和 JSON `{"status":"UP"}`。

## 1.4 售后工单草稿

在本仓库直接运行 Maven 的 test 生命周期即可复现课程。工单测试使用真实 Spring MVC、Spring AI ChatClient 和测试 ChatModel，不访问模型服务。

POST /api/ticket-drafts 读取 customerMessage，返回 summary、missingInformation 和 replyDraft。空白或超过 4,000 个 Unicode 码点的输入返回 400，无效模型输出返回 502，等待超过 ticket-draft.timeout（默认 15s）返回 504。应用未获得唯一模型时返回 503 / MODEL_NOT_CONFIGURED，健康检查仍可用。

课程中的模型替身只在测试中注入。后续课程统一使用 DeepSeek API。默认关闭真实模型。仅在需要真实验证时，在 IDEA 运行配置启用 deepseek profile，并给该运行进程设置 DEEPSEEK_API_KEY。默认模型为 deepseek-flash，可用 DEEPSEEK_MODEL 覆盖。应用等待上限为 15 秒，提供方重试上限为一次尝试。真实调用及草稿质量需单独验收。

### 公开仓库与本地运行边界

- DeepSeek 密钥由 Java 后端读取。优先使用进程环境变量 DEEPSEEK_API_KEY，也可使用仓库根目录下由 Git 忽略的 application-secrets.properties，其属性为 local.deepseek.api-key。请将运行工作目录设为仓库根目录。IDEA 中只保存在本机运行配置，请保持 Store as project file 关闭。前端和 HTTP 调用者不需要 DeepSeek 密钥。请勿将它写入源码、共享运行配置、截图、日志或提交。
- 课程服务默认监听 127.0.0.1:8081；当前工单接口没有业务认证，不应在公网或反向代理后直接开放。部署前先实现调用者身份验证、权限及额度控制。
- 工单响应设置 Cache-Control: no-store。模型异常只返回稳定错误码。运行配置关闭模型输入、输出和上游重试诊断日志。
- 如果真实密钥曾被提交或公开，立即在 DeepSeek 后台撤销并轮换。删掉当前文件不能撤回已经公开的值。

## 1.5 React 工单页面

1. 在 IDEA 以默认离线配置启动后端，监听 127.0.0.1:8081。
2. 在 frontend 运行 npm ci，再运行 npm run dev。
3. 打开 http://127.0.0.1:5173，加载虚构示例可直接练习编辑草稿。点击生成经 Vite 开发代理访问 /api/ticket-drafts，离线时后端返回 503，原文和草稿会保留。
4. npm test 验证前端接口契约，npm run build 生成 dist。开发代理仅适用于本地开发。前端不配置 DeepSeek 密钥。

本页面用于虚构工单。接入真实订单前，由后端负责客户身份核验和订单级授权。

## 1.6 人工确认最终回复

加载虚构示例，编辑回复，点击「确认最终回复」。页面显示确认当时的文字。修改原文或回复会恢复待确认。再次生成时，已确认或人工修改的回复会保留，可预览并主动采用新候选。确认仅保留在当前页面，刷新后清除，不发送回复或提交换货。
