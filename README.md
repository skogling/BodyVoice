# 身语 · BodyVoice

身语是一款本地优先的身体数据记录 Android 应用。所有身体数据先保存在本机数据库，没有账号；云端同步是可自行开启的 WebDAV 备份，默认关闭。

> 听见身体，看见变化。

## 截图

| 首页 | 指标详情 |
| --- | --- |
| ![首页](docs/screenshots/home.png) | ![指标详情](docs/screenshots/detail.png) |
| **快速记录** | **设置** |
| ![快速记录](docs/screenshots/record.png) | ![设置](docs/screenshots/settings.png) |

## 功能

- **指标管理**：自定义名称、单位、精度与配色，支持归档和恢复。
- **快速记录**：底部数字键盘，常用指标一键记录。
- **派生指标**：基于已有指标编写公式，自动计算衍生数据。
- **趋势图表**：趋势、分布、日历、对比四种视图，平滑曲线呈现变化。
- **备份迁移**：JSON 完整备份、CSV 导出，支持合并或替换导入。
- **本地优先**：数据先写入本机 Room 数据库，不联网也能完整使用。
- **可选 WebDAV 同步**：填自己的网盘地址，打开应用时读取云端、离开时上传本机，默认关闭。
- **体验适配**：深浅色主题、平板布局、200% 字体缩放。
- **支持作者**：设置内可扫码赞赏，长按二维码可保存到相册。

## 技术栈

Kotlin · Jetpack Compose · Material 3 · Hilt · Room · DataStore · Navigation Compose

- 包名：`com.liangji.bodymeasure`
- minSdk 26 / targetSdk 37 / compileSdk 37
- 构建工具链：JDK 17、Gradle 9.6、AGP 9.4

## 构建

1. 安装 JDK 17 与 Android SDK Platform 37。
2. 用 Android Studio 打开项目，或在 `local.properties` 中配置 `sdk.dir`。
3. 构建 Debug 包：

```bash
./gradlew assembleDebug
```

运行单元测试与 lint：

```bash
./gradlew testDebugUnitTest lintDebug
```

Release 构建需要本地的 `keystore.properties` 与签名文件，它们不会提交到仓库。

## 隐私

- 数据默认只保存在本机，卸载应用会删除全部记录。
- 声明了 `INTERNET` 权限，但只有你手动开启云端同步后才会发起请求，目标只有你自己填写的 WebDAV 地址；没有统计、没有广告、没有第三方服务器。
- 同步的内容就是同一份 JSON 备份（与手动导出格式一致，上限 8 MB），账号密码只存在本机 DataStore，不写进备份文件。
- 应用允许明文 HTTP，只为兼容局域网 NAS 常见的 `http://` WebDAV 地址；填这种地址时界面会直接提示这条连接不加密，公网请用自己的 `https://` 地址。
- 关闭同步开关即恢复完全离线；建议定期在设置中导出 JSON 备份。

## 许可

[MIT](LICENSE)

## 作者

skogling
