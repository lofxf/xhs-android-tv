# xhs-android-tv · FongMi/TV 视频源（小红书 / 哔哩哔哩）

在 **Fire TV / Android TV** 上看小红书视频，**手机扫码登录**。

本项目没有另做一个播放器 App，而是按 [TVBox](https://github.com/CatVodTVOfficial/TVBoxOSC) / [FongMi/TV](https://github.com/FongMi/TV) 的 **CatVod Spider** 规范实现了一个 `custom_spider.jar`。
界面、播放器、遥控器操作、历史记录、收藏都直接用 FongMi/TV 的，这里只负责「网页源」：

| 站点 | api | 分类 | 搜索 | 扫码登录 |
| --- | --- | --- | --- | --- |
| 小红书 | `csp_Xhs` | 推荐 / 影视 / 美食 / 旅行 / 游戏 …（只保留视频笔记） | ✅ 视频笔记 | ✅ 小红书 App 扫一扫 |
| 哔哩哔哩 | `csp_BiliWeb` | 推荐 / 热门 / 全站排行 / 各分区排行 | ✅ | ✅ 哔哩哔哩 App 扫一扫（登录后清晰度更高） |

以后要接其它网站，只需在 `spider/src/main/java/com/github/catvod/spider/` 下再加一个 `Spider` 子类，
并在 `config.template.json` 里加一条 `"api": "csp_类名"` 即可。

## 在 Fire TV 上使用

1. 在 Fire TV 上安装 [FongMi/TV](https://github.com/FongMi/TV/releases)（leanback 版本 apk，可用 Downloader 等工具侧载）。
2. 在 FongMi/TV 的「设置 → 点播」中填写配置地址：
   ```
   https://raw.githubusercontent.com/lofxf/xhs-android-tv/dist/config.json
   ```
   （国内网络可改用 jsDelivr 镜像 `https://cdn.jsdelivr.net/gh/lofxf/xhs-android-tv@dist/config.json`，注意其分支缓存约 12 小时。
   `dist` 分支由 GitHub Actions 在 `main` 分支每次 push 后自动生成；也可以把 `dist/` 目录放到任意 HTTP 服务器 / U 盘上用 `file://` 地址。）
   **多仓（和其它配置一起用）**：填 `https://raw.githubusercontent.com/lofxf/xhs-android-tv/dist/depot.json`，
   FongMi 会列出仓库（默认包含「饭太硬」和「小红书/B站」）供选择；要增删仓库请修改根目录的 `depot.json`。
3. 首页切换站点到「小红书」，进入最后一个分类 **「扫码登录」**，海报上就是登录二维码：
   用手机小红书 App「扫一扫」扫码并确认，状态会在后台自动轮询，登录成功后切换到其它分类即可浏览。
   二维码约 3 分钟过期，重新进入该分类会自动刷新。
4. 哔哩哔哩同理（不登录也能看，登录后可解锁 1080P 等清晰度）。

> 也可以把这两个站点合并进你已有的 TVBox 配置：把 `dist/custom_spider.jar` 作为某个站点的独立 `jar`：
> ```json
> {"key":"csp_Xhs","name":"小红书","type":3,"api":"csp_Xhs","searchable":1,"quickSearch":1,"jar":"https://raw.githubusercontent.com/lofxf/xhs-android-tv/dist/custom_spider.jar"}
> ```

## 实现说明

- **小红书**：网页接口（`edith.xiaohongshu.com`）需要 `x-s` / `x-t` 签名。Spider 在 `init` 时用宿主传入的 `Context`
  创建一个隐藏 WebView 加载 `www.xiaohongshu.com`，直接调用页面自带的 `window._webmsxyw()` 生成签名，`x-s-common`
  在 Java 中计算；`a1` 等设备 Cookie 与登录后的 `web_session` 通过 `android.webkit.CookieManager` 共享并持久化。
  - 扫码登录：`/api/sns/web/v1/login/qrcode/create` → `/login/qrcode/status` 轮询。
  - 视频地址：`/api/sns/web/v1/feed` 中的 `video.media.stream.h264/h265/av1`，按编码/分辨率分为不同「线路」，Fire TV 默认选 H264 兼容性最好。
- **哔哩哔哩**：WBI 签名（`w_rid`）、`buvid3` 自动获取，扫码登录走 `passport.bilibili.com/x/passport-login/web/qrcode/*`，
  播放使用 `playurl` 的 durl（MP4/FLV）直链并带 `Referer`。
- 登录二维码由 Spider 内置的 `127.0.0.1` 小型 HTTP 服务提供图片，不依赖宿主的本地代理接口，所以 TVBox 各分支都能显示。
- 只使用 Android SDK 自带 API（`HttpURLConnection`、`org.json`、`WebView`），唯一打包进 jar 的第三方库是 zxing（生成二维码），
  避免与宿主 App 的 OkHttp / Gson 版本冲突。

> 小红书网页签名算法会不定期更新；如果出现「签名失败」或「安全验证」，通常需要更新 `XhsSigner` / `XsCommon`。

## 构建

不需要 Android Gradle Plugin，只需要 JDK 17 + Android SDK（`platforms/android-*/android.jar` 与 `build-tools/*/d8`）：

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew :spider:spiderJar
```

输出在 `dist/`：`custom_spider.jar`（含 `classes.dex`）、`config.json`（已写入 jar 的 md5）。

## 目录

```
catvod-stub/   宿主 Spider 基类的编译期桩（不打包）
spider/        Spider 实现
  com/github/catvod/spider/Xhs.java       小红书入口 (csp_Xhs)
  com/github/catvod/spider/BiliWeb.java   哔哩哔哩入口 (csp_BiliWeb)
  io/github/lofxf/tvsource/xhs|bili|common
config.template.json
```

## 声明

本项目仅供个人学习研究，内容版权归原平台及作者所有，请遵守相关平台的用户协议。

## 独立 App「小红书TV」（tv-app/）

不依赖 FongMi 的原生电视 App（包名 `io.github.lofxf.xhstv`）：

- 界面：频道栏（推荐/影视/美食…）+ 视频网格（遥控器焦点放大、滚动自动加载）、搜索、账号；
- 登录：打开即提示扫码，小红书 App 扫一扫确认，二维码过期自动刷新；
- 播放：Media3 全屏播放，↑↓ 上一个/下一个视频，←→ 快退/快进 10 秒，OK 暂停；
- 数据：后台隐藏 WebView 运行小红书网页，接口在网页内由网站自己的代码签名执行；笔记详情读取页面内的 `__INITIAL_STATE__`。
  这部分代码在 `core/`，与 FongMi 爬虫共用。
- 下载：[Releases → xhs-tv-app](https://github.com/lofxf/xhs-android-tv/releases/tag/xhs-tv-app)，Downloader 输入
  `https://github.com/lofxf/xhs-android-tv/releases/download/xhs-tv-app/XhsTV-app.apk`
- 构建：`./gradlew -p tv-app :app:assembleRelease`（需要 Android SDK），CI 见 `.github/workflows/tv-app.yml`。

## 独立安装版「小红书TV」（FongMi 改版）

想和原来的 FongMi 分开用（原版继续用饭太硬等配置），可以装这个改版：

- 由 `.github/workflows/fongmi.yml` 下载 FongMi 官方 `leanback-armeabi_v7a.apk`（版本见 `fongmi/VERSION`），
  用 apktool 重新打包（`fongmi/repack.py`）：包名改为 `com.fongmi.android.tv.xhs`（与原版并存）、应用名「小红书TV」、
  独立图标/横幅（`fongmi/make_icons.py` 生成）。
  （FongMi 源码依赖作者未公开的 mpv/ffmpeg 预编译库，无法从源码编译，所以采用重打包。）
- 下载：[Releases → fongmi-xhs](https://github.com/lofxf/xhs-android-tv/releases/tag/fongmi-xhs)，
  Fire TV 上用 Downloader 输入
  `https://github.com/lofxf/xhs-android-tv/releases/download/fongmi-xhs/XhsTV-leanback-armeabi-v7a.apk`
- 首次打开后在「设置 → 点播」填入 `https://raw.githubusercontent.com/lofxf/xhs-android-tv/dist/config.json`。
- 签名：在仓库 Settings → Secrets and variables → Actions 设置 `FONGMI_KEYSTORE_BASE64`（keystore 的 base64，JKS 或 PKCS12）、
  `FONGMI_KEYSTORE_PASSWORD`、`FONGMI_KEY_ALIAS` 后，每次构建签名一致、可直接覆盖升级；
  未设置时 CI 使用一次性临时证书，升级前需先卸载旧版。
- 升级 FongMi 版本：修改 `fongmi/VERSION` 并推送到 main。
- FongMi/TV 采用 GPL-3.0 协议，本改版同样遵循 GPL-3.0。
