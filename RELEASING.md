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
