# 职达·AI（TalentMirror）

AI 模拟面试与简历筛选系统 —— 求职者简历优化/评分/AI 视频面试；HR 硬条件过滤 + AI 评语筛选；管理端用户/题库/大模型配置/数据大盘。

## 技术栈

- **后端**：JDK 21 · Spring Boot 3.4 · MyBatis-Plus · MySQL 8 · Flyway · Spring Security + JWT · Maven 多模块（zhida-common / framework / system / resume / job / interview / server）
- **AI 网关**：OpenAI 兼容协议自研轻量客户端 —— DeepSeek / 通义千问 / 智谱 / Kimi / Ollama 配置化切换 + **Mock 模式**（无 API Key 全流程可演示）
- **前端**：Vue 3.4 + TypeScript + Vite 5 + Pinia + Element Plus + ECharts；面试间用浏览器原生 getUserMedia / MediaRecorder / Web Speech API（ASR+TTS，零云成本）
- **可选中间件**：Redis / RabbitMQ / MinIO（Docker Compose 提供；local profile 无需它们即可跑）

## 快速启动（本机开发，已验证）

```bash
# 0. 仅需本机 MySQL（root/123456，或改 zhida-server/src/main/resources/application-local.yml）
#    管理员 PowerShell 首次启动 MySQL 服务: net start MySQL84

# 1. 后端（首次自动建库建表 + 演示数据）
mvn -B -DskipTests install
mvn -B spring-boot:run -pl zhida-server

# 2. 前端
cd web
npm install
npm run dev
# 打开 http://localhost:5180（5173 若被其他项目占用时固定使用 5180）
```

**测试账号**（密码均为 `123456`）：`candidate` 求职者 / `hr` 招聘者 / `admin` 管理员

- Swagger：http://localhost:8080/swagger-ui.html
- 面试语音功能请用 Chrome / Edge，允许摄像头与麦克风权限

## 一键部署（Docker）

```bash
# 开发中间件（mysql/redis/rabbitmq/minio）
docker compose -f docker/docker-compose.yml up -d

# 生产全套（含前后端镜像构建）
docker compose -f docker/docker-compose.prod.yml up -d --build
```

## 接入真实大模型

管理端 → 大模型配置 → 编辑预置的 DeepSeek 配置 → 填入 API Key → mock 置否 → **启用**（即时生效，无需重启；"测试连通"可验证；全部停用回到 Mock）。

## 文档

| 文档 | 内容 |
| --- | --- |
| docs/01-需求说明书.md | 业务需求（已与需求方逐项确认） |
| docs/02-技术架构与详细设计.md | 架构/选型/流程/里程碑 |
| docs/03-部署手册.md | 本机/中间件/Docker 三种模式 + FAQ |
| docs/04-数据库设计.md | ER 关系 + 15 张表 + JSON 约定 |
| docs/05-API接口文档.md | 全部 REST 接口 |
