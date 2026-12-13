# MediaFetch（云哔下载）

Android 音视频下载器：**网易云音乐**（搜索 / 登录 / 歌词保存为 SPL）+ **Bilibili**（搜索 / 登录 / 直接下载 mp4）。

- 包名 `com.codetea.mediafetch`，应用名 `云哔下载`
- **minSdk 26（Android 8.0）**，targetSdk 34
- **ABI：arm64-v8a**
- 纯 Kotlin，无 NDK、无 ffmpeg，**下载即原文件**，不做转码、不做拉伸

## 主要内容

**网易云音乐**
- 内置搜索（`POST /api/cloudsearch/pc`，失败降级 `GET /api/search/get`）
- 支持**扫码登录**（二维码）、**粘贴 Cookie 登录**；手机验证码登录保留但官方接口当前返回"参数错误"，建议用扫码
- 下载音频：`standard` / `higher` / `exhigh` / `lossless` / `Hi-Res`，取不到目标音质自动逐级降级
- 歌词保存为 **SPL**（Salt Player Lyrics，见 [SPL 标准](https://moriafly.com/standards/spl.html)），可选同时保存原始 LRC 与翻译 LRC
- **注意：网易云的播放地址接口匿名一律返回 `code=404`，必须登录后才能下载**

**Bilibili**
- 内置搜索（`/x/web-interface/wbi/search/type`，带 wbi 签名 + 自动获取 `buvid3`）
- 支持**扫码登录**与**粘贴 Cookie 登录**
- **单文件 mp4 直链**：走 `fnval=1&platform=html5&high_quality=1`，`data.durl[0].url` 本身就是 mp4（实测文件头 `ftyp` 正确），**直接落盘，零转码**
- 未登录上限 720P（qn=80 会被服务端降到 64），登录后按账号权限取更高

**通用**
- 保存位置**可选**：设置里点"选择目录"走 SAF（`ACTION_OPEN_DOCUMENT_TREE`），授权持久化；不选则落到应用外部私有目录
- 并发数、每个音源单独建子目录、SPL 翻译写法（`紧跟原文` / `同时间戳两行`）都可配
- 断点续传（临时文件 + `Range`）、前台服务通知、任务页可取消 / 重试 / 清理，内置运行日志面板

## 构建

**全部在 GitHub Actions 上跑**（本仓库不含本地构建脚本）：

```bash
gh workflow run build.yml
gh run watch
gh run download --name MediaFetch-arm64-v8a
```

或者出 Release：

```bash
gh workflow run build.yml -f release_tag=v1.0.0
```

CI 做四件事：手装 Gradle 8.7 → 用 runner 自带 Android SDK 装 `platforms;android-34` + `build-tools;34.0.0` → `testDebugUnitTest` → `assembleRelease`。
发布签名用 `keytool` 现场生成临时 keystore，通过 `SIGN_STORE_FILE` / `SIGN_STORE_PASSWORD` / `SIGN_KEY_ALIAS` / `SIGN_KEY_PASSWORD` 四个环境变量传给 Gradle；**缺失时自动退回 debug 签名**，所以任何环境都能出包。

## 环境要求

| 项 | 值 |
|---|---|
| JDK | 17 |
| Gradle | 8.7 |
| AGP | 8.5.2 |
| Kotlin | 1.9.24 |
| compileSdk / targetSdk | 34 |
| minSdk | 26 |
| ABI | arm64-v8a |

## 安装

1. 下载 `app-release.apk`（artifact 或 Release 里）
2. 侧载安装，允许"未知来源"
3. 首次进入点右上角**设置** → **选择目录**，选一个你想放歌/视频的文件夹（建议单独建一个）
4. 点右上角**登录**，按音源扫码或粘贴 Cookie
5. 搜索或直接粘贴歌曲链接 / BV 号，点"下载"

## 已知问题

- **网易云必须登录**才能取到播放地址；未登录时下载会直接报"需要登录"。这是服务端的限制，不是 App 的 bug。
- 网易云**手机验证码登录**接口目前返回 `参数错误 400`，UI 保留但不可用，请用扫码或粘贴 Cookie。
- B 站未登录上限 720P；`qn=80/112` 会被服务端自动降到 `accept_quality` 里的最大值。
- B 站**分段视频**（`durl` 长度 > 1）目前按分片分别落盘（`xxx.partN.mp4`），不做拼接。
- 只支持 `arm64-v8a`，32 位设备与 x86 模拟器装不上。
- 下载中断后重试会走 `Range` 续传，但通过 SAF 写入的**已完成文件不复用**（临时文件在应用 cache 里）。

## 致谢

- [Salt Player / 椒盐音乐](https://moriafly.com/) 与 [SPL 格式标准](https://moriafly.com/standards/spl.html) —— SPL 语法依据
- B 站 wbi 签名算法来自社区公开文档
- 接口细节来自本项目 `docs/api-notes.md` 的真实联网实测记录
