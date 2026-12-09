# C 项：后端与测评 GitHub 资料索引

整理日期：2026-12-07。适用项目：随行镜 DayLens。范围依据：[技术架构](./03_技术架构与接口.md)、[评测方案](./05_评测方案.md)、[团队分工](./06_团队分工与协作.md)。

本次交付为资料调研，已阅读上游 README、核对仓库元数据及 LICENSE 类型；未安装依赖、运行服务、测试模型或接入真实 POI/商家。下列“本项目用途”和优先级是调研建议，尚非团队冻结选型。P0 为优先阅读/验证，P1 为接口稳定后引入，可选项按实际复杂度决定。

## 1. 先看哪些资料

建议先阅读 FastAPI → SQLModel → pytest → RESPX，再按需要参考官方工程模板。状态机先以显式迁移规则落地；Prism、Schemathesis、Locust分别补充联调、契约回归和性能测评。首版沿用单后端、单数据库、按需模型服务，不新增分布式编排依赖。

| 上游仓库 | 优先级 | 对应 C 项工作 | 上游已说明的能力 | 本项目用途（建议） | 适用边界 |
|---|---|---|---|---|---|
| [fastapi/fastapi](https://github.com/fastapi/fastapi) | P0 | 后端 API / OpenAPI | 基于 Python 类型声明构建 API，提供校验及自动接口文档。 | 实现来源、偏好、任务及 ActionPlan 路由；向 A/B 提供统一契约。 | 资源归属校验、确认凭证、事务及幂等仍需自行实现。 |
| [fastapi/sqlmodel](https://github.com/fastapi/sqlmodel) | P0 | 来源 / 偏好 / 任务持久化 | 结合 Pydantic 与 SQLAlchemy 的关系数据库模型库。 | 建立 Evidence、Task、Preference、ActionPlan、ToolResult 表，开发期 SQLite。 | 不能假设换到 PostgreSQL 后并发和时区行为完全相同；需单独迁移与测试。 |
| [fastapi/full-stack-fastapi-template](https://github.com/fastapi/full-stack-fastapi-template) | 参考 | 工程结构 / 部署 | 提供 FastAPI、SQLModel、PostgreSQL、JWT、Docker Compose 与测试组织参考。 | 阅读后端组织、环境配置、测试及部署文档，摘取所需模式。 | 仓库包含 React 前端和额外服务；本项目 Android 首版无需整套搬入。 |
| [pytransitions/transitions](https://github.com/pytransitions/transitions) | 可选 | 任务 / 操作状态机 | Python 有限状态机，支持条件迁移和回调。 | 参考条件守卫；任务与操作各用独立状态集合；若采用库则关闭 auto_transitions。 | 状态机不能代替数据库事务、并发控制、资源权限或持久化；小规模可先用显式迁移表。 |
| [stoplightio/prism](https://github.com/stoplightio/prism) | P1 | OpenAPI Mock / 契约联调 | 根据 OpenAPI 生成 Mock HTTP 服务，并提供验证代理。 | 接口冻结后让 A 先接草稿、任务与错误响应样例。 | 样例响应不等于有持久状态的商家；超时、重复请求及回执链路需独立模拟商家。 |
| [pytest-dev/pytest](https://github.com/pytest-dev/pytest) | P0 | 业务回归 | 提供断言、fixture、参数化等测试组织能力。 | 冻结 T01–T16 用例，以独立数据库和虚构输入检验权限、确认与状态。 | 测试框架本身不定义正确业务结果，预期值须与 A/B/D 对齐。 |
| [lundberg/respx](https://github.com/lundberg/respx) | P0 | HTTPX 外部服务模拟 | 拦截 HTTPX 请求，配置路由响应及副作用，提供 pytest fixture。 | 模拟 POI 缺价格、429、5xx、超时及商家回执，断言外部调用次数。 | 只对采用 HTTPX 的调用路径适用；不替代手机可连接的 Mock HTTP 服务。 |
| [schemathesis/schemathesis](https://github.com/schemathesis/schemathesis) | P1 | 接口契约 / 边界回归 | 根据 API schema 生成输入，发现 schema 违反和多步骤流程问题。 | OpenAPI 稳定后补充异常参数和响应结构检查。 | 不能自动理解全部确认/幂等业务约束；仅指向隔离测试服务并禁用真实商家写操作。 |
| [locustio/locust](https://github.com/locustio/locust) | P1 | 性能 / 并发 | 使用 Python 定义负载场景，可查看或导出吞吐、响应时间及错误。 | 模拟导入→草稿→确认→查询链路，分接口记录 P50/P95、错误率。 | 后端耗时不等于眼镜到手机完整时延；模型与外部 POI 耗时应分别报告。 |
| [jd/tenacity](https://github.com/jd/tenacity) | 可选 | 外部调用重试 | 支持停止条件、等待策略及重试条件的 Python 重试库。 | 用于允许重试的只读 POI 查询，配置次数、等待与总体时限。 | 不提供业务幂等；订位超时先查状态，禁止无条件重放写请求。 |

## 2. 与 C 项交付物对应

| 交付物 | 阅读资料 | 应形成的项目资产 |
|---|---|---|
| OpenAPI | FastAPI；Prism | 导出 openapi.json，补齐请求/响应、错误码、带时区时间与缺失值示例 |
| 来源/偏好/任务 | SQLModel；官方工程模板 | 表结构、归属检查、版本更新、重复来源处理及删除规则 |
| 执行确认/状态/幂等 | transitions（可选）；pytest | 独立任务/操作状态图、确认版本与有效期、幂等记录及并发用例 |
| POI/模拟商家 | RESPX；Prism | POI 适配器契约、缺失字段样例、可联网的有状态模拟商家；模拟标识 |
| 部署文档 | 官方工程模板 | 启动方式、配置变量名、数据库迁移、健康检查、回滚及测试数据说明 |
| 测试报告 | pytest；Schemathesis；Locust | 用例结果、错误分类、环境、版本、吞吐与时延原始记录 |
| 执行日志 | 应用自行设计 | request_id/action_id、状态变化、确认版本、回执类型、模拟标志、耗时及错误码 |

## 3. 状态与幂等：需要自研的部分

以下是结合项目规划提出的实现建议，不是上游工具已有的 DayLens 功能：

1. Task 与 ActionPlan/Action 分开建模，遵循 [03](./03_技术架构与接口.md) 的两套状态。打开地图/日历/预订页后，按真实证据决定结果，不能直接记为 SUCCEEDED。
2. 确认绑定计划版本、参数摘要、用户、有效期。参数或人数改变、取消、过期后，旧确认不可再执行。
3. 幂等记录建议包含 user_id、操作类型、idempotency_key、request_hash、action_id、状态及结果引用。对用户和操作范围内的键建立数据库唯一约束；同键不同参数拒绝，同键相同参数返回原操作状态。
4. 并发执行通过事务与条件更新争抢执行权，不能只做“查询后插入”。外部接口与本地数据库无法用单个本地事务保证恰好执行一次；超时进入待查询/待核实流程。
5. 分别保存 provider、user_reported 与模拟结果；is_simulated=true 的结果不能计入真实订位成功率。回执需验证来源、关联操作并去重，迟到回执也要处理。
6. 日志记录关联 ID 和必要状态，避免写入聊天原文、密钥或完整位置轨迹；来源删除还要处理派生记录与保留策略。

## 4. POI 资料与接入边界

仓库现有来源台账已列出 [高德 POI 2.0 官方文档](https://lbs.amap.com/api/webservice/guide/api-advanced/newpoisearch)。本轮不选用来源不明的 GitHub 爬虫或非官方订位接口；POI 适配器以官方 API 契约实现，账户权限、字段、配额和覆盖仍待 C 实际验证。

- 搜索参数建议包括位置/区域、距离、关键词与类型；预算、营业时间未返回时显式未知。
- 保存 provider、provider_poi_id、retrieved_at 与缺失字段；离线样例注明快照时间。
- POI 搜索返回餐厅不代表有座位，也不代表已预约；真实写入能力另需授权商家。
- 单测用 RESPX 模拟供应商；给 A 联调时使用本项目可访问的模拟服务。两种 Mock 交付不可混为一谈。

## 5. 核验与版本记录

下表为调研时观察到的默认分支头，用于追溯，不代表建议安装版本或已验证兼容组合。README 内容 blob 也单独记录；真正采用时锁定经过集成测试的版本、Python 版本及依赖锁文件。全部 10 个仓库在本次查询时 archived=false；最近推送时间不能单独证明维护质量。

| 仓库 | 观察分支 | commit | README 内容 blob | 许可证与原文 |
|---|---|---|---|---|
| [fastapi/fastapi](https://github.com/fastapi/fastapi) | master | [0124309edd2a](https://github.com/fastapi/fastapi/commit/0124309edd2a59c8413716739e267c4f4e6e2d14) | `6fdaf33411360c545817038a01f6e729567da002` | [MIT](https://github.com/fastapi/fastapi/blob/0124309edd2a59c8413716739e267c4f4e6e2d14/LICENSE) |
| [fastapi/sqlmodel](https://github.com/fastapi/sqlmodel) | main | [1880c7c8ecaf](https://github.com/fastapi/sqlmodel/commit/1880c7c8ecaf024be851832bebba765fb5a0c00f) | `9c09bfed609a4483f37264243525a131d65a0a81` | [MIT](https://github.com/fastapi/sqlmodel/blob/1880c7c8ecaf024be851832bebba765fb5a0c00f/LICENSE) |
| [fastapi/full-stack-fastapi-template](https://github.com/fastapi/full-stack-fastapi-template) | master | [a79cf1cd4c4b](https://github.com/fastapi/full-stack-fastapi-template/commit/a79cf1cd4c4b3884b24a9361844726736ae423fb) | `ff783583f7c758ba67b25cef7d828379951b8cce` | [MIT](https://github.com/fastapi/full-stack-fastapi-template/blob/a79cf1cd4c4b3884b24a9361844726736ae423fb/LICENSE) |
| [pytransitions/transitions](https://github.com/pytransitions/transitions) | master | [bd42b38f3627](https://github.com/pytransitions/transitions/commit/bd42b38f3627e6bca7274fb4d9af2e105f75da7c) | `85d59117537b4810e299843171daebd9af2bd601` | [MIT](https://github.com/pytransitions/transitions/blob/bd42b38f3627e6bca7274fb4d9af2e105f75da7c/LICENSE) |
| [stoplightio/prism](https://github.com/stoplightio/prism) | main | [063c5cae977d](https://github.com/stoplightio/prism/commit/063c5cae977da1680ab2bcee9385a9301d10bb5b) | `a5852015bb0214e719ab87d2daf5efdbf89c9ae7` | [Apache-2.0](https://github.com/stoplightio/prism/blob/063c5cae977da1680ab2bcee9385a9301d10bb5b/LICENSE) |
| [pytest-dev/pytest](https://github.com/pytest-dev/pytest) | main | [26a3e489cd50](https://github.com/pytest-dev/pytest/commit/26a3e489cd504a7302540d0fd929fa91c54b0b20) | `253db05370e6add96414d95afe2d40483b7dd392` | [MIT](https://github.com/pytest-dev/pytest/blob/26a3e489cd504a7302540d0fd929fa91c54b0b20/LICENSE) |
| [lundberg/respx](https://github.com/lundberg/respx) | master | [57d8c29705fd](https://github.com/lundberg/respx/commit/57d8c29705fdbbaeb5cd216f1ea3bb0386d7ba16) | `392ac41a86efe9e21d4b06643a3e1d2f9c787917` | [BSD-3-Clause](https://github.com/lundberg/respx/blob/57d8c29705fdbbaeb5cd216f1ea3bb0386d7ba16/LICENSE.md) |
| [schemathesis/schemathesis](https://github.com/schemathesis/schemathesis) | master | [fba61dd8c6b7](https://github.com/schemathesis/schemathesis/commit/fba61dd8c6b78a584031c568faba53c12743186c) | `c5ebf59445226f2020c172ab5d9d995958faf503` | [MIT](https://github.com/schemathesis/schemathesis/blob/fba61dd8c6b78a584031c568faba53c12743186c/LICENSE) |
| [locustio/locust](https://github.com/locustio/locust) | master | [caa7282f2b5c](https://github.com/locustio/locust/commit/caa7282f2b5c243e0f7bcf20ee6890481bc4f3cb) | `9bde2ba9d37e1642f4ea6928e55eafe4c8d2f50c` | [MIT](https://github.com/locustio/locust/blob/caa7282f2b5c243e0f7bcf20ee6890481bc4f3cb/LICENSE) |
| [jd/tenacity](https://github.com/jd/tenacity) | main | [72a0d432ffbd](https://github.com/jd/tenacity/commit/72a0d432ffbd14ef7f5d8d41798a3c296db53cfd) | `c560c7886d9e6f283a4cb0d1d56acc242d85e3f7` | [Apache-2.0](https://github.com/jd/tenacity/blob/72a0d432ffbd14ef7f5d8d41798a3c296db53cfd/LICENSE) |

许可证类型已按仓库元数据和 LICENSE 文件交叉核对；本轮只保存链接与原创调研摘要，未复制第三方源码。实际复用时按对应许可保留版权、许可及适用的 NOTICE，并单独核查依赖、数据和服务条款。

## 6. 下一步

使用 [C 项落地与评测记录模板](./13_C项落地与评测记录模板.md) 分配首轮验证。优先打通“来源→草稿→确认→任务→操作状态→模拟回执”，再接真实 POI；报告所有未实现和未测试项，不把本资料索引当成已交付服务。
