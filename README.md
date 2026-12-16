# Enterprise AI Workspace 后端

后端使用 Java 21、Spring Boot 4.1.3 和 Spring MVC。Maven Wrapper 3.3.4 固定使用 Maven 3.10.2。当前后端位于工作区根目录，以下命令在包含 `pom.xml` 和 Maven Wrapper 的目录运行。

## 目录

| 路径 | 用途 |
| --- | --- |
| `src/main/java/com/workspace/backend/` | 应用入口、工单 HTTP 接口、模型适配与草稿解析 |
| `src/main/resources/application.properties` | 应用配置 |
| `src/test/java/com/workspace/backend/` | Spring 上下文和 MVC 测试 |
| `.mvn/wrapper/` | Maven 3.10.2 发行版配置 |
| `frontend/` | React 工单页面、单元测试和浏览器回归测试 |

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

## 工程质量基线

从干净检出运行 [质量基线工作流](.github/workflows/quality-baseline.yml)，或在仓库根目录执行 `node scripts/verify-baseline.mjs`。验收版本为 Temurin JDK 21.0.13.1、Node 26.13.1 和 npm 11.20.0。脚本运行 Maven `clean verify`、`npm ci`、前端单元测试、生产构建及浏览器回归，模型请求均使用测试替身。

本机浏览器回归可使用已安装的 Edge。在 PowerShell 中先设置 `$env:PLAYWRIGHT_CHANNEL = 'msedge'`。使用 Playwright 自带 Chromium 时，先在 `frontend/` 执行 `npm ci` 和 `npx playwright install chromium`，然后回到仓库根目录运行基线。

通过后，`target/baseline/build.json` 记录 Git 提交号、工作树状态、输入摘要和工具版本。校验值存于 `target/baseline/SHA256SUMS`。报告包含 Surefire XML、前端 TAP 和浏览器 JUnit XML。交付产物为 `target/backend-0.0.1-SNAPSHOT.jar` 与 `frontend/dist/`。带有未提交变更的本地运行会被标记为 `dirty`。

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

`POST /api/ticket-drafts` 读取 JSON 中的 `customerMessage`，返回 `summary`、`missingInformation` 和 `replyDraft`。请求体在解析前限制为 64 KiB，适用于固定长度和分块请求。

| HTTP | 错误码 | 含义 |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` / `INVALID_CUSTOMER_MESSAGE` | JSON 无效或原文为空白、超过 4,000 个 Unicode 码点 |
| 413 | `REQUEST_TOO_LARGE` | 请求体超过 64 KiB |
| 415 | `UNSUPPORTED_REQUEST_MEDIA_TYPE` | 请求媒体类型不受支持 |
| 502 | `MODEL_REQUEST_FAILED` / `MODEL_OUTPUT_INVALID` | 上游请求失败或返回无效草稿 |
| 503 | `MODEL_NOT_CONFIGURED` / `MODEL_BUSY` | 应用未获得唯一模型，或模型并发已满 |
| 504 | `MODEL_TIMEOUT` | 达到应用等待上限 |

课程中的模型替身只在测试中注入。默认关闭真实模型。仅在批准真实验证后，在 IDEA 运行配置启用 `deepseek` profile，并给该运行进程设置 `DEEPSEEK_API_KEY`。默认模型为 `deepseek-flash`，可用 `DEEPSEEK_MODEL` 覆盖。应用等待上限 `ticket-draft.timeout` 默认为 15 秒，`ticket-draft.max-concurrent-calls` 默认每进程 4 路。满额立即返回 503。取消后仍在运行的本地调用会继续占用名额，直至调用退出。DeepSeek profile 单次尝试，连接超时 3 秒、读取超时 15 秒。

### 公开仓库与本地运行边界

- DeepSeek 密钥由 Java 后端读取。优先使用进程环境变量 DEEPSEEK_API_KEY，也可使用仓库根目录下由 Git 忽略的 application-secrets.properties，其属性为 local.deepseek.api-key。请将运行工作目录设为仓库根目录。IDEA 中只保存在本机运行配置，请保持 Store as project file 关闭。前端和 HTTP 调用者不需要 DeepSeek 密钥。请勿将它写入源码、共享运行配置、截图、日志或提交。
- 课程服务默认监听 127.0.0.1:8081；当前工单接口没有业务认证，不应在公网或反向代理后直接开放。部署前先实现调用者身份验证、权限及额度控制。
- 工单响应设置 Cache-Control: no-store。模型异常只返回稳定错误码。运行配置关闭模型输入、输出和上游重试诊断日志。
- 如果真实密钥曾被提交或公开，立即在 DeepSeek 后台撤销并轮换。删掉当前文件不能撤回已经公开的值。

### 真实模型启用验收

- 使用虚构工单单独验收供应商连接、超时取消行为、事实正确性、紧急时限与承诺边界，并记录费用预算。
- 真实数据或共享部署前，验收调用者身份、工单级授权、用户或租户额度以及数据最小化。使用含虚构敏感标记的输入检查应用、代理和观测日志，确认原文、草稿和凭证均未被记录。
- 当前离线基线覆盖请求大小、错误契约和并发保护。供应商端的取消、真实草稿质量以及共享环境权限需要单独验收。

## 1.5 React 工单页面

1. 在 IDEA 以默认离线配置启动后端，监听 127.0.0.1:8081。
2. 在 frontend 运行 npm ci，再运行 npm run dev。
3. 打开 http://127.0.0.1:5173，加载虚构示例可直接练习编辑草稿。点击生成经 Vite 开发代理访问 /api/ticket-drafts，离线时后端返回 503，原文和草稿会保留。
4. npm test 验证前端接口契约，npm run build 生成 dist。开发代理仅适用于本地开发。前端不配置 DeepSeek 密钥。

本页面用于虚构工单。接入真实订单前，由后端负责客户身份核验和订单级授权。

## 1.6 人工确认最终回复

加载虚构示例，编辑回复，点击「确认最终回复」。修改回复会恢复待确认。修改原文后，旧稿仍留在编辑器，可展开查看它对应的原文。先点「审核并沿用旧稿」，或生成后主动采用新候选，再确认最终回复。确认仅保留在当前页面，刷新后清除，不发送回复或提交换货。

## DB-04 隔离持久化切片

默认 `.\mvnw.cmd test` 验证原应用，无需数据库。专项 Maven Profile `db04-it` 只编译附加测试源集并单独运行 PostgresPersistenceTests，输出在 target/db04-it。没有生产数据源、持久化 HTTP 入口或真实用户认证。

本机专项验证要求 Java 21、Python 3、PowerShell 7、已审批的外部 DB-04-IT 凭据及 127.0.0.1:55432/enterprise_ai_db04_it。获得隔离库写入授权后，从仓库根目录运行以下命令。

```powershell
python -B F:\PostgreSQL\workspace\implementation\DB-04-Versioning\run.py test
```

外部程序向 Maven 子进程注入 DB04_A、DB04_B 凭据，在同一隔离库运行原 IT 与新增 VT，并用独立管理会话协调合成成员停用及恢复。专项池每租户上限为两条连接。合成工单及其历史会保留。凭据和验收证据仅保存在本机。专项结束后运行默认回归。

追加操作仅接受建单成员对未分派、开放工单的更正。调用者提供预期并发令牌与业务版本，任一过期均须重新读取。省略原文时沿用当前来源版本。提交前会检查历史写入行数，失败时并发令牌和新增历史随事务一起回滚。
