# Enterprise AI Workspace 协作指南

# AGENTS.md

## 1. Project Overview

Project: Enterprise AI Workspace

企业级 AI 应用开发项目，采用 Monorepo 架构，逐步实现 AI Chat、RAG、Agent、MCP 和企业级管理能力。

## 2. Technology Stack

- Backend: Java 21, Spring Boot, Maven Wrapper
- AI Integration: Spring AI（后续引入）
- Frontend: React, TypeScript, Vite（后续引入）
- Scripts: Python
- Version Control: Git

以实际 pom.xml 和项目配置为版本依据，不擅自升级依赖。

## 3. Repository Structure

- backend/: Java 后端应用
- frontend/: 前端应用（后续创建）
- scripts/: 辅助脚本（按需创建）
- infrastructure/: 部署配置（后续创建）
- docs/: 工程文档（按需创建）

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
- 优先使用 JUnit、MockMvc 和 Spring Boot Test。
- 禁止删除失败测试或降低正确断言标准以获得测试通过。
- 明确区分通过、失败、跳过、未运行和未验证状态。
- 测试失败时先分析根本原因。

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