# GitHub CI 验收

2026-12-14，独立公共仓库实际执行完成；[完整运行及下载产物](https://github.com/lihongjie0209/dsl-pdf-java/actions/runs/49248043537)。
被验证的代码提交：`1c7dfa28d5a94de0eea03e5e221e7e915f861ac5`。7个任务全部成功。

| 任务 | 结果 |
|---|---|
| Linux x64 | CentOS 7原生构建、GLIBC≤2.17审计、Java check、native JAR和JAR-only PDF全部通过 |
| CentOS 7用户空间 | 独立运行容器，Temurin25、断网、空PATH、全新缓存、正式FFM、PDF生成全部通过 |
| Linux ARM64 | manylinux 2.28原生构建、check、native JAR、PDF通过 |
| Windows x64 | MSVC原生构建、CTest、check、native JAR、PDF通过 |
| macOS x64 | 原生构建、check、native JAR、PDF通过 |
| macOS ARM64 | 原生构建、check、native JAR、PDF通过 |
| Java 22兼容性 | 基础能力与复杂文档对照全部通过 |
| Java 25兼容性 | 基础能力与复杂文档对照全部通过 |

Java测试共114项。Windows有1项仅适用于POSIX符号链接保护的测试按文件系统条件跳过，
其余113项通过；没有失败或错误。Linux本地及CI的完整套件无此跳过。
原版固定文档47组为43组一致、4组精确归档的差异；独立PDF20组为19组一致、1组归档差异。

运行页的Artifacts包含：

- `dsl-pdf-java-<classifier>`：Java模块JAR、native classifier JAR、原生清单及随JAR附带的许可证。
- `tests-<classifier>`：JUnit/XML、HTML报告；Linux x64还包括完整CentOS 7运行报告及PDF。
- `comparison-java-22`、`comparison-java-25`：官方引擎及独立npm发布版对照证据。

CentOS 7结论限定Linux x64/glibc2.17用户空间；容器共享宿主机内核，不代表裸机3.10内核认证。
ARM64本轮基线为glibc2.28，不沿用x64的CentOS 7结论。
本仓库使用全新Git历史，GitHub `fork=false`，不关联其他仓库的Git远端。
