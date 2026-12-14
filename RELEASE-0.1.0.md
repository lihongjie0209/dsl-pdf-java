# v0.1.0 发布记录

- [GitHub Release](https://github.com/lihongjie0209/dsl-pdf-java/releases/tag/v0.1.0)
- [正式版本CI](https://github.com/lihongjie0209/dsl-pdf-java/actions/runs/49250346629)：五个平台及Java22/25全部成功。
- 源码标签：`v0.1.0`，提交 `de5310da59ff2ee9f9eb58c004a9b92df5b51a57`。
- Maven Central deployment：`e1adce11-8df4-40d3-92ce-7308087947ff`，状态 `PUBLISHED`。
- 9个Maven模块、5个原生classifier；50个payload均已签名并验证，提供4种checksum。
- 已从 `https://repo.maven.apache.org/maven2/` 无认证下载全部50个payload，SHA-256全部匹配。
- 独立Gradle消费工程通过主坐标与native classifier解析依赖，空PATH运行成功生成三页PDF。
- GitHub 22个附件的大小及可用服务器摘要已与本地核对；公开主JAR下载SHA-256匹配。

主坐标：`cn.lihongjie:dsl-pdf-java:0.1.0`。

```kotlin
dependencies {
    implementation("cn.lihongjie:dsl-pdf-java:0.1.0")
    runtimeOnly("cn.lihongjie:dsl-pdf-java:0.1.0:natives-linux-x64")
}
```

其他classifier为 `natives-linux-arm64`、`natives-windows-x64`、`natives-macos-x64`、
`natives-macos-arm64`。JVM需传入 `--enable-native-access=ALL-UNNAMED`，最低Java22。

公开签名指纹：`D1DA65A89D72B65F80CB81114EF309596E5701D7`。
GitHub附件包括公开密钥、各JAR及Maven bundle的签名、SHA256SUMS及其签名。
不分发私钥或发布凭据。
