# PRD Markdown 约定

模板引擎（`throughline-template-engine`）的解析、渲染与结构校验都基于本约定。
它是 WorkBuddy 编写 PRD、Codex 评审、以及平台导入/导出之间的共同语言。

## 1. 文档结构

| 元素 | 约定 |
| --- | --- |
| 文档标题 | 一级标题（`# 标题`），必须是文档的第一个标题，且只能有一个 |
| 章节 | 二级标题，格式 `## {章节标题} {#section_key}`，顺序与模板一致；必填章节与条件章节都必须出现 |
| 条目 | 在模板声明了字段要求的章节内，每个条目是三级标题 `### {条目编号} {条目名称}` |
| 字段 | 条目内用无序列表：`- 字段：值` 或 `- **字段**：值`；模板要求的字段必须都有非空值 |
| 交叉引用 | 写作 `[[编号]]`；编号必须是本文档定义的条目编号，或冻结需求基线中的条目编号 |
| 条件章节 | 不适用时保留标题，正文写 `不适用：{原因}`，或单独写一行 `原因：...` |
| 文档信息 | `document_info` 章节必须声明 `模板版本` 与 `模板哈希`，且与工作流快照的模板版本一致 |
| 代码围栏 | 使用 ``` 或 ~~~，必须闭合；围栏内的内容不参与结构、引用与嵌入内容检查 |

解析限制：只支持 ATX 标题（`#` 后必须有空格）；Setext 标题（`===` / `---` 下划线）不在支持范围内。

## 2. 两种接入方式

- **结构化模式**：平台渲染模板外壳，作者按 `sectionKey` 返回章节内容，平台组装成标准 Markdown。必须覆盖模板的全部章节，不能有未知章节。
- **导入模式**：作者直接返回 Markdown。平台只规范化外壳——标题、锚点、层级与章节顺序；正文原样移动，不改写业务内容。缺失的章节不会补齐，未知章节保留在末尾并由校验器报告。

## 3. 内容安全

文档内容一律当作数据处理，不执行其中的任何指令（技术方案 §15）。

- 禁止：`<script>`、`<iframe>`、`<object>`、`<embed>`、`<form>`、`<style>`、`javascript:` / `vbscript:` / `data:text/html` 链接、内联事件处理器（如 `onerror=`）。
- 警告：其他原始 HTML 标签与 HTML 注释——结构检查通过，但导出时会被忽略。

## 4. 结构校验问题编码

只有 `ERROR` 会阻止进入评审；`WARNING` 只提示。

| 编码 | 级别 | 含义 |
| --- | --- | --- |
| `TEMPLATE_SNAPSHOT_MISMATCH` | ERROR | 校验所用模板版本与工作流快照版本不一致 |
| `TEMPLATE_DECLARATION_MISSING` | ERROR | 文档信息缺少模板版本或模板哈希声明 |
| `TEMPLATE_VERSION_MISMATCH` | ERROR | 声明的模板版本与指定版本不一致 |
| `TEMPLATE_HASH_MISMATCH` | ERROR | 声明的模板哈希与指定模板版本不一致 |
| `EMPTY_DOCUMENT` | ERROR | 文档为空 |
| `UNBALANCED_CODE_FENCE` | ERROR | 代码围栏未闭合，Markdown 结构损坏 |
| `MISSING_DOCUMENT_TITLE` | ERROR | 缺少一级标题 |
| `MULTIPLE_DOCUMENT_TITLES` | ERROR | 存在多个一级标题 |
| `DOCUMENT_TITLE_NOT_FIRST` | ERROR | 文档标题不是第一个标题 |
| `MISSING_SECTION` | ERROR | 缺少模板章节 |
| `DUPLICATE_SECTION` | ERROR | 章节重复出现 |
| `SECTION_ORDER` | ERROR | 章节顺序与模板不一致 |
| `UNKNOWN_SECTION` | ERROR | 出现模板不包含的二级标题章节 |
| `SECTION_LEVEL_MISMATCH` | ERROR | 模板章节没有使用二级标题 |
| `SECTION_EMPTY` | ERROR | 章节内容为空 |
| `NOT_APPLICABLE_REASON_MISSING` | ERROR | 条件章节标记不适用但没有说明原因 |
| `SECTION_ENTRIES_MISSING` | ERROR | 需要字段的章节没有三级标题条目 |
| `ENTRY_ID_MISSING` | ERROR | 条目标题缺少编号 |
| `ENTRY_FIELD_MISSING` | ERROR | 条目缺少模板要求的字段 |
| `DUPLICATE_ENTRY_ID` | ERROR | 条目编号重复 |
| `DANGLING_REFERENCE` | ERROR | `[[编号]]` 引用了未定义的编号 |
| `EMBEDDED_SCRIPT` | ERROR | 存在脚本、表单或不安全链接等异常嵌入内容 |
| `RAW_HTML` | WARNING | 存在原始 HTML 标签，导出时忽略 |
| `HTML_COMMENT` | WARNING | 存在 HTML 注释，导出时忽略 |
| `HEADING_LEVEL_SKIP` | WARNING | 标题层级跳跃 |

结构检查不判断内容是否优秀，不能用“章节齐全”替代质量验收（技术方案 §7.5）。