# 发布

版本0.1.0；默认构建版本可用 `-PreleaseVersion=...` 覆盖。

```sh
./gradlew -Pnative.skipBuild=true check prepareMavenPublication :renderer-java:packagedSmoke
```

先准备当前平台经验证的 `build/native/<classifier>`。GitHub CI按五个平台分别构建，
上传运行库、源码、Javadoc、POM及Gradle模块元数据。
只发布成功CI对应提交的产物，不将SNAPSHOT文件改名当作正式版本。

主坐标为 `cn.lihongjie:dsl-pdf-java:0.1.0`；原生库按classifier选择：

```kotlin
dependencies {
    implementation("cn.lihongjie:dsl-pdf-java:0.1.0")
    runtimeOnly("cn.lihongjie:dsl-pdf-java:0.1.0:natives-linux-x64")
}
```

另有 `natives-linux-arm64`、`natives-windows-x64`、`natives-macos-x64`、
`natives-macos-arm64`。运行JVM需 `--enable-native-access=ALL-UNNAMED`。
模块依赖的artifactId统一使用 `dsl-pdf-java-` 前缀，避免与其他项目的通用模块名冲突。

## Maven仓库

Gradle `publish` 默认写入本地 `build/maven-repository`；上传到远端前必须确认目标地址、
命名空间权限和适用的签名要求。`MAVEN_REPOSITORY_URL`、`MAVEN_REPOSITORY_USERNAME`、
`MAVEN_REPOSITORY_PASSWORD`用于可选的直接Maven仓库发布；凭据仅通过passman注入。

Maven Central使用Sonatype Central Portal，需要已验证的 `cn.lihongjie` 命名空间、
Portal User Token以及公开可验证的PGP签名。Portal API与私有Nexus的Maven上传接口不同。
不得把Portal Token作为普通Nexus密码发送到其他地址。

GitHub Release与Maven发布是独立的完成状态；GitHub附件可用不代表已经同步至Maven Central。

## 已验证的跨平台发布流程

1. 运行五平台CI的 `prepareMavenPublication`，等待所有任务成功并保存提交SHA。
2. 下载五个 `dsl-pdf-java-<classifier>` artifact到同一目录，保留其子目录。
3. 用下列工具校验所有内部依赖、Gradle元数据hash、原生版本/hash/GLIBC上限和许可证，
   再由GPG签名所有文件并生成Maven布局及checksum：

```sh
python3 scripts/maven_bundle.py --artifacts /path/to/ci-artifacts \
  --output /path/to/new-release-output --version 0.1.0 --signing-key PUBLIC_GPG_FINGERPRINT
```

4. 用独立消费工程从生成的file Maven仓库解析主坐标和native classifier，验证PDF生成。
5. 使用passman环境注入 `CENTRAL_TOKEN_USERNAME`、`CENTRAL_TOKEN_PASSWORD`，运行
   `scripts/central_publish.py upload --bundle ... --output deployment.json`。
   仅发送到固定Sonatype Central HTTPS域名，发布凭据不进入构建日志或命令参数。
6. `status --deployment ID` 必须得到 `VALIDATED`；再执行 `publish --deployment ID`。
   持续确认 `PUBLISHED` 和公开Maven地址可下载，发布确认与CDN同步分别记录。
7. GitHub Release指向被CI验证的提交，上传各平台原生JAR、Maven bundle、签名和校验文件。

本项目发布使用本机已有GPG身份；不把私钥放入仓库或CI artifact。
普通Gradle直接发布只附带当前平台的native classifier；跨平台正式发布使用上述五平台bundle。
