# field-loop

**可验证、可修复、可评测的文档结构化抽取闭环。**

[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-brightgreen)
![Status](https://img.shields.io/badge/version-0.1.0--SNAPSHOT-blue)

field-loop 是一个面向 Java 后端的文档结构化抽取组件：把固定模板的文档文本抽取成字段级 JSON，用**确定性代码**校验结果，只对失败字段做**定向修复**，并通过**离线评测与回归门禁**衡量一次改动是否真的让抽取变可靠。

项目附带一个可运行的银行对账单演示应用，包含 PC Web 页面、REST API、MySQL 持久化和命令行工具，方便直接体验完整闭环。

> 大模型只负责“抽取”；**对不对、怎么修、修完有没有变好**，交给可验证、可重复的工程流程。

---

## 为什么需要 field-loop

让大模型直接输出一份 JSON 很容易，难的是让它**稳定地**输出正确结果：

- 字段漏了、类型不对、金额格式漂移，很难第一时间发现；
- 只靠提示词让模型“再检查一遍”，结果不可验证，也无法保证每次一致；
- 改一句提示词或换一个模型后，不知道整体是变好了还是变差了。

field-loop 把这些问题拆成可独立测试的环节：

| 能力 | 说明 |
| --- | --- |
| **字段级抽取** | 按固定 Schema 输出字段，保留原文出处（provenance）与置信度 |
| **确定性校验** | 归一化 → Schema 约束（必填、类型、枚举、列表项）→ 跨字段业务规则，三层校验不依赖模型判断 |
| **定向修复** | 只把校验失败的字段或字段组重新交给模型，默认最多 2 轮；无进展提前停止；每轮修复前后值完整留痕 |
| **可回放评测** | 字段级 P/R/F1、整单精确匹配、端到端通过率、修复成功率、阻塞问题逃逸率、轮次、耗时、Token；支持门禁与基线对比 |
| **可运行演示** | 内置 12 份合成对账单；PC Web 展示字段结果、首轮值、出处、校验报告、逐轮修复审计与历史记录；提供 REST API 与 CLI |

---

## 当前版本能做什么（v0.1）

当前版本聚焦一个明确场景：**银行账户对账单**（类似借记卡、活期账户的收支流水），输入为纯文本。

固定模板包含 9 个字段：

```text
bankName          开户银行
accountName       账户户名
accountNumber     账号
currency          币种（CNY / USD / EUR）
periodStart       对账期间开始日期
periodEnd         对账期间结束日期
openingBalance    期初余额
closingBalance    期末余额
transactions[]    交易明细：date、description、amount、balance
```

其中：

- `amount` 为有符号金额：收入为正、支出为负；
- `balance` 为该笔交易完成后的账户余额；
- 配套 3 条确定性业务规则：
  1. `期末余额 = 期初余额 + 所有交易金额之和`
  2. `每笔交易后的余额 = 期初余额 + 截止该笔的累计发生额`
  3. 交易日期必须落在对账期间内，且按时间递增

### 当前不支持的场景

v0.1 是一个**固定模板的演示与组件雏形**，不是通用文档理解工具：

- 不支持信用卡账单（字段含义与账户余额规则不同）；
- 不支持直接抽取任意其它业务文档（需要新增 Schema、规则与评测集）；
- 不包含 PDF / 图片 / OCR 解析；
- 不包含注册登录、多租户、计费；
- 不包含 H5 / 小程序 / 移动端适配。

> 用不符合模板的文档去跑当前 Schema，校验器会如实报告字段缺失或规则不通过，而不是假装成功。

### 当前只是雏形，接下来要做什么

现在的 v0.1 只是一个**可运行的雏形**：它已经验证了“抽取 → 校验 → 定向修复 → 评测留痕”这条闭环，但离真正好用的通用组件还有距离。

接下来计划围绕以下方向迭代（优先级根据实际使用反馈调整）：

- **把银行对账单场景做扎实**：补充更多真实模板差异与边界样例，完善字段、规则和评测集，让 live 模型的成功率、修复率和 token 成本可度量、可对比；
- **扩展到更多文档场景**：按需新增 Schema、确定性业务规则和对应评测集，例如信用卡账单、收据、发票等，而不是只换提示词；
- **支持更真实的输入形态**：在文本抽取稳定性验证之后，再评估 PDF / 图片读取与 OCR 接入；
- **提升评测与模型接入能力**：支持多模型、多提示词版本对比，预算与成本控制，以及更完整的回归基线；
- **补齐可交付工程能力**：补全示例文档、贡献指南与持续集成，并在部署前补齐认证、限流与审计留存等安全能力。

---

## 工作原理

```mermaid
flowchart TD
    A["文档文本 + 抽取 Schema"] --> B["StructuredExtractor：首轮全量抽取"]
    B --> C["归一化 + 确定性校验（Schema 约束 + 业务规则）"]
    C -- 通过 --> F["PASS / REPAIRED + 评测与审计记录"]
    C -- 阻塞问题 --> D["TargetedRepairPolicy：只选出错字段"]
    D --> E["Repairer：定向重抽失败字段"]
    E --> C
```

一次运行的结果状态：

| 状态 | 含义 |
| --- | --- |
| `PASS` | 首轮抽取后校验通过 |
| `REPAIRED` | 首轮未通过，经过定向修复后通过 |
| `NEEDS_REVIEW` | 超过修复轮次或修复无进展，仍存在阻塞问题，需要人工复核 |
| `ERROR` | 调用或处理过程出错（错误信息会脱敏并保留根因） |

每次运行都会保存：首轮结果、最终结果、校验报告、每轮修复记录、Token 用量与耗时（内存模式随进程重启清空；JDBC 模式持久化）。

---

## 模块结构

```text
field-loop/
├── field-loop-core/                  框架无关核心：模型、SPI、抽取/校验/定向修复流水线
├── field-loop-eval/                  离线评测：数据集加载、回放抽取、字段指标、门禁、报告
├── field-loop-spring-boot-starter/   薄自动配置：Spring AI 结构化抽取适配
├── field-loop-web/                   演示应用：银行对账单场景、PC Web、REST API、持久化、CLI
├── application-local.yml.example     live 模型本地配置模板（无真实密钥）
├── pom.xml                           Maven 多模块父工程
└── LICENSE                           MIT License
```

**技术栈**：Java 21、Maven 3.9+、Spring Boot 4.2.1、Spring AI 2.1.1、Spring JDBC、MySQL 8（可选）、原生 HTML / CSS / JavaScript（无 Node 构建链）。

`field-loop-core` 不依赖 Spring 或 Jackson，可以单独引入；`field-loop-eval` 不依赖 Spring；`field-loop-web` 是可直接运行的演示应用。

---

## 快速开始

环境要求：

- JDK 21+
- Maven 3.9+
- MySQL 8（可选，仅 JDBC 持久化需要）

在仓库根目录执行：

```powershell
# 运行测试（离线，不需要模型 Key，也不依赖数据库）
mvn -q test

# 打包
mvn -q -DskipTests package

# 启动演示应用（默认：内存存储 + 离线回放）
java -jar field-loop-web/target/field-loop-web-0.1.0-SNAPSHOT.jar
```

打开 <http://127.0.0.1:8080>。

默认行为：

- **离线 `replay` 模式**：不调用模型、不产生费用。回放脚本只对内置样例的**原始文本**生效；输入必须与内置样例完全一致，自定义文档请切换 `live` 模式；
- **内存持久化**：历史记录随进程重启清空；需要保留记录时启用 MySQL（见下文）；
- 端口可通过 `--server.port=18080` 或环境变量 `FIELD_LOOP_PORT` 修改。

内置样例集中在 `field-loop-web/src/main/resources/datasets/bank-statement-v1/documents/`，全部为合成数据。页面支持粘贴文本或上传 `.txt` / `.md` 文件（单文件最大 512KB），并展示字段最终值、首轮值、原文出处、置信度、校验报告、修复审计与原始 JSON。

---

## 使用方式

### 1. Web 工作台

打开首页后可以：

- 选择内置对账单样例，或粘贴 / 上传自定义文本；
- 选择「离线回放」（`replay`）或「真实模型」（`live`）；
- 查看抽取结果、校验问题与逐轮修复记录；
- 在历史记录中回看每一次运行。

### 2. 命令行 CLI

CLI 不启动 Web 容器，也不写数据库。

```powershell
# 单份离线抽取（仅支持内置回放样例原文）
java -jar field-loop-web/target/field-loop-web-0.1.0-SNAPSHOT.jar extract --document field-loop-web/src/main/resources/datasets/bank-statement-v1/documents/03-missing-account-number.txt --mode replay

# 离线评测（默认输出到 target/eval-report/bank-statement-v1-report.json 及同名 .md）
java -jar field-loop-web/target/field-loop-web-0.1.0-SNAPSHOT.jar eval --dataset field-loop-web/src/main/resources/datasets/bank-statement-v1 --report target/eval-report/bank-statement-v1-report.json
```

`--mode live` 可让 CLI 调用真实模型。注意：CLI 不经过 Spring 配置绑定，`live` 模式只读取环境变量 `FIELD_LOOP_LIVE_*`（见下文「live 模型配置」）。

CLI 退出码：

| 退出码 | 含义 |
| --- | --- |
| `0` | 抽取通过（`PASS` / `REPAIRED`）或评测门禁通过 |
| `1` | 抽取未通过或评测门禁失败 |
| `2` | 参数、配置或读写错误 |

### 3. REST API

| 方法与路径 | 说明 |
| --- | --- |
| `GET /api/samples` | 内置回放样例列表（id、文件名、分类、原文） |
| `POST /api/extractions` | `multipart/form-data`：`text` 或 `file` 二选一（`file` 优先，仅 `.txt` / `.md`）；`mode=replay`（默认）或 `live` |
| `GET /api/extractions?page=1&size=10` | 历史记录分页，`size` 上限 50 |
| `GET /api/extractions/{id}` | 单次运行详情：最终结果、校验报告、修复审计、用量 |

示例（使用 curl）：

```bash
curl -X POST http://127.0.0.1:8080/api/extractions \
  -F "mode=replay" \
  -F "file=@field-loop-web/src/main/resources/datasets/bank-statement-v1/documents/01-clean-cny.txt"
```

错误响应统一为 `{"error": "中文说明"}`。上传文件仅接受 `.txt` / `.md`，超过 512KB、缺少输入、未知记录 id 或非法参数都会返回对应错误，不会回显密钥或数据库连接信息。

---

## 配置

### 通用配置

| 配置项 | 环境变量 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `server.port` | `FIELD_LOOP_PORT` | `8080` | HTTP 端口 |
| `field-loop.max-repair-attempts` | — | `2` | 定向修复最大轮数，`0` 表示关闭修复 |
| `field-loop.persistence` | `FIELD_LOOP_PERSISTENCE` | `memory` | `memory`（内存）或 `jdbc`（MySQL） |

### live 模型配置（可选）

默认的 `replay` 模式不需要任何模型配置。若要抽取自定义文档，需要启用 `live` 并接入一个 OpenAI 兼容的模型服务：

| 配置项 | 环境变量 | 代码回退默认值 | 说明 |
| --- | --- | --- | --- |
| `field-loop.live.api-key` | `FIELD_LOOP_LIVE_API_KEY` | 空 | 必填；模型服务 API Key |
| `field-loop.live.base-url` | `FIELD_LOOP_LIVE_BASE_URL` | `https://api.openai.com/v1` | API 地址（通常包含 `/v1`） |
| `field-loop.live.model` | `FIELD_LOOP_LIVE_MODEL` | `gpt-4o-mini` | 模型名称 |

**`base-url`、`model` 和 API Key 必须属于同一个服务商与账号**，否则通常会得到“请求失败”类错误。例如使用 DeepSeek 时，`base-url` 应指向 DeepSeek 的 OpenAI 兼容地址，模型也要填写该平台实际可用的模型名。仓库根的 `application-local.yml.example` 只提供示例模板，使用前请按自己的服务商修改。

#### 方式一：环境变量（推荐）

在启动应用前设置环境变量，适合本地与容器部署，不会把密钥写进任何文件：

```powershell
$env:FIELD_LOOP_LIVE_API_KEY = '<你的 API Key>'
$env:FIELD_LOOP_LIVE_BASE_URL = 'https://<你的服务商>/v1'
$env:FIELD_LOOP_LIVE_MODEL = '<你的模型名>'
java -jar field-loop-web/target/field-loop-web-0.1.0-SNAPSHOT.jar
```

CLI 的 `--mode live` 只读取上述三个环境变量。

#### 方式二：本地配置文件

适合希望把配置写在文件里的本地开发场景：

1. 将 `application-local.yml.example` 复制为 `application-local.yml`；
2. 填入自己的 `api-key`、`base-url`、`model`；
3. 从仓库根目录启动 jar 时，配置文件放在工作目录根（`application-local.yml`）；使用 IDE 直接运行模块时，可放在 `field-loop-web/src/main/resources/application-local.yml`。

`application-local.yml` 已被 `.gitignore` 忽略，**不要提交**。另外请注意：如果把它放在 `src/main/resources` 下，打包时会被打进 jar，请勿分发包含真实密钥的 jar。配置优先级为：命令行参数 > 环境变量 > `application-local.yml` > `application.yml` 默认值；修改后重启生效。

补充说明：

- 未配置 Key 时调用 `live` 会被拒绝并返回明确错误，不会保存记录，也不会发起模型请求；`replay` 不受影响；
- 日志会打印开始抽取、完成或失败摘要；live 初始化只打印 `baseUrl` 与 `model`，Key 不会输出；失败日志会脱敏并输出根因摘要；
- 调用真实模型可能产生费用；进行批量 `live` 评测前请先确认预算；
- 真实模型调用会把文档文本发送给你配置的模型服务商，请先确认该服务的数据处理方式。

### MySQL 8 持久化（可选）

默认使用内存仓库。启用 JDBC 前，请先准备一个可用的 MySQL 8 数据库（没有现成库时，可先用最小权限账号创建一个专属数据库）：

```sql
CREATE DATABASE field_loop CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

应用启动时会执行幂等的 `schema.sql`，只创建并读写本项目自己的两张表：

- `f_document`：文档原文与元数据
- `f_extraction_run`：抽取运行记录、校验报告、修复审计与用量

本项目只操作 `f_` 前缀表，不修改其它表。生产环境建议使用独立数据库与最小权限账号，不要把高权限管理员账号配置给演示应用。

```powershell
$env:FIELD_LOOP_PERSISTENCE = 'jdbc'
$env:FIELD_LOOP_DB_URL = 'jdbc:mysql://DB_HOST:3306/field_loop?useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC'
$env:FIELD_LOOP_DB_USERNAME = 'DB_USER'
$env:FIELD_LOOP_DB_PASSWORD = 'DB_PASSWORD'
java -jar field-loop-web/target/field-loop-web-0.1.0-SNAPSHOT.jar
```

单元测试与 API 测试默认使用内存仓库，不会连接真实数据库。启用 `jdbc` 后，抽取记录在重启后仍可通过历史列表和详情接口读取；重启前请确认未把明文凭据写入脚本或版本库。

---

## 评测与回归门禁

评测数据集位于 `field-loop-web/src/main/resources/datasets/bank-statement-v1/`，由以下文件组成：

| 文件 | 作用 |
| --- | --- |
| `manifest.json` | 数据集元信息：id、schema、版本、描述 |
| `documents/*.txt` | 输入文档文本 |
| `gold.jsonl` | 每份文档的标准答案（逐字段） |
| `fixtures.json` | 离线回放脚本：首轮模型输出与每轮修复输出 |
| `gate.json` | 回归门禁阈值与基线 |

内置评测集包含 **12 份合成银行对账单**，覆盖干净样本、格式归一、缺失字段、汇总/逐笔余额误读、日期越界与顺序异常、空交易、大额金额、多轮修复等场景。离线回放结果：5 份首轮 `PASS`，7 份经定向修复 `REPAIRED`，所有门禁检查通过。

```powershell
java -jar field-loop-web/target/field-loop-web-0.1.0-SNAPSHOT.jar eval --dataset field-loop-web/src/main/resources/datasets/bank-statement-v1 --report target/eval-report/bank-statement-v1-report.json
```

评测输出 JSON 与 Markdown 两份报告，包含字段级指标、文档明细和每项门禁的检查结果；门禁失败时 CLI 返回退出码 `1`，便于接入 CI。

---

## 接入与扩展

### 作为 Spring Boot 模块使用

项目当前尚未发布到 Maven 中央仓库，如需在其它工程引用，先在本地安装快照：

```powershell
mvn -q -DskipTests install
```

然后引入 starter：

```xml
<dependency>
    <groupId>io.github.only1nn</groupId>
    <artifactId>field-loop-spring-boot-starter</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

当 Spring 容器中存在 `ChatClient.Builder` 且没有自定义 `StructuredExtractor` 时，starter 会自动注册基于 Spring AI 的 `SpringAiStructuredExtractor`。如果业务侧已经定义了 `StructuredExtractor` Bean，则自动配置不会覆盖它。

### 自定义 Schema / 规则 / 抽取器

核心扩展点位于 `field-loop-core`：

- `ExtractionSchema` / `FieldDefinition`：定义字段、类型、必填与列表项；
- `BusinessRule`：实现 `check(RuleContext)`，用纯 Java 返回确定性的校验问题；
- `StructuredExtractor`：实现 `extract(ExtractionRequest)` 与 `repair(RepairRequest)`，对接任意模型或自定义逻辑；
- `ExtractionPipeline(extractor, verifier, repairer, maxRepairAttempts)`：组装首轮抽取、校验与定向修复流程；
- `field-loop-eval`：参考内置数据集格式实现自己的 `gold.jsonl`、回放脚本与 `gate.json`，即可对自定义场景做离线评测。

---

## 数据与安全

- 仓库内所有对账单样例均为**合成数据**，不包含真实银行账户、身份证件、手机号或交易信息；
- 请勿把真实 API Key、数据库连接串、`.env`、`application-local.yml` 或真实业务文档提交到仓库、示例或日志；
- 默认 `memory` 模式下，上传文本只保存在当前进程内，重启即清空；启用 `jdbc` 后，文档原文与运行结果会写入 MySQL，请自行做好数据库权限与备份管理；
- `live` 模式会把文档文本发送到你配置的模型服务商，处理真实敏感文档前请先确认合规要求；
- 本演示应用不包含认证、授权与限流，不应直接暴露在公网；
- 日志已对密钥和错误信息做脱敏处理，但生产使用时仍建议检查自己的部署日志配置。

---

## 路线图

v0.1 先把“抽取 → 校验 → 定向修复 → 评测回归”的闭环跑通。后续可能的方向（不代表已承诺）：

- 更多业务场景的 Schema、业务规则与公开评测集（例如发票、收据、信用卡账单）；
- PDF / 图片文本读取与 OCR 接入；
- 更完善的报告、基线与持续评测能力；
- 多模型适配与更细的调用预算控制；
- 面向部署的配置与安全加固。

欢迎通过 Issue 讨论你希望支持的场景。

---

## 参与贡献

欢迎提交 Issue 和 Pull Request：

1. 较大改动建议先开 Issue 说明场景、设计与验收标准；
2. Fork 后从最新主分支创建特性分支；
3. 修改核心校验、修复或评测逻辑时，请补充对应单元测试；
4. 提交前在仓库根目录运行 `mvn -q test`，并确保不依赖模型 Key 或真实数据库即可通过；
5. 新增样例请使用合成数据；不要提交密钥、真实对账单或个人敏感信息；
6. 保持改动聚焦，在 PR 描述中说明「改了什么、为什么改、如何验证」。

---

## License

本项目基于 [MIT License](LICENSE) 开源。

Copyright (c) 2026 only1nn
