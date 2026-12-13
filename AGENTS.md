# Enterprise AI Workspace 协作指南

# AGENTS.md

## 1. Project Overview

Project: Enterprise AI Workspace

企业级 AI 应用开发项目，采用 Monorepo 架构。
后端 Maven 工程位于仓库根目录，前端应用位于 frontend/。

当前已有能力：

- Spring Boot 健康检查。
- 基于 Spring AI 的售后工单草稿生成及结构化解析。
- DeepSeek 模型集成，真实模型调用受人工授权约束。
- React 工单页面、草稿编辑及人工确认。
- 后端测试、前端单元测试、浏览器回归及工程质量基线。

人工确认当前仅作用于页面状态，不自动发送客户回复或执行外部业务操作。

规划能力包括通用 AI Chat、RAG、Agent、MCP 和企业级管理能力。

已实现、已验证和规划能力必须明确区分。
当前功能以实际源码、配置和测试证据为准。

## 2. Technology Stack

- Backend: Java 21, Spring Boot, Spring MVC, Maven Wrapper
- AI Integration: Spring AI, ChatClient, DeepSeek
- Frontend: React, TypeScript, Vite
- Scripts: Node.js
- Testing: JUnit, MockMvc, Spring Boot Test, Node.js Test Runner, Playwright
- CI: GitHub Actions
- Version Control: Git

后端依赖及插件版本以根目录 pom.xml 为准。
Maven 发行版本以 Maven Wrapper 配置为准。
前端依赖及包管理器以 frontend/package.json 和 package-lock.json 为准。
运行环境版本参考 .java-version 和 .node-version。

不擅自升级依赖、替换技术栈或修改全局环境配置。

## 3. Repository Structure

- pom.xml、mvnw、mvnw.cmd: 根目录后端 Maven 工程及构建入口
- src/main/java/: 后端应用源码
- src/main/resources/: 后端应用配置及资源
- src/test/java/: 后端自动化测试
- frontend/: React 前端应用
- frontend/src/: 前端源码及单元测试
- frontend/e2e/: Playwright 浏览器回归测试
- scripts/: 工程辅助及质量验证脚本
- .github/workflows/: CI 工作流
- .agents/skills/: 项目级 Agent Skills
- README.md: 项目使用、运行及验证说明

后端构建命令在仓库根目录执行。
前端 npm 命令在 frontend/ 目录执行。

修改前核对实际目录，不根据历史规划擅自创建工程或迁移目录。

## 4. Development Standards

- 使用清晰、明确且具有业务含义的命名。
- 优先采用简单、可维护的实现。
- Controller 和 Service 的关键实现添加中文注释，说明思路、功能和调用参数。同一功能的两类注释正文合计不超过 50 字。
- 实现类和控制类的每个显式构造函数均加简短中文注释，说明初始化用途和参数作用。每条正文不超过 50 字，同一功能的关键实现注释仍遵守上述合计限制。
- 对关键参数的初始化和对象创建补中文短注释；pom.xml 和可提交的 properties 文件按配置项或配置组说明用途。不在注释中记录凭证。
- 每个控制类和功能页面源码提供 100–300 字中文职责说明，覆盖输入、输出、流程及边界。此说明单独计字，操作旁的短注释沿用原限制。
- 遵循 Spring Boot 推荐的项目组织方式。
- 对有依赖的组件优先使用构造器注入。
- 使用 DTO 定义接口输入输出。
- 对适合不可变数据载体的 DTO，优先考虑 Java Record。
- 不引入无实际需求的架构层和第三方依赖。
- 不修改与当前任务无关的代码。

## 5. Agent Workflow

Plan → Approve → Implement → Test → Review → Commit

1. 修改前检查实际项目结构及现有代码。
2. 明确需求、实施范围、风险及验收条件。
3. 等待人工审批后执行修改。
4. 实现功能并运行对应测试。
5. 报告实际修改文件、测试结果及遗留问题。
6. 人工审查通过后才能进行 Git Commit。

实施前优先检查已有实现和测试。
已有能力满足需求时，不重复修改代码。

实施审批、人工审查和 Git Commit 确认分别记录。
获得实施审批不代表已获得提交或推送授权。

仅开展只读审查或制定计划时，不执行文件修改。

## 6. Security Rules

- 禁止硬编码 API Key、Token、密码等敏感信息。
- 禁止提交 .env、密钥、构建产物及本地敏感配置。
- 禁止未经授权调用真实付费模型 API。
- 禁止擅自修改系统环境变量及全局软件配置。
- 禁止未经授权删除文件、重置 Git 历史或推送远程仓库。
- 不通过关闭 TLS、防火墙或安全机制解决问题。

## 7. Testing Rules

- 新增功能必须提供对应测试。
- 测试应覆盖真实业务行为，而不是仅验证 Mock 本身。
- 后端测试优先使用 JUnit、MockMvc 和 Spring Boot Test。
- 前端优先复用已有 Node.js 单元测试及 Playwright 浏览器回归。
- 禁止删除失败测试或降低正确断言标准以获得测试通过。
- 明确区分通过、失败、跳过、未运行和未验证状态。
- 测试失败时先分析根本原因。

### Build and Test Entry Points

后端在仓库根目录执行：

- Windows: `.\mvnw.cmd test`
- Windows 完整构建验证: `.\mvnw.cmd clean verify`
- Unix 类环境使用 `sh ./mvnw` 执行对应 Maven 目标。

前端在 frontend/ 执行：

- 依赖安装: `npm ci`
- 单元测试: `npm test`
- 生产构建: `npm run build`
- 浏览器回归: `npm run test:e2e`

浏览器回归前准备生产构建产物及可用浏览器。

完整工程质量基线在仓库根目录执行：

- `node scripts/verify-baseline.mjs`

根据任务范围选择相关验证入口。
具体环境要求及运行步骤参考 README.md 和实际脚本。

自动化测试优先使用测试替身或本地模拟服务。
未经授权不得调用真实付费模型。

未执行的测试不得报告为通过。

## 8. Definition of Done

- 功能符合需求及接口契约。
- 项目能够成功构建。
- 相关自动化测试通过。
- 人工完成代码审查。
- README 与实际使用方式一致。
- 不存在已知的敏感信息泄露。
- Git Commit 必须经过人工确认。

## 9. Communication

使用中文进行任务说明和工程报告。

代码标识符及 Git Commit Message 使用英文。

禁止虚构执行结果、文件内容、测试数据及提交记录。

## 10. Context Engineering

遵循最小必要上下文原则：

1. 优先检查当前需求、Git 状态及相关工程约束。
2. 根据实际工程结构和调用链按需读取源码。
3. 优先检查已有测试、相关实现及必要的历史变更。
4. 不主动加载无关文件、构建产物或大范围历史记录。
5. 不主动读取凭证或与任务无关的本地敏感配置。
6. 历史文档、课程记录和交接信息仅作为参考，
   不直接作为当前实现证据。
7. 工程事实以当前源码、构建配置和可复核的验证结果为准。
8. 无法确认的事项标记为未知，未执行的验证明确标记为未验证。
9. 已有能力满足需求时，不重复实现或扩大修改范围。
10. 不在本文件长期维护具体 Commit Hash、测试数量或课程进度。
11. AGENTS.md 本身可能存在过时信息，涉及工程事实时，
    应结合当前源码、配置和测试进行核实。
12. 涉及外部框架、SDK、API 或开发工具时，
    应优先查阅对应官方最新开发文档。
13. 核对官方文档与当前项目实际使用版本的兼容性，
    优先采用适用于当前版本的 API、配置和示例。
    不得直接套用过时或不兼容的实现，不擅自升级依赖。
14. 官方文档无法获取或无法确认适用版本时，
    明确标记为未验证，不得凭历史上下文推断。

发现文档与实际工程冲突时，报告冲突及证据。
涉及范围、接口或安全边界变化时，先取得人工确认。

## 11. Multi-Agent Collaboration

多个开发工具或 Agent 共享同一工作目录时：

1. 同一时间只允许一名实施者修改文件。
2. 其他 Agent 仅进行非冲突的只读分析和审查。
3. 实施前检查 Git 状态及已有修改，明确本次修改范围。
4. 不覆盖、回退或清理人工及其他 Agent 的已有修改。
5. 只读审查者不得执行会写入文件或改变工作区状态的操作。
6. 发现并发修改、范围冲突或实施者不明确时，暂停写入并报告。
7. 交接实施权限前，说明当前修改、验证结果及遗留事项。
8. 规划、审批、实施、测试、审查及提交分别记录。

阶段记录保存在任务会话或指定交接文档中。
不得将未审批、未执行或未验证的事项记录为已完成。
