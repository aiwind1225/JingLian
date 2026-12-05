# 静连（JingLian）

一款极简黑白风格的 Android 原生校园网自动认证工具（`com.nua.campusauth`）：连上校园 Wi-Fi 后自动完成 Dr.COM 网页认证，并支持在开启 VPN 时联动断开/恢复 Wi-Fi。

- **作者**：aiwind（GitHub: [@aiwind1225](https://github.com/aiwind1225)）
- **适用系统**：Android 8.0+（`minSdk=26`，`targetSdk=35`）
- **定位权限**：**零定位权限**，不申请位置信息
- **开源协议**：[MIT License](./LICENSE)

---

## 核心特性

1. **无感自动认证**
   - 监听 Wi-Fi 网络状态并辅以轮询兜底，连上校园网自动完成 Dr.COM 登录。
   - 认证请求强制绑定至 Wi-Fi 网卡，无需手动关闭移动数据。
   - 账号或密码错误时立即熔断停止重试，防止反复尝试导致校园网账号锁定。
2. **VPN 联动防断流**
   - 检测到 VPN 启动时自动断开校园网（或发送通知提醒）；关闭 VPN 后，仅当此前 Wi-Fi 处于连接状态时自动恢复回连。
   - 提供「提醒模式」与「自动模式（需 Shizuku 授权）」。
3. **可选无感增强（Shizuku，免 Root）**
   - 不配置 Shizuku 也能正常完成核心自动认证。
   - 授权 Shizuku 后解锁静默开关 Wi-Fi、认证后自动关闭系统认证页，以及部分机型的源头屏蔽认证弹窗能力。
   - 内置国内高速镜像与官方引导，按步骤自检即配即用。
4. **多高校参数可调**
   - 默认预填南京艺术学院校园网参数；在「设置 → 高级网关配置」中可自定义 SSID、网关地址/端口、登录接口、账号前缀与 JSONP 回调名，并支持 JSON 导入导出。
5. **隐私与安全**
   - 学号与密码通过 Android `EncryptedSharedPreferences` 硬件级密钥库本地加密保存。
   - 正常运行时仅向内网认证网关发起请求，不统计、不上报任何设备或账号信息；开启「自动检查更新」时每日最多查询一次 GitHub Releases 接口（可在设置中关闭）。
   - 应用内提供「隐私与安全说明」与「卸载前恢复系统默认设置」。

---

## 下载与使用

1. 前往本仓库 [Releases](https://github.com/aiwind1225/JingLian/releases) 页面下载最新 `app-release.apk` 并安装。
2. 首次打开填写学号、运营商后缀与密码并保存。
3. 建议在「设置 → 后台保活配置」中按指引关闭电池优化、允许自启动，以保证后台常驻稳定。

---

## 本地构建

环境要求：JDK 17、Gradle 8.10.2、Android SDK（Platform 35）。

```bash
# 1. 若修改过界面中文文案，需先同步字体子集（需将原始字体放入 fonts_raw/ 并安装 fonttools）
python scripts/subset_fonts.py

# 2. 编译 Debug 检查
gradle :app:compileDebugKotlin --no-daemon

# 3. 如需使用正式签名打包，可先运行脚本生成 release.keystore 与 keystore.properties
# （仅本地使用，切勿提交到 Git）
.\gen-keystore.ps1

# 4. 构建 Release APK
gradle :app:assembleRelease --no-daemon
```

> 说明：为控制安装包体积，[app/src/main/res/font/](app/src/main/res/font/) 下使用的是按界面字符裁切后的子集字体。

---

## 支持作者

如果「静连」帮到了你，欢迎在 GitHub 点一个 **Star**，也可以在 App 内「设置 → 关于与赞赏」中请作者喝杯咖啡。
