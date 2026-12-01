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

应用启动后访问 `GET /api/health`。本地默认端口为 `8080`。该接口反映应用存活，返回 HTTP `200 OK`，`Content-Type` 为 `application/json`。

```sh
curl -i http://localhost:8080/api/health
```

```json
{
  "status": "UP",
  "application": "enterprise-ai-workspace"
}
```

已有的 `GET /health` 继续返回 HTTP `200 OK` 和 JSON `{"status":"UP"}`。
